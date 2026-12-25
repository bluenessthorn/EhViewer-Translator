# EhViewer 实时嵌字漫画翻译（Real-time In-Page Manga Translation）

[English](README.md) | **简体中文**

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

> **想让正在看的漫画直接在页面里自己变成中文吗？**

这是一个基于 [Ehviewer_CN_SXJ](https://github.com/xiaojieonly/Ehviewer_CN_SXJ) 改造的安卓漫画阅读器，把一整套漫画翻译管线直接做进了阅读器：页面加载后先在手机本地做 OCR，再把识别出的文字交给**你自己的 OpenAI 兼容 API** 翻译，只擦掉原文字笔画，然后把译文画回页面。译图会缓存下来，再次翻到同一页时直接显示，不重复消耗 API 额度。

因为译文写在页面图片本身里，所以翻页、切换排版、滚动、缩放时都会跟着漫画一起动，而不是浮在屏幕上的坐标悬浮层。

![在渐变气泡上透明叠字的译文效果](docs/screenshots/transparent-erase.png)

## 为什么会有这个改版

- 看英文、日文等原版漫画时，想直接得到中文译文，又不想离开页面；
- 手里已经有 OpenAI 兼容 API（DeepSeek、OpenAI、智谱、SiliconFlow、Ollama 等），想接进阅读器；
- 在意排版：竖排日文译文也要竖排、原文译文随时切换、擦字不要留下大白框；
- 希望竖排日文的 OCR 在本机离线完成，不上传到云 OCR。

## 功能

- **页面自动翻译**：页面解码后，自动识别气泡、旁白、内心独白、页脚等文字块，后台调用 API 翻译并替换回页面；每页结果独立缓存。
- **自带接口配置**：支持任意 OpenAI 兼容 `/chat/completions` 接口。API 地址、Key、模型名、目标语言、提示词都可以在应用里设置；地址漏写 `https://` 或误写成 `域名.v1` 会自动修正。
- **多 OCR 引擎**：内置 ML Kit 日文、中文、韩文、拉丁模型（源语言可选 `ja` / `zh` / `ko` / `en`）；另外可下载约 141MB 的 [manga-ocr](https://huggingface.co/l0wgear/manga-ocr-2025-onnx) ONNX 模型，在手机本地专门识别竖排日文。模型在应用内下载（优先 `hf-mirror.com`，失败回退 `huggingface.co`），用 ONNX Runtime 本地推理。
- **竖排原文 → 竖排译文**：通过文字行框方向、合并块宽高比，以及日文方形多列气泡的额外提示判断是否竖排；竖排译文按列从右往左排版，不再压成一条很短的横排。
- **按局部背景色逐像素擦字**：先找出与背景差异明显的原文字笔画像素（并外扩 1 像素处理抗锯齿），每个像素用周围一圈非文字背景像素的平均色覆盖；每个字所在区域颜色可以不同，渐变、彩色气泡、网点都能较好保留；译文直接画在透明背景上，不垫整块矩形色块。
- **整页统一基准字号**：译文默认按页面宽度使用统一字号（1080 宽约 36px），放不下时才逐块缩小，避免中文字号跟着英文行高忽大忽小。
- **原文 / 译文一键切换**：阅读器菜单勾选「显示原文」立即显示原图，取消勾选立即切回缓存译图；来回切换不重新 OCR、不重新调用 API。
- **已是中文自动跳过**：目标语言为中文时，OCR 结果若全是汉字且没有日文假名，判定本页已经是中文，保持原图、不调用 API，并写 `.skip` 标记。
- **手动控制**：「翻译本页（强制重翻）」「自动翻译页面」开关；「翻译进度…」显示已缓存 X / N 页和最近一次错误，可一键预翻译未缓存页。
- **整本预翻译**：「预翻译整本（后台）」确认后整本排队翻译（已缓存页跳过），进度窗口可关闭，后台继续。
- **缓存管理**：「译图缓存管理…」按画廊列出已缓存页数和占用空间，可单删某个画廊的缓存或清空全部；没有元数据的旧缓存归入“未归类缓存（旧版本）”。
- **失败可见**：API 地址错误、Key 无效等失败原因会显示在「翻译进度…」窗口里，同时写入 Android 日志 `MangaTranslator` / `MangaOcrEngine`。
- **切换页面不再强制联网重下**：显示原文/译文或重翻时只重新解码已获取的页面，避免在线画廊卡在加载转圈。
- **允许 HTTP 本地接口**：可连接 `http://127.0.0.1` 或局域网自建服务（正式使用建议 HTTPS）。

## 截图

| 原文模式（可切回译文） | 译文嵌入页面 |
| --- | --- |
| <img src="docs/screenshots/original-mode.png" width="270" /> | <img src="docs/screenshots/translated-mode.png" width="270" /> |

| 竖排日文 → 竖排中文 | 阅读器菜单 |
| --- | --- |
| <img src="docs/screenshots/vertical-translation.png" width="270" /> | <img src="docs/screenshots/emulator-reader-menu.png" width="270" /> |

> 截图使用合成测试页；部分截图里的译文由本地演示 mock 返回，只用于展示排版效果；接入真实 API 后以模型输出为准。

## 环境要求

- Android 6.0+（minSdk 23；compileSdk 35，targetSdk 30），推荐 arm64 设备
- 从源码构建需要 JDK 21、Android SDK platform 35、build-tools 35.0.0、CMake 3.22.1、NDK 28.2.13676358
- 可选的日漫 OCR 模型约 141MB，需要相应存储空间，首次下载约 141MB 流量
- 一个 OpenAI 兼容 API 的地址、Key 和模型名

## 安装与首次配置

1. 按下方「从源码构建」编译并安装 APK（如果 GitHub Releases 里有发布包，也可以直接下载）。调试版包名为 `com.xjs.ehviewer.debug`，可与原版共存。
2. 打开任意画廊（在线、本地目录或压缩包均可）。
3. 点击阅读界面**上方中间三分之一区域**呼出菜单，选择「**漫画翻译设置…**」：
   - API 地址：填服务商的 **Base URL**（通常以 `/v1` 结尾），例如 `https://api.deepseek.com/v1`；程序会自动在末尾拼 `/chat/completions`。详细规则见下一节。
   - API Key：一行完整密钥（如 `sk-...`），不要粘贴 cookie 或带换行
   - 模型名：与服务商控制台完全一致，如 `deepseek-chat`
   - OCR 源语言：日漫 `ja`、英文 `en`、中文 `zh`、韩文 `ko`
   - 目标语言：默认 `简体中文`，可自行修改
   - 日漫建议点「下载日漫 OCR 模型（约 141MB）」，等状态变为已就绪后保存
4. 正常翻页即可自动翻译；点「翻译本页」可强制重翻当前页。
5. 想提前翻完整本：菜单 →「预翻译整本（后台）…」。
6. 想对照原文：菜单勾选「显示原文」，取消勾选切回译文。

## API 地址填写规则（OpenAI 兼容格式）

### 一句话规则

**API 地址** 填服务商的 **Base URL（通常以 `/v1` 结尾）**，程序会自动在 URL 后面补上 `/chat/completions`。

![OpenAI 兼容 API 填写示例](docs/screenshots/api-settings-example.png)

| 你在 API 地址里填的内容 | 程序最终请求的地址 | 结果 |
| --- | --- | --- |
| `https://api.deepseek.com/v1` ✅ **推荐** | `https://api.deepseek.com/v1/chat/completions` | 正确 |
| `https://api.deepseek.com/v1/chat/completions` ✅ | `https://api.deepseek.com/v1/chat/completions` | 正确（完整接口地址也可以） |
| `https://api.deepseek.com` ✅ | `https://api.deepseek.com/v1/chat/completions` | 正确（程序自动补 `/v1`） |
| `https://example.com/api/paas/v4/chat/completions` ✅ | 原样使用 | 适用于路径不是 `/v1` 的服务商 |
| `api.deepseek.com.v1` ❌ | 新版会尝试自动纠正成 `https://api.deepseek.com/v1` | 填错了：把斜杠 `/` 写成了点 `.`，不要依赖自动纠正 |
| `https://api.deepseek.com/v1/chat/completions?x=1` ❌ | 不支持 | 不要带查询参数或多余空格 |
| 把 `sk-...` 填进 **API 地址** ❌ | — | Key 应填在「API Key」栏，不是地址栏 |

补充规则：

- 必须带协议头 `https://`（只有本机/局域网服务如 Ollama 可以用 `http://127.0.0.1:11434/v1`）。
- `https://api.deepseek.com.v1` 是**错误写法**：`/v1` 前要用斜杠 `/`，正确是 `https://api.deepseek.com/v1`。
- **API Key** 必须只有一行，通常以 `sk-` 开头。不要粘贴 cookie、网页内容或带换行的文本；请求头里出现换行会直接失败。
- **模型名** 要填服务商接口真正接受的模型 ID（如 `deepseek-chat`），不是官网宣传名称。
- 协议要求：标准 OpenAI Chat Completions（`POST .../chat/completions`，请求头 `Authorization: Bearer <API Key>`，请求体 `{"model":"...","messages":[...],"stream":false}`）。程序会把整页的文字块打包成 JSON 数组发给模型，要求模型按顺序返回等长的 JSON 字符串数组；如果返回内容解析不了，会在「翻译进度…」里显示最近错误，该页保持原图。

### 常见服务商示例

| 服务商 | API 地址（Base URL） | 模型名示例 | 说明 |
| --- | --- | --- | --- |
| DeepSeek（深度求索） | `https://api.deepseek.com/v1` | `deepseek-chat` | 本项目真机实测过 |
| OpenAI | `https://api.openai.com/v1` | `gpt-4o-mini`（或账号可用聊天模型） | 需要自己的 OpenAI Key |
| 硅基流动 SiliconFlow | `https://api.siliconflow.cn/v1` | 控制台显示的模型 ID | |
| Ollama（本机） | `http://127.0.0.1:11434/v1` | 本地模型名，如 `qwen2.5:7b` | 允许 HTTP，但手机要能访问到主机 |
| 智谱 GLM | `https://open.bigmodel.cn/api/paas/v4/chat/completions` | 控制台模型 ID | 路径不是 `/v1`，要填完整接口地址 |

> 如果服务商给出的 Base URL 路径不是 `/v1` 结尾，请直接填以 `/chat/completions` 结尾的完整接口地址。API Key 不会写进本仓库。

## 阅读器菜单

点击阅读界面屏幕上方中间三分之一区域呼出菜单：

1. **漫画翻译设置…**：API 配置、OCR 源语言、目标语言、提示词、自动翻译开关、日漫 OCR 模型下载、清空译图缓存。
2. **翻译本页（强制重翻）**：删除当前页缓存并重新识别、重新调用 API；即使自动翻译关闭也可用。
3. **显示原文（勾选=原文，不勾=译文）**：当前页及之后页面在原文与缓存译文之间切换。
4. **自动翻译页面（翻页后自动识别）**：全局自动翻译开关。
5. **翻译进度…**：显示已缓存 X / N 页、提供「预翻译未缓存页」，并显示最近一次错误。
6. **译图缓存管理…**：按画廊查看页数/大小，可单删画廊缓存或清空全部。
7. **预翻译整本（后台）…**：整本排队翻译并弹出进度窗口。

## 工作原理

1. 画廊 Provider 解码页面图片后交给 `TranslationManager`；
2. ML Kit 检测文字行/列并按邻近关系合并成文本块（气泡、旁白、页脚都能处理）；
3. 日文且已下载 manga-ocr 模型时，按合并后的文字区域裁图交给 manga-ocr（ViT 编码器 + BERT 解码器，ONNX Runtime Android）本地重识别；
4. 目标语言为中文且 OCR 结果为汉字、无假名时，判定本页已是中文，写 `.skip` 并保持原图；
5. 所有文字块原文打包成 JSON 数组，一次请求发给配置的 OpenAI 兼容 API，要求返回等长 JSON 字符串数组；
6. 绘制译文：
   - 用局部背景平均色擦除原文字笔画像素；
   - 横排块按宽度自动换行；
   - 竖排块按列从右到左排版；
   - 整页统一基准字号，放不下才缩小；
7. 译图保存为 `files/translation_cache/<hash>.jpg`，并写 `<hash>.meta` 记录画廊标识/名称/页 key；跳过页写 `<hash>.skip`。再次打开时直接命中缓存。

## 从源码构建

```powershell
git clone <本仓库地址> EhViewer-Translator
cd EhViewer-Translator

# 创建 local.properties，sdk.dir 指向本机 Android SDK；
# 该文件已被 .gitignore 忽略，不要提交
$env:JAVA_HOME = 'C:\path\to\jdk-21'
$env:ANDROID_HOME = 'C:\path\to\Android\Sdk'
.\gradlew.bat --no-daemon app:assembleDebug
```

产物：`app\build\outputs\apk\appRelease\debug\app-appRelease-debug.apk`

Linux/macOS 使用 `./gradlew app:assembleDebug`。首次构建需联网下载 Gradle 依赖和 ML Kit / ONNX Runtime 制品。

## 项目结构与本版改动

新增文件：

- `app/src/main/java/com/hippo/ehviewer/translation/TranslationConfig.java`：SharedPreferences 配置、API 地址归一化、缓存目录/清空
- `app/src/main/java/com/hippo/ehviewer/translation/TranslationManager.java`：OCR、文字块合并、中文跳过、API 请求、像素级擦字、横/竖排译文、缓存与错误记录
- `app/src/main/java/com/hippo/ehviewer/translation/MangaOcrEngine.java`：manga-ocr ONNX 本地推理与模型下载
- `app/src/main/java/com/hippo/ehviewer/translation/TranslationSettingsDialog.java`：翻译设置对话框
- `docs/TRANSLATION.md`：开发实现与实测记录
- `docs/screenshots/`：README 使用的截图

修改文件：

- `app/build.gradle`：新增 ML Kit 文本识别（日/中/韩/拉丁 16.0.1）与 `onnxruntime-android:1.19.0`
- `app/src/main/java/com/hippo/ehviewer/gallery/{EhGalleryProvider,DirGalleryProvider,ArchiveGalleryProvider}.java`：页面解码回调接入翻译管线，提供页面 key 与画廊标识
- `app/src/main/java/com/hippo/lib/glgallery/GalleryProvider.java`：`translateAgain` / `refreshPage`、强制重翻标记、画廊元数据接口
- `app/src/main/java/com/hippo/ehviewer/ui/GalleryActivity.java`：阅读器菜单、翻译进度、缓存管理、预翻译整本、原文/译文切换、自动翻译开关
- `app/src/main/res/layout/dialog_gallery_menu.xml`：翻译相关菜单项
- `app/src/main/res/xml/network_security_config.xml`：允许 cleartext HTTP，便于本地/局域网 API

详细说明见 [docs/TRANSLATION.md](docs/TRANSLATION.md)。

## 已验证内容

- 构建：`.\gradlew.bat --no-daemon app:assembleDebug` 成功。
- Android 11 x86_64 模拟器：合成日文横排/竖排测试页经 mock OpenAI 兼容服务完成翻译；缓存命中、原文/译文切换（不增加 API 请求）、翻译进度、缓存管理、manga-ocr 模型下载与识别、中文页面跳过均验证通过。
- 真机（小米 2210132C，Android 16）：安装调试版 APK，使用真实 DeepSeek API（`https://api.deepseek.com/v1`，模型 `deepseek-chat`）翻译两页英文测试页并渲染到页面内，日志无 `MangaTranslator` 报错。

## 已知限制

- OCR：ML Kit 对极小、旋转、低对比或艺术字可能漏检；manga-ocr 只面向日文漫画文字。最小文字框阈值已降到 8px，但仍有漏框可能。
- 擦字是基于像素对比的近似处理：背景非常复杂或原字与背景对比度低时，可能残留笔画痕迹或轻微误擦；没有做深度学习图像修复。
- 竖排判断为启发式规则（行框方向、块宽高比、日文方形多块合并提示），特殊混排版式可能判错。
- 译文逐块翻译，没有跨页上下文/术语表；质量取决于模型与提示词。
- 自动语种判断只实现了“目标为中文时跳过已是中文的页面”，源语言仍需手动选择。
- 缓存 key 包含源/目标语言、模型、提示词和版本；修改这些配置会产生新缓存条目，旧缓存可在缓存管理中清理。
- manga-ocr 模型约 141MB，首次加载与单页多气泡识别在手机 CPU 上需要数秒到数十秒。
- 提供的 APK 使用 debug 签名（包名 `com.xjs.ehviewer.debug`）；正式发布请配置自己的 release 签名。
- 部分在线图源存在防盗链/访问限制时仍可能加载失败，与翻译无关。

## 许可证与第三方声明

- 本项目基于 [xiaojieonly/Ehviewer_CN_SXJ](https://github.com/xiaojieonly/Ehviewer_CN_SXJ)（GPLv3）修改，整体按 **GNU GPL v3** 发布，详见 [LICENSE](LICENSE)。
- 上游 EhViewer 原作者 Hippo Seven 及 Ehviewer_CN_SXJ 维护者。
- 日漫 OCR 模型：[l0wgear/manga-ocr-2025-onnx](https://huggingface.co/l0wgear/manga-ocr-2025-onnx)（来自 [kha-white/manga-ocr](https://github.com/kha-white/manga-ocr)）；ONNX 推理实现参考 [xujunjiex/StarFlow](https://github.com/xujunjiex/StarFlow)（LGPL-3.0）。
- 文本识别：Google ML Kit Text Recognition v2；ONNX 推理：Microsoft ONNX Runtime。
- 项目不内置 API Key，由使用者自行配置 OpenAI 兼容 API。
- 第三方组件与声明：[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)；贡献指南：[CONTRIBUTING.md](CONTRIBUTING.md)；更新日志：[CHANGELOG.md](CHANGELOG.md)。
