package com.hippo.ehviewer.translation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.Log;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import com.hippo.ehviewer.EhApplication;
import com.hippo.lib.image.Image;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Built-in manga translator.
 *
 * Takes an original page {@link Image}, runs ML Kit OCR on it, translates the
 * detected text blocks with an OpenAI compatible chat API, draws the translated
 * text back into the page bitmap (covering the original text), caches the
 * translated page on disk and hands the translated {@link Image} to the reader.
 *
 * Because the translated page is a normal page image, it scrolls / zooms /
 * turns pages together with the comic content.
 */
public final class TranslationManager {

    private static final String TAG = "MangaTranslator";

    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2);
    private static final Set<String> IN_FLIGHT = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    private static volatile String sLastError;

    /** Human readable description of the most recent translation failure, or null. */
    public static String getLastError() {
        return sLastError;
    }

    private TranslationManager() {
    }

    public interface Callback {
        void onImage(Image image);
    }

    /**
     * Route a freshly decoded page through the translator.
     * The callback may be called once (original or cached translation) or twice
     * (original first, then the freshly translated page).
     */
    public static void handle(String pageKey, final Image original, final Callback callback) {
        handle(pageKey, original, callback, false);
    }

    /**
     * @param force true for a manual "translate this page" action: ignore and
     *              overwrite any cached translation, and work even when the
     *              automatic translation switch is off.
     */
    public static void handle(String pageKey, final Image original, final Callback callback, boolean force) {
        handle(pageKey, null, null, original, callback, force);
    }

    public static void handle(String pageKey, final String galleryKey, final String galleryLabel,
                              final Image original, final Callback callback, boolean force) {
        final Context context = EhApplication.getInstance();
        final TranslationConfig cfg = TranslationConfig.load(context);
        if (original == null) {
            return;
        }
        if ((!force && !cfg.isReady()) || cfg.baseUrl == null || cfg.baseUrl.isEmpty()
                || Boolean.TRUE.equals(original.getAnimated())) {
            callback.onImage(original);
            return;
        }

        final String cacheKey = pageKey + "|" + cfg.sourceLang + "|" + cfg.targetLang + "|" + cfg.model
                + "|" + (cfg.prompt == null ? 0 : cfg.prompt.hashCode()) + "|v3";
        final String cacheBase = sha1(cacheKey);
        final File cacheDir = TranslationConfig.cacheDir(context);
        final File cacheFile = new File(cacheDir, cacheBase + ".jpg");
        final File skipFile = new File(cacheDir, cacheBase + ".skip");
        final File metaFile = new File(cacheDir, cacheBase + ".meta");
        final boolean showOriginal = !force && cfg.showOriginal;

        if (!force && skipFile.exists()) {
            // This page was already detected as being in the target language.
            callback.onImage(original);
            return;
        }

        if (!force && cacheFile.exists() && cacheFile.length() > 0) {
            if (showOriginal) {
                // Original-view mode: keep the original page on screen even though
                // a translated image already exists in the cache.
                callback.onImage(original);
                return;
            }
            Bitmap cached = BitmapFactory.decodeFile(cacheFile.getAbsolutePath());
            if (cached != null) {
                Image translated = Image.create(cached);
                if (translated != null) {
                    callback.onImage(translated);
                    original.recycle();
                    return;
                }
                cached.recycle();
            }
        }

        // Show the original page immediately, translate in background.
        callback.onImage(original);
        if (!IN_FLIGHT.add(cacheKey)) {
            return;
        }
        if (!original.obtain()) {
            IN_FLIGHT.remove(cacheKey);
            return;
        }
        EXECUTOR.execute(() -> {
            try {
                Bitmap source = toBitmap(original);
                if (source == null) {
                    return;
                }
                boolean[] alreadyTarget = new boolean[1];
                Bitmap translatedBitmap = translateBitmap(context, cfg, source, alreadyTarget);
                source.recycle();
                if (translatedBitmap == null) {
                    if (alreadyTarget[0]) {
                        try {
                            if (!skipFile.exists()) {
                                skipFile.createNewFile();
                            }
                            writeCacheMeta(metaFile, galleryKey, galleryLabel, pageKey);
                        } catch (Throwable ignored) {
                        }
                    }
                    return;
                }
                if (saveJpeg(translatedBitmap, cacheFile)) {
                    writeCacheMeta(metaFile, galleryKey, galleryLabel, pageKey);
                    Image translated = Image.create(translatedBitmap);
                    if (translated != null) {
                        sLastError = null;
                        boolean showOriginalNow = !force && TranslationConfig.load(context).showOriginal;
                        if (showOriginalNow) {
                            // Mode was original while the page finished translating:
                            // keep caching, but don't replace the page on screen.
                            translated.recycle();
                        } else {
                            callback.onImage(translated);
                        }
                        return;
                    }
                }
                translatedBitmap.recycle();
            } catch (Throwable t) {
                sLastError = t.getClass().getSimpleName() + ": " + t.getMessage();
                Log.w(TAG, "translate page failed: " + cacheKey, t);
            } finally {
                original.release();
                IN_FLIGHT.remove(cacheKey);
            }
        });
    }

    // ---------------------------------------------------------------------
    // Translation pipeline
    // ---------------------------------------------------------------------

    private static final class TextBlock {
        final Rect rect;
        String source;
        String translated;
        int originalFontPx;
        boolean vertical;

        TextBlock(Rect rect, String source, int originalFontPx, boolean vertical) {
            this.rect = rect;
            this.source = source;
            this.originalFontPx = originalFontPx;
            this.vertical = vertical;
        }
    }

    private static void addRawText(List<RawText> out, Rect box, String text, int maxW, int maxH) {
        if (box == null || text == null) {
            return;
        }
        text = text.trim();
        if (text.isEmpty() || box.width() < 8 || box.height() < 8) {
            return;
        }
        if (box.left < 0 || box.top < 0 || box.right > maxW || box.bottom > maxH) {
            box = new Rect(Math.max(0, box.left), Math.max(0, box.top),
                    Math.min(maxW, box.right), Math.min(maxH, box.bottom));
            if (box.width() < 8 || box.height() < 8) {
                return;
            }
        }
        out.add(new RawText(box, text));
    }

    private static Bitmap translateBitmap(Context context, TranslationConfig cfg, Bitmap source,
                                          boolean[] alreadyTarget) throws Exception {
        Bitmap work = source.copy(Bitmap.Config.ARGB_8888, true);
        if (work == null) {
            return null;
        }

        TextRecognizer recognizer = createRecognizer(cfg.sourceLang);
        Text result;
        try {
            InputImage input = InputImage.fromBitmap(work, 0);
            result = Tasks.await(recognizer.process(input));
        } finally {
            try {
                recognizer.close();
            } catch (Throwable ignored) {
            }
        }

        List<RawText> rawTexts = new ArrayList<>();
        for (Text.TextBlock block : result.getTextBlocks()) {
            List<Text.Line> lines = block.getLines();
            if (lines != null && !lines.isEmpty()) {
                for (Text.Line line : lines) {
                    addRawText(rawTexts, line.getBoundingBox(), line.getText(), work.getWidth(), work.getHeight());
                }
            } else {
                addRawText(rawTexts, block.getBoundingBox(), block.getText(), work.getWidth(), work.getHeight());
            }
        }
        // ML Kit tends to return every vertical column (and sometimes pieces of a
        // column) as a separate block. Merge nearby blocks into one paragraph so
        // the whole bubble is translated and laid out as a single text unit.
        int margin = Math.max(12, work.getWidth() / 45);
        String sourceLangForCluster = cfg.sourceLang == null ? "" : cfg.sourceLang.toLowerCase();
        boolean preferVertical = sourceLangForCluster.equals("ja") || sourceLangForCluster.equals("jp");
        List<TextBlock> blocks = clusterBlocks(rawTexts, margin, preferVertical);
        if (blocks.isEmpty()) {
            work.recycle();
            return null;
        }

        // If the target is Chinese and the page's text already looks Chinese
        // (Han characters, no kana), leave the page untouched: it is likely an
        // already translated Chinese manga. No API call will be made.
        if (isChineseTarget(cfg.targetLang) && looksLikeChinese(blocks)) {
            alreadyTarget[0] = true;
            work.recycle();
            return null;
        }

        // For Japanese, re-read each merged text region with the manga-specific
        // OCR model when available. ML Kit struggles badly with vertical text;
        // manga-ocr reads vertical multi-column bubbles correctly.
        String lang = cfg.sourceLang == null ? "" : cfg.sourceLang.toLowerCase();
        if ((lang.equals("ja") || lang.equals("jp")) && MangaOcrEngine.isReady(context)) {
            for (TextBlock b : blocks) {
                // Keep ML Kit text for Latin/digit-only blocks (page numbers, credits):
                // manga-ocr is trained on Japanese and garbles those.
                if (!containsCjk(b.source)) {
                    continue;
                }
                Rect r = new Rect(b.rect);
                r.inset(-2, -2);
                r.left = Math.max(0, r.left);
                r.top = Math.max(0, r.top);
                r.right = Math.min(source.getWidth(), r.right);
                r.bottom = Math.min(source.getHeight(), r.bottom);
                if (r.width() < 4 || r.height() < 4) {
                    continue;
                }
                Bitmap crop = Bitmap.createBitmap(source, r.left, r.top, r.width(), r.height());
                String recognized = MangaOcrEngine.recognize(context, crop);
                crop.recycle();
                if (recognized != null && !recognized.trim().isEmpty()) {
                    b.source = recognized.trim();
                }
            }
        }

        List<String> sourceTexts = new ArrayList<>();
        for (TextBlock b : blocks) {
            sourceTexts.add(b.source);
        }
        List<String> translated = translateBatch(cfg, sourceTexts);
        if (translated == null || translated.size() != blocks.size()) {
            work.recycle();
            return null;
        }
        for (int i = 0; i < blocks.size(); i++) {
            blocks.get(i).translated = translated.get(i);
        }

        Canvas canvas = new Canvas(work);
        for (TextBlock b : blocks) {
            if (b.translated == null || b.translated.trim().isEmpty()) {
                continue;
            }
            drawBlock(canvas, source, work, b);
        }
        return work;
    }

    private static final class RawText {
        final Rect rect;
        final String text;
        final boolean vertical;
        final int fontPx;

        RawText(Rect rect, String text) {
            this.rect = rect;
            this.text = text;
            this.vertical = rect.height() > rect.width() * 1.25f;
            float measured = vertical ? rect.width() : rect.height();
            // Bounding boxes include a little ascender/descender padding; scale
            // the measured line box down to an approximate glyph em size.
            this.fontPx = Math.max(8, Math.round(measured * 0.85f));
        }
    }

    private static List<TextBlock> clusterBlocks(List<RawText> raws, int margin, boolean preferVertical) {
        int n = raws.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
        }
        for (int i = 0; i < n; i++) {
            Rect a = new Rect(raws.get(i).rect);
            a.inset(-margin, -margin);
            for (int j = i + 1; j < n; j++) {
                if (Rect.intersects(a, raws.get(j).rect)) {
                    union(parent, i, j);
                }
            }
        }
        Map<Integer, List<RawText>> groups = new HashMap<>();
        for (int i = 0; i < n; i++) {
            int root = find(parent, i);
            List<RawText> g = groups.get(root);
            if (g == null) {
                g = new ArrayList<>();
                groups.put(root, g);
            }
            g.add(raws.get(i));
        }

        List<TextBlock> result = new ArrayList<>();
        for (List<RawText> group : groups.values()) {
            Rect union = new Rect(group.get(0).rect);
            int verticalCount = 0;
            for (RawText r : group) {
                if (r.rect.left < union.left) union.left = r.rect.left;
                if (r.rect.top < union.top) union.top = r.rect.top;
                if (r.rect.right > union.right) union.right = r.rect.right;
                if (r.rect.bottom > union.bottom) union.bottom = r.rect.bottom;
                if (r.vertical) verticalCount++;
            }
            boolean vertical = verticalCount * 2 >= group.size()
                    || union.height() > union.width() * 1.25f
                    // Japanese multi-column bubbles are often nearly square; ML Kit's
                    // line boxes for them point horizontally, so use the paragraph shape
                    // as an extra hint for Japanese content.
                    || (preferVertical && union.height() >= union.width() * 0.8f
                        && Math.max(1, group.size()) >= 2);
            if (vertical) {
                // Vertical Japanese: columns are read right to left, top to bottom.
                Collections.sort(group, (x, y) -> {
                    int c = Integer.compare(y.rect.centerX(), x.rect.centerX());
                    return c != 0 ? c : Integer.compare(x.rect.top, y.rect.top);
                });
            } else {
                // Horizontal text: top to bottom, left to right within the same line.
                Collections.sort(group, (x, y) -> {
                    int dy = x.rect.centerY() - y.rect.centerY();
                    if (Math.abs(dy) > 16) {
                        return Integer.compare(dy, 0);
                    }
                    return Integer.compare(x.rect.centerX(), y.rect.centerX());
                });
            }
            StringBuilder sb = new StringBuilder();
            for (RawText r : group) {
                String t = r.text.replace("\n", "");
                if (!vertical && sb.length() > 0) {
                    char last = sb.charAt(sb.length() - 1);
                    char first = t.isEmpty() ? ' ' : t.charAt(0);
                    if (last < 0x2E80 && first < 0x2E80) {
                        sb.append(' ');
                    }
                }
                sb.append(t);
            }
            String merged = sb.toString().trim();
            if (!merged.isEmpty()) {
                List<Integer> fontSizes = new ArrayList<>();
                for (RawText r : group) {
                    fontSizes.add(r.fontPx);
                }
                Collections.sort(fontSizes);
                int fontPx = fontSizes.get((int) ((fontSizes.size() - 1) * 0.75f));
                Log.d(TAG, "cluster n=" + group.size() + " union=" + union.toShortString()
                        + " verticalCount=" + verticalCount + " vertical=" + vertical
                        + " font=" + fontPx + " text=" + merged);
                result.add(new TextBlock(union, merged, fontPx, vertical));
            }
        }
        return result;
    }

    private static boolean isChineseTarget(String targetLang) {
        if (targetLang == null) {
            return false;
        }
        String t = targetLang.toLowerCase();
        return t.contains("中文") || t.contains("汉语") || t.contains("chinese")
                || t.equals("zh") || t.startsWith("zh-") || t.startsWith("zh_");
    }

    private static boolean looksLikeChinese(List<TextBlock> blocks) {
        int han = 0;
        int kana = 0;
        for (TextBlock b : blocks) {
            String s = b.source;
            if (s == null) {
                continue;
            }
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c >= 0x3040 && c <= 0x30FF) {
                    kana++;
                } else if (c >= 0x4E00 && c <= 0x9FFF) {
                    han++;
                }
            }
        }
        return kana == 0 && han >= 4;
    }

    private static boolean containsCjk(String text) {
        if (text == null) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 0x2E80 && c <= 0x9FFF) || (c >= 0xF900 && c <= 0xFAFF)
                    || (c >= 0xFF00 && c <= 0xFFEF) || (c >= 0x3040 && c <= 0x30FF)) {
                return true;
            }
        }
        return false;
    }

    private static int find(int[] parent, int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]];
            x = parent[x];
        }
        return x;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a);
        int rb = find(parent, b);
        if (ra != rb) {
            parent[rb] = ra;
        }
    }

    private static TextRecognizer createRecognizer(String sourceLang) {
        String lang = sourceLang == null ? "ja" : sourceLang.toLowerCase();
        switch (lang) {
            case "zh":
            case "zh-cn":
            case "zh-tw":
                return TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
            case "ko":
                return TextRecognition.getClient(new KoreanTextRecognizerOptions.Builder().build());
            case "en":
            case "latin":
                return TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            case "ja":
            case "jp":
            default:
                return TextRecognition.getClient(new JapaneseTextRecognizerOptions.Builder().build());
        }
    }

    private static Bitmap toBitmap(Image image) {
        Drawable drawable = image.getDrawable();
        try {
            Bitmap result;
            if (drawable instanceof BitmapDrawable) {
                Bitmap bmp = ((BitmapDrawable) drawable).getBitmap();
                result = bmp.copy(Bitmap.Config.ARGB_8888, true);
            } else {
                int w = Math.max(1, drawable.getIntrinsicWidth());
                int h = Math.max(1, drawable.getIntrinsicHeight());
                result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(result);
                drawable.setBounds(0, 0, w, h);
                drawable.draw(canvas);
            }
            return result;
        } finally {
            image.release();
        }
    }

    // ---------------------------------------------------------------------
    // Drawing
    // ---------------------------------------------------------------------

    private static void drawBlock(Canvas canvas, Bitmap source, Bitmap work, TextBlock block) {
        Rect box = new Rect(block.rect);
        Rect fill = new Rect(box);
        fill.inset(-4, -4);
        fill.left = Math.max(0, fill.left);
        fill.top = Math.max(0, fill.top);
        fill.right = Math.min(work.getWidth(), fill.right);
        fill.bottom = Math.min(work.getHeight(), fill.bottom);

        int bg = estimateBackground(source, box);
        int luminance = (Color.red(bg) * 299 + Color.green(bg) * 587 + Color.blue(bg) * 114) / 1000;
        int fg = luminance >= 128 ? 0xFF111111 : 0xFFFFFFFF;

        // Erase only the original glyph pixels (plus a 1px halo) with the
        // bubble's background color. No solid rectangle is painted, so the
        // patch cannot stick out beyond the original text area; the translated
        // text below is drawn on a transparent background.
        eraseGlyphPixels(work, fill, bg);

        int pad = 3;
        int maxWidth = Math.max(1, fill.width() - pad * 2);
        int maxHeight = Math.max(1, fill.height() - pad * 2);

        // Use one stable font size for the whole page (roughly 36px on a 1080px
        // wide page). Measuring Latin line boxes makes CJK translations too small
        // and makes sizes jump between boxes; only shrink when a block cannot fit.
        int baseSize = Math.max(20, Math.round(work.getWidth() * 0.033f));
        int startSize = Math.min(96, baseSize);

        if (block.vertical) {
            // Source text is vertical (typical Japanese manga): keep the
            // translation vertical too, columns stacked right-to-left, instead
            // of stretching it as a short horizontal line.
            drawVerticalBlock(canvas, fill, block.translated, fg, startSize);
            return;
        }

        TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(fg);
        textPaint.setTextAlign(Paint.Align.LEFT);

        StaticLayout chosen = null;
        int chosenSize = 8;
        for (int size = startSize; size >= 8; size -= 1) {
            textPaint.setTextSize(size);
            StaticLayout layout = buildLayout(block.translated, textPaint, maxWidth);
            if (layout.getHeight() <= maxHeight) {
                chosen = layout;
                chosenSize = size;
                break;
            }
        }
        if (chosen == null) {
            textPaint.setTextSize(8);
            chosen = buildLayout(block.translated, textPaint, maxWidth);
            chosenSize = 8;
        }

        canvas.save();
        canvas.clipRect(fill);
        int textTop = fill.top + pad + Math.max(0, (maxHeight - chosen.getHeight()) / 2);
        canvas.translate(fill.left + pad, textTop);
        chosen.draw(canvas);
        canvas.restore();
    }

    /**
     * Replace only glyph-like (contrasting) pixels inside the text region with
     * the sampled background color, preserving surrounding artwork/background.
     */
    private static void eraseGlyphPixels(Bitmap bitmap, Rect rect, int bg) {
        int left = Math.max(0, rect.left);
        int top = Math.max(0, rect.top);
        int right = Math.min(bitmap.getWidth(), rect.right);
        int bottom = Math.min(bitmap.getHeight(), rect.bottom);
        int w = right - left;
        int h = bottom - top;
        if (w <= 0 || h <= 0) {
            return;
        }
        int[] pixels = new int[w * h];
        bitmap.getPixels(pixels, 0, w, left, top, w, h);
        int br = Color.red(bg);
        int bgc = Color.green(bg);
        int bb = Color.blue(bg);
        boolean[] mask = new boolean[w * h];
        for (int i = 0; i < pixels.length; i++) {
            int c = pixels[i];
            int dr = Math.abs(Color.red(c) - br);
            int dg = Math.abs(Color.green(c) - bgc);
            int db = Math.abs(Color.blue(c) - bb);
            if (Math.max(dr, Math.max(dg, db)) > 55) {
                mask[i] = true;
            }
        }
        boolean[] dilated = mask.clone();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (!mask[y * w + x]) {
                    continue;
                }
                for (int dy = -1; dy <= 1; dy++) {
                    int yy = y + dy;
                    if (yy < 0 || yy >= h) continue;
                    for (int dx = -1; dx <= 1; dx++) {
                        int xx = x + dx;
                        if (xx < 0 || xx >= w) continue;
                        dilated[yy * w + xx] = true;
                    }
                }
            }
        }
        // For every eraser pixel, average the nearby background pixels (the ones
        // not belonging to any glyph) so each character uses its own local
        // background color — important on gradients / screentone / colored bubbles.
        int stride = w + 1;
        int cells = stride * (h + 1);
        int[] sumR = new int[cells];
        int[] sumG = new int[cells];
        int[] sumB = new int[cells];
        int[] sumC = new int[cells];
        for (int y = 0; y < h; y++) {
            int row = (y + 1) * stride;
            int prevRow = y * stride;
            for (int x = 0; x < w; x++) {
                int idx = row + x + 1;
                int p = y * w + x;
                int r = 0, g = 0, b = 0, c = 0;
                if (!dilated[p]) {
                    int col = pixels[p];
                    r = Color.red(col);
                    g = Color.green(col);
                    b = Color.blue(col);
                    c = 1;
                }
                sumR[idx] = r + sumR[idx - 1] + sumR[prevRow + x + 1] - sumR[prevRow + x];
                sumG[idx] = g + sumG[idx - 1] + sumG[prevRow + x + 1] - sumG[prevRow + x];
                sumB[idx] = b + sumB[idx - 1] + sumB[prevRow + x + 1] - sumB[prevRow + x];
                sumC[idx] = c + sumC[idx - 1] + sumC[prevRow + x + 1] - sumC[prevRow + x];
            }
        }
        int radius = Math.max(4, Math.min(10, Math.min(w, h) / 6));
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int p = y * w + x;
                if (!dilated[p]) {
                    continue;
                }
                int x0 = Math.max(0, x - radius);
                int y0 = Math.max(0, y - radius);
                int x1 = Math.min(w - 1, x + radius);
                int y1 = Math.min(h - 1, y + radius);
                int idxA = y0 * stride + x0;
                int idxB = y0 * stride + (x1 + 1);
                int idxC = (y1 + 1) * stride + x0;
                int idxD = (y1 + 1) * stride + (x1 + 1);
                int cnt = sumC[idxD] - sumC[idxB] - sumC[idxC] + sumC[idxA];
                if (cnt > 0) {
                    int avgR = (sumR[idxD] - sumR[idxB] - sumR[idxC] + sumR[idxA]) / cnt;
                    int avgG = (sumG[idxD] - sumG[idxB] - sumG[idxC] + sumG[idxA]) / cnt;
                    int avgB = (sumB[idxD] - sumB[idxB] - sumB[idxC] + sumB[idxA]) / cnt;
                    pixels[p] = Color.rgb(avgR, avgG, avgB);
                } else {
                    pixels[p] = bg;
                }
            }
        }
        bitmap.setPixels(pixels, 0, w, left, top, w, h);
    }

    private static void drawVerticalBlock(Canvas canvas, Rect fill, String text, int fg, int startSize) {
        int pad = 3;
        int maxWidth = Math.max(1, fill.width() - pad * 2);
        int maxHeight = Math.max(1, fill.height() - pad * 2);
        int length = text.length();
        if (length == 0) {
            return;
        }
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(fg);
        paint.setTextAlign(Paint.Align.CENTER);

        int chosen = 8;
        float chosenStep = 8 * 1.12f;
        int chosenPerCol = 1;
        for (int size = Math.max(8, startSize); size >= 8; size--) {
            float step = size * 1.12f;
            int perCol = (int) (maxHeight / step);
            if (perCol < 1) {
                continue;
            }
            int cols = (length + perCol - 1) / perCol;
            if (cols * step <= maxWidth) {
                chosen = size;
                chosenStep = step;
                chosenPerCol = perCol;
                break;
            }
        }
        paint.setTextSize(chosen);
        Paint.FontMetrics fm = paint.getFontMetrics();
        int cols = (length + chosenPerCol - 1) / chosenPerCol;
        canvas.save();
        canvas.clipRect(fill);
        for (int col = 0; col < cols; col++) {
            int start = col * chosenPerCol;
            int count = Math.min(chosenPerCol, length - start);
            float colRight = fill.right - pad;
            float cx = colRight - col * chosenStep - chosenStep / 2f;
            float colHeight = count * chosenStep;
            float y = fill.top + pad + Math.max(0, (maxHeight - colHeight) / 2f);
            for (int j = 0; j < count; j++) {
                String ch = String.valueOf(text.charAt(start + j));
                float baseline = y + (chosenStep - (fm.descent - fm.ascent)) / 2f - fm.ascent;
                canvas.drawText(ch, cx, baseline, paint);
                y += chosenStep;
            }
        }
        canvas.restore();
    }

    private static StaticLayout buildLayout(String text, TextPaint paint, int width) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            return StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setIncludePad(false)
                    .setLineSpacing(0f, 1f)
                    .build();
        }
        //noinspection deprecation
        return new StaticLayout(text, paint, width, Layout.Alignment.ALIGN_CENTER, 1f, 0f, false);
    }

    private static int estimateBackground(Bitmap bitmap, Rect box) {
        int pad = Math.max(5, Math.min(16, Math.min(box.width(), box.height()) / 5));
        int left = Math.max(0, box.left - pad);
        int top = Math.max(0, box.top - pad);
        int right = Math.min(bitmap.getWidth() - 1, box.right + pad);
        int bottom = Math.min(bitmap.getHeight() - 1, box.bottom + pad);
        if (right <= left || bottom <= top) {
            return Color.WHITE;
        }

        Map<Integer, long[]> stats = new HashMap<>();
        int stepX = Math.max(1, (right - left) / 32);
        int stepY = Math.max(1, (bottom - top) / 32);
        // Sample a thin ring around the text box (background of the bubble).
        for (int x = left; x <= right; x += stepX) {
            sample(bitmap, x, top, stats);
            sample(bitmap, x, bottom, stats);
            sample(bitmap, x, Math.min(box.top, bottom), stats);
        }
        for (int y = top; y <= bottom; y += stepY) {
            sample(bitmap, left, y, stats);
            sample(bitmap, right, y, stats);
        }

        int bestColor = Color.WHITE;
        long bestCount = -1;
        for (long[] s : stats.values()) {
            if (s[0] > bestCount) {
                bestCount = s[0];
                bestColor = Color.rgb((int) (s[1] / s[0]), (int) (s[2] / s[0]), (int) (s[3] / s[0]));
            }
        }
        return bestColor;
    }

    private static void sample(Bitmap bitmap, int x, int y, Map<Integer, long[]> stats) {
        x = Math.max(0, Math.min(bitmap.getWidth() - 1, x));
        y = Math.max(0, Math.min(bitmap.getHeight() - 1, y));
        int color = bitmap.getPixel(x, y);
        int r = Color.red(color);
        int g = Color.green(color);
        int b = Color.blue(color);
        int key = ((r >> 5) << 6) | ((g >> 5) << 3) | (b >> 5);
        long[] s = stats.get(key);
        if (s == null) {
            s = new long[4];
            stats.put(key, s);
        }
        s[0]++;
        s[1] += r;
        s[2] += g;
        s[3] += b;
    }

    // ---------------------------------------------------------------------
    // OpenAI compatible translation API
    // ---------------------------------------------------------------------

    private static List<String> translateBatch(TranslationConfig cfg, List<String> texts) throws Exception {
        JSONArray input = new JSONArray();
        for (String t : texts) {
            input.put(t);
        }

        String system = cfg.prompt;
        if (system == null || system.isEmpty()) {
            system = "You are a professional manga translator. Translate every string in the input JSON array into "
                    + cfg.targetLang + ". Keep character names, honorifics, tone and sound effects natural and concise. "
                    + "Reply with ONLY a JSON array of strings with exactly the same number of items and order. No explanations.";
        } else {
            system = system + "\nReply with ONLY a JSON array of strings with exactly the same number of items and order.";
        }

        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "system").put("content", system));
        messages.put(new JSONObject().put("role", "user").put("content", input.toString()));

        JSONObject body = new JSONObject();
        body.put("model", cfg.model);
        body.put("temperature", 0.2);
        body.put("stream", false);
        body.put("messages", messages);

        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint(cfg.baseUrl)).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(120000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        conn.setRequestProperty("Accept", "application/json");
        if (cfg.apiKey != null && !cfg.apiKey.isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + cfg.apiKey);
        }
        try {
            OutputStream os = conn.getOutputStream();
            os.write(payload);
            os.flush();
            os.close();
            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String responseText = readAll(is);
            if (code < 200 || code >= 300) {
                throw new IOException("translation API HTTP " + code + ": " + clip(responseText));
            }
            JSONObject response = new JSONObject(responseText);
            JSONArray choices = response.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                throw new IOException("translation API returned no choices: " + clip(responseText));
            }
            JSONObject message = choices.getJSONObject(0).optJSONObject("message");
            String content = message == null ? null : message.optString("content", "");
            if (content.isEmpty()) {
                throw new IOException("translation API returned empty content");
            }
            JSONArray arr = parseJsonArray(content);
            if (arr == null || arr.length() != texts.size()) {
                throw new IOException("translation API returned unexpected array: " + clip(content));
            }
            List<String> result = new ArrayList<>(arr.length());
            for (int i = 0; i < arr.length(); i++) {
                result.add(arr.optString(i, ""));
            }
            return result;
        } finally {
            conn.disconnect();
        }
    }

    private static String endpoint(String baseUrl) {
        String url = TranslationConfig.normalizeBaseUrl(baseUrl);
        if (url.endsWith("/chat/completions")) {
            return url;
        }
        if (url.endsWith("/v1")) {
            return url + "/chat/completions";
        }
        return url + "/v1/chat/completions";
    }

    private static JSONArray parseJsonArray(String content) {
        int start = content.indexOf('[');
        int end = content.lastIndexOf(']');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return new JSONArray(content.substring(start, end + 1));
        } catch (Exception e) {
            return null;
        }
    }

    private static String readAll(InputStream is) throws IOException {
        if (is == null) {
            return "";
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toString("UTF-8");
        } finally {
            try {
                is.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static String clip(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 300 ? s.substring(0, 300) + "..." : s;
    }

    // ---------------------------------------------------------------------
    // Cache helpers
    // ---------------------------------------------------------------------

    public static boolean hasPageCache(Context context, String pageKey, TranslationConfig cfg) {
        if (pageKey == null || cfg == null) {
            return false;
        }
        String cacheKey = pageKey + "|" + cfg.sourceLang + "|" + cfg.targetLang + "|" + cfg.model
                + "|" + (cfg.prompt == null ? 0 : cfg.prompt.hashCode()) + "|v3";
        File file = new File(TranslationConfig.cacheDir(context), sha1(cacheKey) + ".jpg");
        if (file.exists() && file.length() > 0) {
            return true;
        }
        File skip = new File(TranslationConfig.cacheDir(context), sha1(cacheKey) + ".skip");
        return skip.exists();
    }

    /**
     * Remove the cached translated image for one page under the given config.
     * Returns true if a cache file was deleted.
     */
    public static boolean deletePageCache(Context context, String pageKey, TranslationConfig cfg) {
        if (pageKey == null || cfg == null) {
            return false;
        }
        String cacheKey = pageKey + "|" + cfg.sourceLang + "|" + cfg.targetLang + "|" + cfg.model
                + "|" + (cfg.prompt == null ? 0 : cfg.prompt.hashCode()) + "|v3";
        File file = new File(TranslationConfig.cacheDir(context), sha1(cacheKey) + ".jpg");
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        boolean deleted = false;
        if (file.exists()) {
            deleted = file.delete();
        }
        if (tmp.exists()) {
            tmp.delete();
        }
        File skip = new File(TranslationConfig.cacheDir(context), sha1(cacheKey) + ".skip");
        if (skip.exists()) {
            skip.delete();
            deleted = true;
        }
        return deleted;
    }

    private static void writeCacheMeta(File metaFile, String galleryKey, String galleryLabel, String pageKey) {
        try {
            String k = sanitizeMeta(galleryKey, "legacy");
            String l = sanitizeMeta(galleryLabel, "未命名画廊");
            String p = sanitizeMeta(pageKey, "");
            try (FileOutputStream os = new FileOutputStream(metaFile)) {
                os.write((k + "\n" + l + "\n" + p + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {
        }
    }

    private static String sanitizeMeta(String value, String fallback) {
        if (value == null || value.trim().isEmpty()) {
            return fallback;
        }
        return value.replace('\n', ' ').replace('\r', ' ').trim();
    }

    private static boolean saveJpeg(Bitmap bitmap, File file) {
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        try {
            OutputStream os = new FileOutputStream(tmp);
            boolean ok;
            try {
                ok = bitmap.compress(Bitmap.CompressFormat.JPEG, 90, os);
            } finally {
                os.close();
            }
            if (!ok) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                return false;
            }
            if (file.exists()) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
            return tmp.renameTo(file);
        } catch (IOException e) {
            Log.w(TAG, "save cache failed", e);
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
    }

    private static String sha1(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
