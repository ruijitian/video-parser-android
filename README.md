# 视频解析 · Video Parser

使用 **Rust 解析核心 + Kotlin / Miuix Compose 界面** 的轻量 Android 应用，支持抖音、哔哩哔哩和 X（Twitter）单条公开视频，以及抖音、X、Pixiv 图文和 Pixiv 小说的解析与本地保存。

[编译指南](docs/BUILDING.md) · [使用说明](docs/USAGE.md) · [架构说明](docs/ARCHITECTURE.md) · [隐私说明](docs/PRIVACY.md) · [更新记录](CHANGELOG.md) · [下载页面](https://github.com/ruijitian/video-parser-android/releases)

<p align="center"><img src="design/icon-preview.png" width="112" alt="视频解析应用图标"></p>

## 功能

- 从分享文案提取抖音、B 站、X / Twitter 帖子链接，支持 Android 分享入口；抖音、B 站支持平台短链接。
- 预览标题、作者和封面，选择平台实际返回的清晰度。
- 抖音优先选择公开的无水印视频地址、图文原图地址；支持逐张或整组保存。实况图片保存为内嵌动态视频的 JPG，封面可单独保存；批量保存每张实况为单个 JPG。相册的实况识别能力因设备而异。
- B 站支持官方网页账号密码登录，按账号权限获取 DASH 音视频并合并为 MP4。
- X 支持公开视频的实际 MP4 清晰度选择、封面及公开图文原图保存；混合帖子可分别保存图片和视频。官方公开嵌入接口优先，必要时使用 FxTwitter 公开元数据接口回退（只发送帖子编号，不发送登录 Cookie）。
- Pixiv 支持单篇插画原图和多页图片、小说部分正文预览与 UTF-8 TXT 保存。登录会话在用户确认后使用 Android Keystore 加密保存；点击“我已登录，继续”并成功保存会话后关闭登录页，顶部账号卡片统一显示状态并可在哔哩哔哩 / Pixiv 间滑块切换。受登录、年龄或作品权限限制的内容需在 Pixiv 官方页面完成相应验证；不绕过付费或访问限制。
- 保存进度和本机保存记录；视频保存至系统媒体库，图片保存至 `Pictures/VideoParser`。
- Miuix 扁平界面、圆形应用内图标，自动跟随系统深色模式。
- Release 默认只打包 ARM64，启用 R8、资源裁剪和原生库压缩。

## 安装与使用

系统要求：**Android 8.0 / API 26 及以上**。默认 APK 适用于 ARM64 手机；其他架构需要单独编译。

1. 在 [Releases](https://github.com/ruijitian/video-parser-android/releases) 下载 APK，并核对该版本附件中的 SHA-256。
2. 粘贴分享文案或链接，点击解析；也可以从平台应用分享文本到本应用。
3. 查看封面和实际清晰度，选择需要的档位后保存；图文可逐张或整组保存。
4. B 站需要更高清晰度时，或 Pixiv 作品要求登录 / 年龄确认时，在应用中打开对应平台的官方登录页面，完成后重新解析。

**不会为每条作品固定生成 720P / 1080P / 2K / 4K 选项。** 显示哪些档位取决于平台响应、实际视频宽高和账号权限；相同分辨率的不同码率会合并展示。详见 [使用说明与常见问题](docs/USAGE.md)。

## 快速编译

当前自动构建链支持 **Windows x64 + PowerShell 7**。需要 JDK 21、Android SDK 35、NDK r30、Rust 1.100.1；Gradle Wrapper 固定为 9.5.1。Linux / macOS 构建脚本尚未适配。

```powershell
git clone https://github.com/ruijitian/video-parser-android.git
Set-Location video-parser-android
# 先按 docs/BUILDING.md 安装工具并设置 JAVA_HOME / ANDROID_HOME / ANDROID_NDK_HOME
rustup toolchain install 1.100.1 --profile minimal
rustup target add --toolchain 1.100.1 aarch64-linux-android
.\gradlew.bat :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease --console=plain
```

产物：`app/build/outputs/apk/release/app-release.apk`。首次构建需要联网下载 Gradle、Maven 和 Cargo 依赖。完整环境安装、ABI 选择、签名、测试及常见报错见 [编译指南](docs/BUILDING.md)。

未配置发布签名时，Release 使用本机自动生成的 Android 调试签名，便于本地测试；不同电脑生成的签名通常不同。公开长期发行应配置自己的签名，私钥不提交仓库。

## 实现与体积

| 部分 | 实现 |
| --- | --- |
| 链接与媒体 URL 校验、平台 JSON / H5 解析 | Rust |
| 原图选择、清晰度合并、MP4 元数据扫描 | Rust |
| Miuix 界面、官方 WebView 登录 | Kotlin / Compose |
| HTTP、下载、媒体库、DASH 合成 | Kotlin / Android / OkHttp |

本项目并非全部使用 Rust。当前应用版本为 **0.13.13 / versionCode 42**，Rust 桥接协议版本为 **0.13.13**。当前版本已完成测试；Release 页面提供 ARM64 APK、SHA-256 和版本测试摘要。默认构建体积会受 ABI、签名和工具环境影响。Pixiv 适配没有新增依赖库。性能优化主要来自减少重复请求、限制扫描、复用缓冲及进度节流，未承诺网络速度倍数。

## 使用范围与限制

仅支持用户有权保存的单条公开视频和公开图文，不支持付费解锁、DRM、直播、合集批量或访问控制绕过。平台可随时调整接口、页面和限流策略，解析不保证永久有效。无水印指选择平台公开提供的无水印流或原图，不会清除创作者已嵌入画面中的标识。

下载在应用进程内运行；系统结束应用后可能中断。登录密码只在相应平台官方页面输入；B 站和 Pixiv 会话均使用 Android Keystore 保护，不设自建解析后端。详见 [隐私与数据说明](docs/PRIVACY.md)。

## 参与开发

提交问题请先阅读 [贡献说明](CONTRIBUTING.md)，附版本、系统、复现步骤和脱敏日志。不要提交密码、Cookie、令牌或私钥。安全问题请参阅 [安全说明](SECURITY.md)。

## 许可与致谢

本项目原创代码和文档采用 [MIT License](LICENSE)。依赖、Gradle Wrapper 及图标素材各自保留原有许可；**根 MIT 许可不授予图标原画或影视角色的再许可权**，公开再发行建议替换为自有授权图标。详见 [许可与来源说明](LICENSES/NOTICE.md) 及 [图标说明](design/README.md)。

感谢以下项目提供的界面组件或公开实现思路：

- [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix)：Miuix Compose UI。
- [DLWangSan/douyin_parse](https://github.com/DLWangSan/douyin_parse)：抖音公开分享解析流程参考。
- [NANblogink/bilibilidownloadtool](https://github.com/NANblogink/bilibilidownloadtool)：B 站视频下载流程参考。
- [FxEmbed / FxTwitter](https://github.com/FxEmbed/FxEmbed)：X 公开帖子元数据回退服务；接口说明见 [FxEmbed API](https://docs.fxembed.com/api/introduction)。

本应用的平台解析逻辑独立实现，没有把以上两个解析项目作为运行时服务，也未复制其解析或签名源码。上游声明与依赖许可列于 NOTICE；媒体内容的权利归原权利人。
