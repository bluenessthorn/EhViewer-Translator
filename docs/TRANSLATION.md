# EhViewer 内置漫画翻译（方案3原型）

基于 `xiaojieonly/Ehviewer_CN_SXJ` 分支 `BiLi_PC_Gamer`（commit d8240f9，v2.0.2.11）改造。

## 做了什么

- 阅读器显示一页后，后台自动对该页做 OCR（ML Kit，本机）→ 调用你配置的 OpenAI 兼容 API 翻译 → 把译文画回原图（覆盖原文）→ 作为新的页面图片替换显示。
- 译图按页缓存到应用私有目录；再次打开同一页直接读取缓存，不再调 API。
- 阅读器菜单（点击阅读界面中间呼出）新增：
  - **漫画翻译设置…**：填写 API 地址、API Key、模型名、OCR 源语言（ja/zh/ko/en）、目标语言、自定义提示词、自动翻译开关，可清空译图缓存，以及下载日漫 OCR 模型。
  - **翻译本页（强制重翻）**：删除当前页的译图缓存并强制重新识别、重新调用 API，翻译完替换当前页；即使关闭“自动翻译”也能手动触发。模拟器实测：点击后 mock API 只多出当前页 1 次请求，当前页译图被更新。
  - **显示原文（勾选=原文，不勾=译文）**：切到原文时当前页立即显示未修改原图，已有译图仍留在缓存中；再取消勾选立即切回译图，两次切换都不会重新 OCR 或调用 API。翻译仍在后台进行并缓存，翻页也遵循同一模式。
  - **自动翻译页面（翻页后自动识别）** 开关：阅读器菜单里直接切换，立即写入 `auto_translate` 配置。
  - **译文大小跟随原文**：合并文字块前先按 ML Kit 每行/每列文本框估算原文字号（横排行高 / 竖排列宽 × 0.85，取合并组内 75 分位），译文从该字号开始尝试排版，放不下才逐级缩小。模拟器对比：同一测试页切换原文/译文，中文译文字高与原文接近，不再被统一放大或缩得过小。
  - **翻译进度…**：弹出进度窗口，显示“已缓存译图：X / N 页”，每秒刷新；底部「预翻译未缓存页」按钮只把没有译图缓存的页加入后台翻译队列，完成后显示“全部 N 页的译图都已缓存”。模拟器实测 2/3 → 触发后 +1 次 API 请求 → 3/3。
  - **预翻译整本（后台）…**：确认后对整本所有页排队加载并翻译，只对未缓存页调用 API，并自动弹出上面的翻译进度窗口；之后翻页会直接命中缓存或已翻译结果。
- 翻译缓存 key 不再包含图片尺寸（只按 gid/文件名/压缩包 + 页码），以便“翻译当前页”精确定位并删除单页缓存。
- 译文直接画在页面位图上，因此**翻页、切换排版、滚动、缩放时跟随页面本身**，不是屏幕坐标悬浮层。

## 竖排日文 OCR（manga-ocr）

ML Kit 对竖排日文会按列切碎并乱序（实测把`きょうはいい天気ですね`识别成`でていき きようは すんいよ ねき`）。因此加入了可选的 **manga-ocr ONNX 引擎**（编码器 ViT + 解码器 BERT，来自 `l0wgear/manga-ocr-2025-onnx`，实现参考 StarFlow）：

- 设置对话框里有「下载日漫 OCR 模型（约 141MB）」按钮，下载 `vocab.txt`、`encoder_model.onnx`、`decoder_model.onnx` 到应用私有目录（优先 hf-mirror.com，失败回退 huggingface.co）。
- 模型就绪后，源语言为 `ja` 时每个气泡区域会先裁图送给 manga-ocr 识别，再送翻译 API；未下载则回退 ML Kit（竖排效果差）。
- 模拟器实测：`おはようございます`、`きょうはいいてんきですね`、`ちょっとまって`、`これはわたしのたいせつなほんです` 均按正确顺序识别（对比 ML Kit 的乱序碎片），见 `docs/screenshots/emulator-manga-ocr-vertical.png`。AI 翻译结果用真实 API 时才是中文，测试时 mock 只回显原文加【译】。
- 模型推理在手机 CPU 上跑，首次加载需要几秒，单气泡识别数秒；模型文件 141MB 不打进 APK，按需下载。
- 模拟器实测应用内下载：删除 `files/manga_ocr/` 后，通过设置页按钮下载，约几十秒内 `vocab.txt`、`encoder_model.onnx`（22MB）、`decoder_model.onnx`（118MB）全部落盘，状态变为“日漫 OCR 模型已就绪”；随后重开竖排测试页，mock API 每页只收到 2 个气泡文本（`おはようございます` / `きょうはいいてんきですね` 等），页脚噪声不再出现。

## 使用步骤

1. 安装 `EhViewer-CN-Translator-2.0.2.11-debug.apk`（包名 `com.xjs.ehviewer.debug`，可与原版共存）。
2. 打开任意画廊（在线或本地目录/压缩包均可）。
3. 在阅读界面点击屏幕中间呼出菜单 → **漫画翻译设置…**
   - API 地址：例如 `https://api.deepseek.com/v1`（也接受直接到 `/v1/chat/completions` 的完整地址）
   - API Key、模型名（如 `deepseek-chat` 或你的网关模型名）
   - OCR 源语言：日漫选 `ja`、中文 `zh`、韩漫 `ko`、英文 `en`
   - 目标语言：默认 `简体中文`
   - 日漫：点「下载日漫 OCR 模型（约 141MB）」，下载完成后状态显示“已就绪”再保存（竖排日文必需，否则退回 ML Kit 会乱序）。
   - 保存后保持“自动翻译”勾选。
4. 正常翻页看即可：先显示原图，几秒后自动替换成译图；再次访问同一页直接显示译图。
5. 想提前翻完整本：菜单 → **预翻译整本（后台）…** → 确认。等待其后台跑完（消耗 API 额度，已缓存页不重复调用）。

## 实现位置

新增：

- `app/src/main/java/com/hippo/ehviewer/translation/TranslationConfig.java`：SharedPreferences 配置与缓存目录。
- `app/src/main/java/com/hippo/ehviewer/translation/TranslationManager.java`：OCR、API 调用、排版绘制、磁盘缓存、并发去重。
- `app/src/main/java/com/hippo/ehviewer/translation/TranslationSettingsDialog.java`：设置对话框。

修改：

- `app/build.gradle`：加入 ML Kit `text-recognition`、`-japanese`、`-chinese`、`-korean`（16.0.1）。
- `app/src/main/java/com/hippo/ehviewer/gallery/EhGalleryProvider.java`：在线画廊加载完成回调接入翻译管线。
- `app/src/main/java/com/hippo/ehviewer/gallery/DirGalleryProvider.java`：本地目录画廊接入。
- `app/src/main/java/com/hippo/ehviewer/gallery/ArchiveGalleryProvider.java`：压缩包画廊接入。
- `app/src/main/res/layout/dialog_gallery_menu.xml`、`GalleryActivity.java`：菜单入口、预翻译整本。

## 模拟器运行验证（Android 11 x86_64 模拟器）

- APK 安装、启动、进入本地目录画廊（`am start -a dir --es filename /sdcard/Download/testmanga`）正常，无崩溃。
- 3 页自造日文测试页 + 本机 mock OpenAI 兼容 API：OCR 识别出气泡文字；API 收到 2 次请求（当时可见 2 页）；`files/translation_cache` 生成 2 个译图文件。
- 截图为译文嵌入原图后的阅读页：`docs/screenshots/emulator-translated-page.png`
- 强制停止并重开画廊后，mock API 请求数保持 2 次不变（命中磁盘缓存），页面仍显示译图。
- 阅读器上中部点击可呼出菜单，含「漫画翻译设置…」「预翻译整本（后台）…」：`docs/screenshots/emulator-reader-menu.png`
- 设置对话框可打开并正确回显 API 地址/Key（掩码）/模型/语言/自动翻译开关。
- 「预翻译整本」确认对话框显示页数并可在确认后对未缓存页发起后台翻译（测试中内存已缓存的页不会重复调 API）。
- 明文 HTTP API（如局域网/本机 mock 服务）需要 `res/xml/network_security_config.xml` 的 base-config 允许 cleartext，已开启。

## 已知限制 / 未完成

- **尚未在真机上安装验证**（构建环境无连接的安卓设备），以上均为模拟器结果。
- ML Kit 对日漫竖排、手写/艺术字识别有限；译文覆盖原文时是按文字框采样背景色块覆盖，没有做气泡轮廓修复（inpainting），复杂气泡可能出现白块/盖住部分画面。
- 逐块翻译，没有跨页上下文/人称记忆；术语一致性依靠提示词。页脚/页边文字现在也会被检测并翻译（不再跳过页面底部）；纯英文/数字的文字块保留 ML Kit 的识别结果、不交给 manga-ocr，避免日文模型把页脚/页码读乱。旁白和内心独白同理：只按文字区域检测与合并，不要求气泡框，但压在复杂画面上的文字只会用采样背景色块覆盖，效果比气泡内部粗糙。
- 预翻译整本会把整本页图排队载入内存缓存（LRU 128MB），页数很多时会反复淘汰/重载，建议分卷或先翻一部分。
- 只支持 OpenAI 兼容的 `/chat/completions` 文本接口，不支持直接图生文的多模态图片翻译接口。
- 译图缓存 key = 页面标识 + 宽高 + OCR 源语言 + 目标语言 + 模型名 + 提示词哈希；改提示词会自动换 key（旧缓存可在设置里清空）。
- 模拟器实测「预翻译整本」：3 页测试画廊确认后，未缓存的 3 页全部后台发起翻译并生成 3 个缓存文件，mock 日志能看到三页的气泡文本，无崩溃。
- 中文渲染实测：mock 换成内置演示词典返回中文后，页面气泡里正确渲染出“早上好！”“今天天气真好啊。”“一起去学校吧。”以及竖排页的“早上好 / 今天天气真好啊 / 这是我重要的书 / 等一下”，见 `docs/screenshots/emulator-chinese-rendering.png`、`docs/screenshots/emulator-manga-ocr-vertical.png`。注意这是演示词典（非真实大模型 API）返回的中文，用于验证中文字形、换行、覆盖与排版；接真实 API 后内容以模型输出为准。

## 重建

环境：JDK 21（`D:\AI\Tools\jdk21`）、Android SDK 35（`D:\AI\Tools\android-sdk`，NDK 28.2.13676358）。

```powershell
$env:JAVA_HOME='D:\AI\Tools\jdk21'
$env:ANDROID_HOME='D:\AI\Tools\android-sdk'
cd D:\AI\projects\Ehviewer_CN_SXJ
.\gradlew.bat --no-daemon app:assembleDebug
```

产物：`app\build\outputs\apk\appRelease\debug\app-appRelease-debug.apk`
