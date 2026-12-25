# 贡献指南

感谢你愿意改进 EhViewer 内置漫画翻译版。

## 提交之前

1. 确保能构建：

   ```powershell
   .\gradlew.bat --no-daemon app:assembleDebug
   ```

2. 如果改了翻译渲染（擦字、字号、横竖排、缓存），至少在一张合成测试页或真实漫画页上验证，并说明设备/系统版本。
3. 如果改了 API 调用或配置，不要提交真实的 API Key、cookie、手机日志或带隐私的截图。
4. 一次提交只做一件事，写清楚「改了什么、为什么改、怎么验证的」。

## 代码约定

- 项目整体为修改版 EhViewer，沿用上游的 Java/Kotlin 风格与现有包结构；新增翻译相关代码放在 `com.hippo.ehviewer.translation` 包。
- 翻译接口只使用用户自行配置的 OpenAI 兼容 API；不要在源码、资源、示例或文档里内置任何真实 Key、Token、cookie。
- 页面 key / 缓存 key 变更时需要同步修改缓存版本号或缓存清理逻辑，避免旧译图与新渲染错配。
- 资源文本使用简体中文；代码、命令、日志保留原文。
- `local.properties`、`build/`、构建日志、真实账号数据不要提交。
- 新增第三方依赖或模型时，在 `THIRD_PARTY_NOTICES.md` 中补充来源和许可说明。

## 提交内容许可

提交 Pull Request 或补丁即表示你同意贡献内容以本项目的 GNU GPL v3 许可证（见 `LICENSE`）发布，并确认你有权提交这些内容。若引用他人的代码、模型或资源，请在 PR 中注明来源与许可证，并同步更新 `THIRD_PARTY_NOTICES.md`。

## 不欢迎的内容

- 内置真实 API Key、凭据、cookie 或绕过用户配置的隐藏上传逻辑；
- 删除或弱化 GPL 许可证、上游署名和第三方声明的改动；
- 与漫画阅读/翻译无关的广告、遥测或数据收集。
