package com.hippo.ehviewer.translation;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * On-device manga-ocr (ViT encoder + BERT decoder, ONNX Runtime) for Japanese
 * manga text blocks, including vertical multi-column bubbles.
 *
 * Ported from the open-source StarFlow manga recognition approach
 * (manga-ocr model: https://huggingface.co/l0wgear/manga-ocr-2025-onnx).
 * Models are downloaded on demand into app-private storage.
 */
public final class MangaOcrEngine {

    private static final String TAG = "MangaOcrEngine";
    private static final String DIR_NAME = "manga_ocr";
    private static final String ENCODER_FILE = "encoder_model.onnx";
    private static final String DECODER_FILE = "decoder_model.onnx";
    private static final String VOCAB_FILE = "vocab.txt";
    private static final String[] BASES = {
            "https://hf-mirror.com/l0wgear/manga-ocr-2025-onnx/resolve/main/",
            "https://huggingface.co/l0wgear/manga-ocr-2025-onnx/resolve/main/"
    };
    private static final int IMAGE_SIZE = 224;
    private static final int MAX_NEW_TOKENS = 160;
    private static final int BOS = 2;
    private static final int EOS = 3;
    private static final int PAD = 0;

    private static MangaOcrEngine sInstance;

    private final OrtEnvironment mEnv;
    private final OrtSession mEncoder;
    private final OrtSession mDecoder;
    private final Map<Integer, String> mIdToToken = new HashMap<>();

    private MangaOcrEngine(Context context) throws Exception {
        mEnv = OrtEnvironment.getEnvironment();
        File dir = modelDir(context);
        OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
        try {
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
            opts.setIntraOpNumThreads(2);
        } catch (Throwable ignored) {
        }
        mEncoder = mEnv.createSession(new File(dir, ENCODER_FILE).getAbsolutePath(), opts);
        mDecoder = mEnv.createSession(new File(dir, DECODER_FILE).getAbsolutePath(), opts);
        loadVocab(new File(dir, VOCAB_FILE));
    }

    public static File modelDir(Context context) {
        File dir = new File(context.getFilesDir(), DIR_NAME);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static boolean isReady(Context context) {
        File dir = modelDir(context);
        File enc = new File(dir, ENCODER_FILE);
        File dec = new File(dir, DECODER_FILE);
        File voc = new File(dir, VOCAB_FILE);
        return enc.exists() && dec.exists() && voc.exists()
                && enc.length() > 1000 && dec.length() > 1000 && voc.length() > 100;
    }

    public static synchronized MangaOcrEngine get(Context context) throws Exception {
        if (sInstance == null) {
            sInstance = new MangaOcrEngine(context.getApplicationContext());
        }
        return sInstance;
    }

    /**
     * Recognize the Japanese text in a text-region crop (a bubble or a text block).
     * Returns an empty string on failure.
     */
    public static String recognize(Context context, Bitmap block) {
        if (block == null || block.getWidth() < 2 || block.getHeight() < 2) {
            return "";
        }
        try {
            MangaOcrEngine engine = get(context);
            return engine.recognizeInternal(block);
        } catch (Throwable t) {
            Log.w(TAG, "manga-ocr recognize failed", t);
            return "";
        }
    }

    private synchronized String recognizeInternal(Bitmap bitmap) {
        Bitmap resized = Bitmap.createScaledBitmap(bitmap, IMAGE_SIZE, IMAGE_SIZE, true);
        float[] data = new float[3 * IMAGE_SIZE * IMAGE_SIZE];
        try {
            int[] pixels = new int[IMAGE_SIZE * IMAGE_SIZE];
            resized.getPixels(pixels, 0, IMAGE_SIZE, 0, 0, IMAGE_SIZE, IMAGE_SIZE);
            int plane = IMAGE_SIZE * IMAGE_SIZE;
            for (int i = 0; i < pixels.length; i++) {
                int p = pixels[i];
                data[i] = ((p >> 16 & 0xFF) / 255.0f - 0.5f) / 0.5f;
                data[plane + i] = ((p >> 8 & 0xFF) / 255.0f - 0.5f) / 0.5f;
                data[2 * plane + i] = ((p & 0xFF) / 255.0f - 0.5f) / 0.5f;
            }
        } finally {
            if (resized != bitmap) {
                resized.recycle();
            }
        }

        try (OnnxTensor pixelValues = OnnxTensor.createTensor(mEnv, FloatBuffer.wrap(data),
                new long[]{1, 3, IMAGE_SIZE, IMAGE_SIZE})) {
            Map<String, OnnxTensor> encoderInputs = Collections.singletonMap("pixel_values", pixelValues);
            try (OrtSession.Result encoderResult = mEncoder.run(encoderInputs)) {
                OnnxTensor hidden = (OnnxTensor) encoderResult.get("last_hidden_state").get();
                List<Integer> ids = new ArrayList<>();
                ids.add(BOS);
                long[] inputIds = new long[MAX_NEW_TOKENS + 1];
                for (int step = 0; step < MAX_NEW_TOKENS; step++) {
                    for (int i = 0; i < ids.size(); i++) {
                        inputIds[i] = ids.get(i);
                    }
                    long[] shape = {1, ids.size()};
                    long[] next = {EOS};
                    try (OnnxTensor idsTensor = OnnxTensor.createTensor(mEnv, LongBuffer.wrap(inputIds, 0, ids.size()), shape)) {
                        Map<String, OnnxTensor> decoderInputs = new HashMap<>();
                        decoderInputs.put("input_ids", idsTensor);
                        decoderInputs.put("encoder_hidden_states", hidden);
                        try (OrtSession.Result decoderResult = mDecoder.run(decoderInputs)) {
                            OnnxTensor logits = (OnnxTensor) decoderResult.get("logits").get();
                            long[] logitsShape = logits.getInfo().getShape();
                            int vocab = (int) logitsShape[2];
                            int offset = (ids.size() - 1) * vocab;
                            FloatBuffer buffer = logits.getFloatBuffer();
                            int bestId = EOS;
                            float best = Float.NEGATIVE_INFINITY;
                            for (int t = 0; t < vocab; t++) {
                                float v = buffer.get(offset + t);
                                if (v > best) {
                                    best = v;
                                    bestId = t;
                                }
                            }
                            next[0] = bestId;
                        }
                    }
                    int nextId = (int) next[0];
                    if (nextId == EOS) {
                        break;
                    }
                    ids.add(nextId);
                }
                return decode(ids);
            }
        } catch (Throwable t) {
            Log.w(TAG, "manga-ocr inference failed", t);
            return "";
        }
    }

    private String decode(List<Integer> ids) {
        StringBuilder sb = new StringBuilder();
        for (int id : ids) {
            if (id == BOS || id == EOS || id == PAD) {
                continue;
            }
            String token = mIdToToken.get(id);
            if (token == null) {
                continue;
            }
            if (token.startsWith("##")) {
                sb.append(token.substring(2));
            } else {
                sb.append(token);
            }
        }
        return sb.toString().replace(" ##", "").replace("##", "").replace(" ", "").trim();
    }

    private void loadVocab(File file) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int index = 0;
            while ((line = reader.readLine()) != null) {
                String token = line.trim();
                if (!token.isEmpty()) {
                    mIdToToken.put(index, token);
                }
                index++;
            }
        }
    }

    // ---------------------------------------------------------------------
    // Model download (runs on a background thread)
    // ---------------------------------------------------------------------

    public interface DownloadListener {
        void onProgress(String fileName, int percent);

        void onDone(boolean ok, String message);
    }

    public static void downloadAsync(final Context context, final DownloadListener listener) {
        new Thread(() -> {
            String[] names = {VOCAB_FILE, ENCODER_FILE, DECODER_FILE};
            try {
                File dir = modelDir(context);
                for (String name : names) {
                    File target = new File(dir, name);
                    if ("vocab.txt".equals(name) ? target.length() > 100 : target.length() > 1000) {
                        continue;
                    }
                    downloadWithFallback(name, target, listener);
                }
                // Reset a possibly half-ready singleton.
                reset();
                listener.onDone(true, "日漫 OCR 模型下载完成");
            } catch (Throwable t) {
                Log.w(TAG, "download failed", t);
                listener.onDone(false, "下载失败: " + t.getMessage());
            }
        }, "MangaOcrDownload").start();
    }

    public static synchronized void reset() {
        if (sInstance != null) {
            try {
                sInstance.close();
            } catch (Throwable ignored) {
            }
            sInstance = null;
        }
    }

    private void close() {
        try {
            mEncoder.close();
        } catch (Throwable ignored) {
        }
        try {
            mDecoder.close();
        } catch (Throwable ignored) {
        }
    }

    private static void downloadWithFallback(String name, File target, DownloadListener listener) throws IOException {
        IOException last = null;
        for (String base : BASES) {
            URL url = new URL(base + name);
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(20000);
                conn.setReadTimeout(60000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                conn.setInstanceFollowRedirects(true);
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    throw new IOException("HTTP " + code);
                }
                long total = conn.getContentLengthLong();
                File tmp = new File(target.getParentFile(), target.getName() + ".part");
                try (InputStream is = conn.getInputStream();
                     OutputStream os = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[64 * 1024];
                    long got = 0;
                    long lastPct = -1;
                    int n;
                    while ((n = is.read(buf)) != -1) {
                        os.write(buf, 0, n);
                        got += n;
                        int pct = total > 0 ? (int) (got * 100 / total) : -1;
                        if (pct >= 0 && pct != lastPct && (pct == 100 || pct / 5 != lastPct / 5)) {
                            lastPct = pct;
                            listener.onProgress(name, pct);
                        }
                    }
                }
                if (target.exists()) {
                    //noinspection ResultOfMethodCallIgnored
                    target.delete();
                }
                if (!tmp.renameTo(target)) {
                    throw new IOException("rename failed");
                }
                return;
            } catch (IOException e) {
                last = e;
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }
        throw last != null ? last : new IOException("download failed");
    }
}
