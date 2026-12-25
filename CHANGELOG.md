# Changelog

本项目遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/) 风格，版本号使用 `主版本.次版本.修订号`。

## 0.1.0 - 2026-12-25

基于 [xiaojieonly/Ehviewer_CN_SXJ](https://github.com/xiaojieonly/Ehviewer_CN_SXJ) 分支 `BiLi_PC_Gamer`（commit `d8240f9`，v2.0.2.11）的首个内置翻译版本。

### Added（新增）

- 阅读器内置漫画翻译管线：页面显示后自动 OCR → 调用 OpenAI 兼容 API → 擦除原文笔画 → 把译文画回页面位图，翻页/滚动/缩放随页面移动。
- 翻译设置对话框：API 地址（自动补全 `https://`、纠正 `域名.v1` 写法）、API Key、模型名、OCR 源语言（`ja` / `zh` / `ko` / `en`）、目标语言、自定义提示词、自动翻译开关、清空全部译图缓存。
- 可选 manga-ocr ONNX 本地日文 OCR（ViT encoder + BERT decoder，ONNX Runtime Android）：设置页内下载约 141MB 模型（优先 hf-mirror.com，回退 huggingface.co），支持竖排日文气泡识别。
- 阅读器菜单新增：
  - 翻译本页（强制重翻），自动翻译关闭时也可手动触发；
  - 显示原文（勾选=原文，不勾=译文），当前页与后续页即时切换，来回切换不重新 OCR / 不调用 API；
  - 自动翻译页面开关；
  - 翻译进度窗口：显示已缓存 X / N 页、最近一次翻译错误、预翻译未缓存页；
  - 译图缓存管理：按画廊列出页数与占用空间，可单删画廊缓存或清空全部，旧缓存归入“未归类缓存（旧版本）”；
  - 预翻译整本（后台），整本排队翻译并弹出进度窗口。
- 竖向译文排版：按行框方向、合并块宽高比与日文方形多列提示判断竖排，译文按列从右向左排列。
- 原文擦除改为按局部背景平均色逐像素覆盖笔画（外扩 1px 抗锯齿），译文绘制在透明背景上，不再垫整块矩形色块。
- 整页统一基准字号（约页面宽度 × 0.033，1080 宽约 36px），放不下时才逐块缩小。
- 目标语言为中文且 OCR 识别出汉字、无假名时自动判定为已是中文页面，保留原图、不调用 API，并写入 `.skip` 标记。
- 翻页/切换原文或译文时改为重新解码已获取页面（`refreshPage`），避免在线画廊强制重新下载导致无限转圈。
- 翻译失败原因在进度窗口可见，并继续写入 `MangaTranslator` / `MangaOcrEngine` 日志。
- 中英双语 README（`README.md` / `README.zh-CN.md`）、本更新日志、`CONTRIBUTING.md`、`THIRD_PARTY_NOTICES.md` 与截图资源。
- API 填写规则说明与示例图：`docs/screenshots/api-settings-example.png`；项目标题改为中英文双标题「EhViewer 实时嵌字漫画翻译 / Real-time In-Page Manga Translation」；应用内设置对话框补充 URL/Key 填写提示。
- `.gitignore` 增加构建日志忽略规则。

### Changed（调整）

- `EhGalleryProvider` / `DirGalleryProvider` / `ArchiveGalleryProvider` 解码回调接入翻译管线，并提供页面 key 与画廊标识（用于缓存管理分组）。
- `GalleryProvider` 增加 `translateAgain`、`refreshPage`、强制重翻标记和画廊元数据接口。
- `network_security_config.xml` 允许 cleartext HTTP，方便 `http://127.0.0.1` 或局域网 API 调试。
- API 地址与模型名/提示词一起参与缓存 key；缓存附加版本号，渲染逻辑升级后旧译图自动失效。
- 缓存目录为每个译图写入 `.meta`（画廊 key/名称/页 key），用于按画廊管理和统计空间。

### Fixed（修复）

- 修复切换原文/译文或强制重翻时在线画廊一直转圈、不显示页面的问题。
- 修复英文字体行高导致中文字号过小且不同文本框字号不一致的问题。
- 修复竖排日文译文被横排压成短线、以及方形多列日文气泡被误判为横排的问题。
- 修复页尾文字被统一过滤、以及非中日文字块误送 manga-ocr 导致页脚乱码的问题。
- 修复此前翻译失败仅在日志记录、界面无反馈的问题。

### Known issues（已知问题）

- ML Kit 对小字、旋转文字、低对比或艺术字仍可能漏检；manga-ocr 仅支持日文漫画文字。
- 像素擦字是启发式近似，在复杂背景或低对比文字上可能有残留或轻微误擦。
- 逐块翻译，无跨页上下文与术语表；仅实现“目标为中文时跳过已中文页”的自动语种判断。
- 仅提供 debug 签名 APK；正式发布需自行配置签名。
