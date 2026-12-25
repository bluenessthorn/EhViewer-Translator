package com.hippo.ehviewer.translation;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;

/**
 * Configuration and persistent cache helpers for the built-in manga translator.
 */
public final class TranslationConfig {

    private static final String PREFS = "manga_translation";

    public boolean autoTranslate;
    public boolean showOriginal;
    public String baseUrl;
    public String apiKey;
    public String model;
    public String targetLang;
    public String sourceLang;
    public String prompt;

    private TranslationConfig() {
    }

    public static TranslationConfig load(Context context) {
        SharedPreferences sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        TranslationConfig cfg = new TranslationConfig();
        cfg.autoTranslate = sp.getBoolean("auto_translate", true);
        cfg.showOriginal = sp.getBoolean("show_original", false);
        cfg.baseUrl = normalizeBaseUrl(sp.getString("base_url", ""));
        cfg.apiKey = sp.getString("api_key", "").trim();
        cfg.model = sp.getString("model", "deepseek-chat").trim();
        cfg.targetLang = sp.getString("target_lang", "简体中文").trim();
        cfg.sourceLang = sp.getString("source_lang", "ja").trim();
        cfg.prompt = sp.getString("prompt", "").trim();
        return cfg;
    }

    public static void save(Context context, TranslationConfig cfg) {
        SharedPreferences sp = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit()
                .putBoolean("auto_translate", cfg.autoTranslate)
                .putBoolean("show_original", cfg.showOriginal)
                .putString("base_url", normalizeBaseUrl(cfg.baseUrl))
                .putString("api_key", cfg.apiKey == null ? "" : cfg.apiKey.trim())
                .putString("model", cfg.model == null || cfg.model.trim().isEmpty() ? "deepseek-chat" : cfg.model.trim())
                .putString("target_lang", cfg.targetLang == null || cfg.targetLang.trim().isEmpty() ? "简体中文" : cfg.targetLang.trim())
                .putString("source_lang", cfg.sourceLang == null || cfg.sourceLang.trim().isEmpty() ? "ja" : cfg.sourceLang.trim())
                .putString("prompt", cfg.prompt == null ? "" : cfg.prompt.trim())
                .apply();
    }

    /**
     * Be forgiving about hand-typed API addresses: add https:// when missing,
     * strip trailing slashes and turn a common "domain.v1" typo into "domain/v1".
     */
    public static String normalizeBaseUrl(String raw) {
        if (raw == null) {
            return "";
        }
        String url = raw.trim();
        if (url.isEmpty()) {
            return "";
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        if (url.endsWith(".v1")) {
            url = url.substring(0, url.length() - 3) + "/v1";
        }
        return url;
    }

    public boolean isReady() {
        return autoTranslate && baseUrl != null && !baseUrl.isEmpty();
    }

    public static File cacheDir(Context context) {
        File dir = new File(context.getFilesDir(), "translation_cache");
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        return dir;
    }

    public static void clearCache(Context context) {
        File dir = cacheDir(context);
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }
}
