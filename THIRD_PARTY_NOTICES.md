# 第三方组件与许可说明

本项目（EhViewer 内置漫画翻译版）是基于 [xiaojieonly/Ehviewer_CN_SXJ](https://github.com/xiaojieonly/Ehviewer_CN_SXJ) 修改的衍生作品，整体以 **GNU GPL v3** 发布，见 [LICENSE](LICENSE)。以下列出运行时依赖、模型与参考项目及其许可信息。

> 说明：各组件/模型的许可以其官方发布页为准；如发现标注有误，请提 Issue 或 PR 更正。

## 上游与基础项目

### Ehviewer_CN_SXJ / EhViewer

- 用途：本项目的基础源码，提供 E-Hentai 安卓阅读器、画廊 Provider、阅读器与图片缓存等。
- 来源：https://github.com/xiaojieonly/Ehviewer_CN_SXJ
- 上游 EhViewer 原作者：Hippo Seven
- 许可：GNU General Public License v3（见本仓库 `LICENSE`）

### StarFlow（星译）

- 用途：manga-ocr ONNX 推理流程（模型输入/输出形式、编解码循环、模型文件布局）参考项目；本项目以 Java 重新实现，未直接复制其应用界面。
- 来源：https://github.com/xujunjiex/StarFlow
- 许可：LGPL-3.0（按该项目仓库声明）

## 机器学习模型与 SDK

### manga-ocr（manga-ocr-2025-onnx 模型）

- 用途：日文漫画文字（含竖排）本地 OCR；模型文件由应用在运行时按需下载，不随源码仓库打包。
- 模型来源：https://huggingface.co/l0wgear/manga-ocr-2025-onnx
- 原项目：https://github.com/kha-white/manga-ocr
- 下载地址（运行时）：`https://hf-mirror.com/l0wgear/manga-ocr-2025-onnx/resolve/main/`，失败回退 `https://huggingface.co/l0wgear/manga-ocr-2025-onnx/resolve/main/`
- 文件：`vocab.txt`、`encoder_model.onnx`（约 22MB）、`decoder_model.onnx`（约 118MB），合计约 141MB
- 许可：以模型发布页标注为准（模型文件不随 APK 内置，仅在用户主动下载时保存到应用私有目录）

### Google ML Kit Text Recognition v2

- 用途：本机文字识别，内置日文/中文/韩文/拉丁模型。
- 依赖：`com.google.mlkit:text-recognition:16.0.1`、`text-recognition-japanese:16.0.1`、`text-recognition-chinese:16.0.1`、`text-recognition-korean:16.0.1`
- 来源/条款：https://developers.google.com/ml-kit/terms

### ONNX Runtime Android

- 用途：在手机本地运行 manga-ocr ONNX 模型。
- 依赖：`com.microsoft.onnxruntime:onnxruntime-android:1.19.0`
- 来源：https://onnxruntime.ai/
- 许可：MIT

### 其它构建依赖

- AndroidX、Material Components、OkHttp、GreenDAO、Firebase Crashlytics/Analytics（见 `app/build.gradle`）等，许可分别为 Apache-2.0 / BSD / MIT 等，以各项目发布页为准。
- Firebase 相关组件来自上游 Ehviewer_CN_SXJ 原有依赖；本项目翻译功能不依赖 Firebase。

## 外部服务

- 翻译：由使用者自行配置的 OpenAI 兼容 API（如 DeepSeek、OpenAI、智谱、SiliconFlow、Ollama 等）。本项目不内置 API Key，也不代管任何第三方账号；请求产生的费用与合规由使用者所在服务商条款决定。
- 图片/漫画来源：由 EhViewer 原有功能访问，本项目不新增远程内容服务。

## 本项目自身代码

- 新增的翻译相关代码（`app/src/main/java/com/hippo/ehviewer/translation/`）及对现有代码的修改，同样按 GNU GPL v3 发布。
- 不包含任何 API Key、cookie 或用户私有数据。
