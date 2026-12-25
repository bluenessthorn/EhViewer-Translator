package com.hippo.ehviewer.translation;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Simple settings dialog for the built-in manga translator.
 */
public final class TranslationSettingsDialog {

    private TranslationSettingsDialog() {
    }

    public static void show(final Context context) {
        final TranslationConfig cfg = TranslationConfig.load(context);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * context.getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        final EditText baseUrl = addField(context, root, "API 地址（OpenAI 兼容）", "例如 https://api.deepseek.com/v1", cfg.baseUrl, InputType.TYPE_TEXT_VARIATION_URI);
        final EditText apiKey = addField(context, root, "API Key", "sk-...", cfg.apiKey, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText model = addField(context, root, "模型名", "deepseek-chat", cfg.model, InputType.TYPE_CLASS_TEXT);
        final EditText sourceLang = addField(context, root, "OCR 源语言", "ja / zh / ko / en", cfg.sourceLang, InputType.TYPE_CLASS_TEXT);
        final EditText targetLang = addField(context, root, "目标语言", "简体中文", cfg.targetLang, InputType.TYPE_CLASS_TEXT);
        final EditText prompt = addField(context, root, "自定义提示词（可留空）", "留空使用漫画口语翻译提示词", cfg.prompt, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        prompt.setMinLines(3);

        final CheckBox auto = new CheckBox(context);
        auto.setText("自动翻译（每页显示后自动翻译并嵌入图片）");
        auto.setChecked(cfg.autoTranslate);
        root.addView(auto);

        final TextView ocrStatus = new TextView(context);
        ocrStatus.setTextSize(12);
        updateOcrStatus(context, ocrStatus);
        root.addView(ocrStatus);

        final android.widget.Button download = new android.widget.Button(context);
        download.setText("下载日漫 OCR 模型（约 141MB）");
        download.setOnClickListener(v -> {
            download.setEnabled(false);
            ocrStatus.setText(MangaOcrEngine.isReady(context) ? "日漫 OCR 模型已就绪" : "开始下载日漫 OCR 模型…");
            final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
            MangaOcrEngine.downloadAsync(context, new MangaOcrEngine.DownloadListener() {
                @Override
                public void onProgress(String fileName, int percent) {
                    main.post(() -> ocrStatus.setText("正在下载 " + fileName + " … " + percent + "%"));
                }

                @Override
                public void onDone(boolean ok, String message) {
                    main.post(() -> {
                        download.setEnabled(true);
                        ocrStatus.setText(ok ? "日漫 OCR 模型已就绪" : message);
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
                    });
                }
            });
        });
        root.addView(download);

        TextView tip = new TextView(context);
        tip.setTextSize(12);
        tip.setText("API 地址填 OpenAI 兼容的 Base URL（通常以 /v1 结尾），如 https://api.deepseek.com/v1，程序会自动补 /chat/completions；" +
                "注意路径分隔符是斜杠 / 而不是点。非 /v1 路径的服务商请填以 /chat/completions 结尾的完整地址。\n" +
                "API Key 只填一行密钥（通常以 sk- 开头），不要粘贴 cookie 或带换行的内容。\n" +
                "翻译结果会缓存到应用私有目录，翻过的页再次打开直接显示译图。源语言可选 ja/zh/ko/en。");
        root.addView(tip);

        ScrollView scroll = new ScrollView(context);
        scroll.addView(root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(context)
                .setTitle("漫画翻译设置")
                .setView(scroll)
                .setPositiveButton("保存", (dialog, which) -> {
                    cfg.autoTranslate = auto.isChecked();
                    cfg.baseUrl = baseUrl.getText().toString().trim();
                    cfg.apiKey = apiKey.getText().toString().trim();
                    cfg.model = model.getText().toString().trim();
                    cfg.sourceLang = sourceLang.getText().toString().trim().toLowerCase();
                    cfg.targetLang = targetLang.getText().toString().trim();
                    cfg.prompt = prompt.getText().toString().trim();
                    TranslationConfig.save(context, cfg);
                    Toast.makeText(context, "已保存翻译设置", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("取消", null)
                .setNeutralButton("清空译图缓存", (dialog, which) -> {
                    TranslationConfig.clearCache(context);
                    Toast.makeText(context, "译图缓存已清空", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private static void updateOcrStatus(Context context, TextView status) {
        status.setText(MangaOcrEngine.isReady(context)
                ? "日漫 OCR 模型：已就绪（竖排日文用 manga-ocr 识别）"
                : "日漫 OCR 模型：未下载（竖排日文会退回 ML Kit，识别顺序容易乱）");
    }

    private static EditText addField(Context context, LinearLayout parent, String label, String hint, String value, int inputType) {
        TextView labelView = new TextView(context);
        labelView.setText(label);
        labelView.setTextSize(13);
        labelView.setPadding(0, 10, 0, 0);
        parent.addView(labelView);

        EditText edit = new EditText(context);
        edit.setHint(hint);
        edit.setText(value);
        edit.setSingleLine((inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0);
        edit.setInputType(inputType);
        edit.setTransformationMethod((inputType & InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0
                ? android.text.method.PasswordTransformationMethod.getInstance() : null);
        parent.addView(edit);
        return edit;
    }
}
