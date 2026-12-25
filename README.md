# EhViewer Real-time In-Page Manga Translation（实时嵌字漫画翻译）

**English** | [简体中文](README.zh-CN.md)

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

> **Wish the manga you are reading could simply translate itself — right inside the page?**

This is a modified build of [Ehviewer_CN_SXJ](https://github.com/xiaojieonly/Ehviewer_CN_SXJ) with a complete manga translation pipeline built into the reader. When a page appears, it runs on-device OCR, sends the recognized text to **your own OpenAI-compatible API**, erases only the original glyph pixels, and draws the translation back into the page image. The translated page is cached, so revisiting it is instant and costs no extra API calls.

Because the translation lives in the page bitmap itself, it turns, scrolls, and zooms with the manga — no screen-coordinate overlay floating above the reader.

![Transparent translation rendered over a gradient bubble](docs/screenshots/transparent-erase.png)

## Why this fork

- You read manga in English, Japanese, or other languages and want Chinese translations without leaving the page.
- You already have an OpenAI-compatible API (DeepSeek, OpenAI, Zhipu, SiliconFlow, Ollama, ...) and want to plug it in.
- You care about layout: vertical Japanese should stay vertical, original and translation should be easy to switch between, and background removal should not leave big white rectangles.
- You want local manga OCR for vertical Japanese text, with no cloud OCR service required.

## Features

- **Automatic page translation** — after a page is decoded, text blocks (speech bubbles, narration, inner monologue, footer text) are recognized and translated in the background, then replaced on the page. Results are cached per page.
- **Bring your own API** — any OpenAI-compatible `/chat/completions` endpoint. Configure Base URL, API key, model name, target language and system prompt in the app. Base URLs without `https://` or with a `domain.v1` typo are normalized automatically.
- **On-device multiple OCR engines** — bundled ML Kit models for Japanese, Chinese, Korean and Latin (`ja` / `zh` / `ko` / `en`), plus an optional ~141 MB [manga-ocr](https://huggingface.co/l0wgear/manga-ocr-2025-onnx) ONNX model for vertical Japanese manga text. The model is downloaded inside the app (hf-mirror.com first, then huggingface.co) and runs locally with ONNX Runtime.
- **Vertical source → vertical translation** — blocks are classified as vertical using line-box orientation, merged-block aspect ratio and a Japanese multi-column shape hint. Vertical translations are laid out in right-to-left columns instead of a single cramped horizontal line.
- **Per-glyph background erase** — the original glyph pixels (and a 1 px anti-aliasing halo) are replaced with the average of nearby non-glyph background pixels, sampling each area separately. Gradients, colored bubbles and screentone stay intact; the translated text is drawn on a transparent background without a covering rectangle.
- **Consistent font sizing** — a page-wide base font size (about 36 px on a 1080 px wide page) is used for translated text; a block shrinks only when its content cannot fit.
- **Original / translation toggle** — the reader menu has a “Show original” checkbox. Switch to the untouched page and back to the cached translation instantly, with no extra OCR or API request.
- **Skip pages that are already Chinese** — when the target is Chinese and OCR finds Han characters with no kana, the page is treated as already translated, left untouched, and marked with a `.skip` file.
- **Manual controls** — “Translate this page (force retranslate)”, “Auto-translate pages” toggle, “Translation progress” (cached X / N, plus pre-translate uncached pages), “Translation cache manager”, and “Pre-translate whole book (background)”.
- **Cache manager** — lists cached pages and storage size per gallery, allows deleting one gallery’s cache or clearing everything; old entries without metadata are grouped under “Legacy / ungrouped cache”.
- **Visible failures** — the translation progress dialog shows the most recent error (for example invalid API key or URL) instead of failing silently.
- **No forced page redownload** — switching original/translation or retranslating re-decodes the already fetched page instead of forcing an online gallery to download it again.

## Screenshots

| Original mode (can toggle back) | Translation embedded in the page |
| --- | --- |
| <img src="docs/screenshots/original-mode.png" width="270" /> | <img src="docs/screenshots/translated-mode.png" width="270" /> |

| Vertical Japanese → vertical Chinese | Reader menu |
| --- | --- |
| <img src="docs/screenshots/vertical-translation.png" width="270" /> | <img src="docs/screenshots/emulator-reader-menu.png" width="270" /> |

> Screenshots use synthetic test pages; the translated sentences in some screenshots come from a local mock server and are for layout verification only. With a real API the text is whatever the model returns.

## Requirements

- Android 6.0+ (minSdk 23; built with compileSdk 35, targetSdk 30); arm64 devices recommended
- The project builds with JDK 21, Android SDK platform 35, build-tools 35.0.0, CMake 3.22.1 and NDK 28.2.13676358
- For the optional manga-ocr model: about 141 MB of free space; ~150 MB of network data for the first download
- An OpenAI-compatible API endpoint, API key and model name

## Installation and first run

1. Build the APK from source (see **Build from source** below) and install it — or download it from a GitHub Release if one has been published. The debug build uses package name `com.xjs.ehviewer.debug`, so it can be installed alongside the original app.
2. Open any gallery (online, local directory or archive).
3. Tap the upper-middle third of the reading screen to open the reader menu, then choose **漫画翻译设置… (Manga translation settings)**.
   - **API URL**: the provider's **Base URL**, usually ending in `/v1` — for example `https://api.deepseek.com/v1`. The app appends `/chat/completions` automatically. See the detailed rules below.
   - **API Key**: one key on a single line (for example `sk-...`); do not paste cookies or multi-line text
   - **Model**: exactly as shown by your provider, e.g. `deepseek-chat`
   - **Source OCR language**: `ja` (Japanese), `en` (English), `zh` (Chinese), `ko` (Korean)
   - **Target language**: `简体中文` by default (editable)
   - For Japanese manga, tap **下载日漫 OCR 模型（约 141MB）** and wait until the status says ready, then save.
4. Turn pages normally; translation starts automatically. Tap **翻译本页** to force retranslation of the current page.
5. To translate ahead of time, tap **预翻译整本（后台）…**.
6. To compare with the source, tick **显示原文**; untick it to return to the translation.

## API address rules (OpenAI-compatible format)

### The short rule

Fill **API URL** with the provider's **Base URL** (usually ends with `/v1`), and the app will append `/chat/completions` for you.

![OpenAI-compatible API settings example](docs/screenshots/api-settings-example.png)

| What you type in API URL | Final request URL used by the app | Result |
| --- | --- | --- |
| `https://api.deepseek.com/v1` ✅ **recommended** | `https://api.deepseek.com/v1/chat/completions` | Correct |
| `https://api.deepseek.com/v1/chat/completions` ✅ | `https://api.deepseek.com/v1/chat/completions` | Correct (full endpoint) |
| `https://api.deepseek.com` ✅ | `https://api.deepseek.com/v1/chat/completions` | Correct (the app adds `/v1`) |
| `https://example.com/api/paas/v4/chat/completions` ✅ | same | Correct for providers whose path is not `/v1` |
| `api.deepseek.com.v1` ❌ | (new versions try to auto-fix to `https://api.deepseek.com/v1`) | Wrong input — dots instead of slashes; do not rely on auto-fix |
| `https://api.deepseek.com/v1/chat/completions?x=1` ❌ | not supported | Remove query strings and whitespace |
| `sk-...` pasted into **API URL** ❌ | — | The key belongs in the **API Key** field, not the URL field |

Notes:

- Always use a real protocol: `https://` (or `http://` only for a local service such as Ollama at `http://127.0.0.1:11434/v1`).
- `https://api.deepseek.com.v1` is **wrong**: the path separator is a slash `/`, so it must be `https://api.deepseek.com/v1`.
- **API Key** must be a single line, normally starting with `sk-`. Do not paste a cookie, HTML, or multi-line text; a newline in the header makes the request fail immediately.
- **Model** must be the exact model ID accepted by the provider, e.g. `deepseek-chat`, not the display name on the website.
- The target protocol is the standard OpenAI Chat Completions API: `POST <API URL>/chat/completions`, header `Authorization: Bearer <API Key>`, JSON body `{"model": "...", "messages": [...], "stream": false}`. The app sends all text blocks of a page as a JSON array and instructs the model to return a JSON array of strings in the same order; a provider whose response cannot be parsed that way will show an error in **翻译进度…** and leave the page untranslated.

### Common provider examples

| Provider | API URL (Base URL) | Model example | Notes |
| --- | --- | --- | --- |
| DeepSeek | `https://api.deepseek.com/v1` | `deepseek-chat` | verified in this project |
| OpenAI | `https://api.openai.com/v1` | `gpt-4o-mini` (or any chat model on your account) | needs your own OpenAI key |
| SiliconFlow | `https://api.siliconflow.cn/v1` | the model ID from its console | |
| Ollama (local) | `http://127.0.0.1:11434/v1` | the local model name, e.g. `qwen2.5:7b` | HTTP is allowed; device must reach the host |
| Zhipu GLM | `https://open.bigmodel.cn/api/paas/v4/chat/completions` | model ID from its console | full endpoint because its path is `/api/paas/v4`, not `/v1` |

> If your provider gives a Base URL with a non-standard path (not ending in `/v1`), enter the **complete chat completions URL** ending in `/chat/completions`. API keys are never included in this repository.

## Reader menu

Tap the upper-middle third of the reading page:

1. **漫画翻译设置…** — API settings, OCR source language, target language, prompt, auto-translate switch, manga-ocr model download, clear all cached translations.
2. **翻译本页（强制重翻）** — delete the current page’s cached translation and redo OCR + API even when auto-translate is off.
3. **显示原文（勾选=原文，不勾=译文）** — toggle between the original image and cached translation for the current and following pages.
4. **自动翻译页面（翻页后自动识别）** — global auto-translate switch.
5. **翻译进度…** — shows `cached X / N`, offers “pre-translate uncached pages”, and shows the latest translation error.
6. **译图缓存管理…** — list cached pages / size per gallery and delete gallery cache or all cache.
7. **预翻译整本（后台）…** — queue translation of the entire book, with a live progress dialog.

## How it works

1. A page image is decoded by the gallery provider; `TranslationManager` intercepts the decoded image.
2. ML Kit detects text lines/columns and merges nearby blocks into paragraphs (bubbles, narration, footers, etc.).
3. For Japanese with the manga-ocr model installed, each merged region is cropped and re-recognized locally by manga-ocr (ViT encoder + BERT decoder, ONNX Runtime Android).
4. If the target language is Chinese and recognized text is Han characters without kana, the page is marked as already Chinese (`.skip`) and left unchanged.
5. All recognized blocks are sent in one JSON-array request to the configured OpenAI-compatible API; the model is asked to return an equal-length JSON string array.
6. Translation is drawn into the page:
   - erase glyph-like pixels with the local average background color;
   - horizontal blocks wrap to the block width;
   - vertical blocks lay out right-to-left in columns;
   - a page-wide base font size is used, reduced only to fit.
7. The translated bitmap is stored as `files/translation_cache/<hash>.jpg` with `<hash>.meta` (gallery key/label/page key); skipped pages get `<hash>.skip`. Revisited pages hit the cache directly.

## Build from source

```powershell
git clone <this-repository-url> EhViewer-Translator
cd EhViewer-Translator

# Create local.properties with sdk.dir pointing to your Android SDK
# local.properties is git-ignored and must not be committed.
$env:JAVA_HOME = 'C:\path\to\jdk-21'
$env:ANDROID_HOME = 'C:\path\to\Android\Sdk'
.\gradlew.bat --no-daemon app:assembleDebug
```

Output APK: `app\build\outputs\apk\appRelease\debug\app-appRelease-debug.apk`.

On Linux/macOS use `./gradlew app:assembleDebug`. First build downloads Gradle dependencies and the ML Kit / ONNX Runtime artifacts.

## Project structure and changes

New files:

- `app/src/main/java/com/hippo/ehviewer/translation/TranslationConfig.java` — preferences, URL normalization, cache directory helpers
- `app/src/main/java/com/hippo/ehviewer/translation/TranslationManager.java` — OCR, clustering, Chinese-page skip, API call, glyph erasure, layout, cache, error state
- `app/src/main/java/com/hippo/ehviewer/translation/MangaOcrEngine.java` — manga-ocr ONNX engine and model download
- `app/src/main/java/com/hippo/ehviewer/translation/TranslationSettingsDialog.java` — settings dialog
- `docs/TRANSLATION.md` — implementation and test notes
- `docs/screenshots/` — screenshots used in this README

Modified files:

- `app/build.gradle` — ML Kit text recognition (Japanese/Chinese/Korean/Latin 16.0.1) and `onnxruntime-android:1.19.0`
- `app/src/main/java/com/hippo/ehviewer/gallery/{EhGalleryProvider,DirGalleryProvider,ArchiveGalleryProvider}.java` — connect decoded pages to the translator, expose page/gallery keys
- `app/src/main/java/com/hippo/lib/glgallery/GalleryProvider.java` — `translateAgain` / `refreshPage`, forced-retranslate tracking, gallery metadata hooks
- `app/src/main/java/com/hippo/ehviewer/ui/GalleryActivity.java` — reader menu, progress dialog, cache manager, pre-translate-all, original/translation toggle, auto-translate toggle
- `app/src/main/res/layout/dialog_gallery_menu.xml` — translation menu entries
- `app/src/main/res/xml/network_security_config.xml` — allow cleartext HTTP for local/LAN API endpoints

For detailed notes see [docs/TRANSLATION.md](docs/TRANSLATION.md).

## Verification

- Build: `.\gradlew.bat --no-daemon app:assembleDebug` succeeds.
- Emulator (Android 11 x86_64): synthetic Japanese horizontal and vertical pages translated with a mock OpenAI-compatible server; cache hit verified; original/translation toggle verified without extra API calls; progress dialog and cache manager verified; Japanese manga-ocr model download and recognition verified; Chinese-page skip verified.
- Real device (Xiaomi 2210132C, Android 16): debug APK installed; with a real DeepSeek API (`https://api.deepseek.com/v1`, model `deepseek-chat`) two English test pages were translated and rendered in the page; logs showed no `MangaTranslator` errors.
- Known gaps: see below.

## Known limitations

- OCR: ML Kit may miss small, rotated, low-contrast or highly stylized text; manga-ocr only handles Japanese manga text. The minimum box filter is lowered to 8 px, but some text boxes can still be missed.
- Glyph erasure is a pixel-contrast heuristic: on very complex backgrounds or when source text has low contrast, faint stroke traces or slight over-erasure may remain. No deep inpainting is done.
- Vertical detection is heuristic (line-box orientation, block aspect ratio, Japanese multi-column square hint); unusual mixed layouts may be misclassified.
- Translation is per-block with no cross-page context or glossary; output quality depends on the chosen model and prompt.
- Only the “target is Chinese and page is already Chinese” auto-skip is implemented; source-language selection is manual.
- Cache keys include source/target/model/prompt/version; changing any of them creates a new cache entry, so clear old cache entries in the cache manager.
- The manga-ocr model is ~141 MB and first load / per-bubble inference can take seconds to tens of seconds on phone CPU.
- The provided APK uses the debug signing key and package suffix `.debug`; configure a release signing key for a production build.
- Some online image sources with hotlink/access restrictions may still fail to load, independent of translation.

## License and third-party notices

- This project is a modified work of [xiaojieonly/Ehviewer_CN_SXJ](https://github.com/xiaojieonly/Ehviewer_CN_SXJ) and is distributed under the **GNU General Public License v3**; see [LICENSE](LICENSE).
- Upstream EhViewer by Hippo Seven and Ehviewer_CN_SXJ maintainers.
- Manga OCR model: [l0wgear/manga-ocr-2025-onnx](https://huggingface.co/l0wgear/manga-ocr-2025-onnx), based on [kha-white/manga-ocr](https://github.com/kha-white/manga-ocr); ONNX inference approach referenced from [xujunjiex/StarFlow](https://github.com/xujunjiex/StarFlow) (LGPL-3.0).
- Google ML Kit Text Recognition v2, Microsoft ONNX Runtime.
- No API key is embedded: users supply their own OpenAI-compatible API credentials.
- Third-party components and notices: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md); contribution guide: [CONTRIBUTING.md](CONTRIBUTING.md); changelog: [CHANGELOG.md](CHANGELOG.md).
