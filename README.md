# 视频解析 · Video Parser

0.14.66 修复部分 X 动图保存时无法读取尺寸或时长的问题。解析后点击“保存 GIF”，可在 `Pictures/VideoParser` 找到循环动图。

使用 **Rust 解析核心 + Kotlin / NexioUI / SoftGlass 界面**，支持抖音、哔哩哔哩、X 视频，抖音 / X / Pixiv 图片与实况、Pixiv 小说及抖音 / 哔哩哔哩作者主页的公开作品解析与保存。

[编译指南](docs/BUILDING.md) · [使用说明](docs/USAGE.md) · [架构说明](docs/ARCHITECTURE.md) · [隐私说明](docs/PRIVACY.md) · [更新记录](CHANGELOG.md) · [下载页面](https://github.com/ruijitian/video-parser-android/releases)

<p align="center"><img src="design/icon-preview.png" width="112" alt="用户提供的应用图标"></p>

## 功能与界面

- **解析**：粘贴分享链接或通过系统分享入口导入；查看封面、标题及实际可用清晰度，视频保存到媒体库，图文可逐张或整组保存。
- **作者主页**：抖音和哔哩哔哩后台自动读取公开作品，双列封面在图片底部渐变显示标题与类型，左侧显示主页信息，勾选后通过顶部按钮批量保存。仅网格滚动；点击封面在主页查看详情并选择清晰度。
- **已保存**：查看本机保存记录，可单条移除或一键全部删除记录；已下载文件保留。
- **账号**：抖音、Pixiv、哔哩哔哩共用平台选择及登录/退出操作；密码在官方 WebView 输入，应用不读取密码。哔哩哔哩和 Pixiv 会话由 Android Keystore 加密保存。
- **实况与图文**：优先选择公开无水印地址和图文原图。实况保存为内嵌视频的 JPG；相册是否识别实况取决于设备。Pixiv 小说只预览部分正文，可保存完整 UTF-8 TXT。
- **实际组件**：NexioUI 的 CollapsibleTopAppBar、ProgressiveBlurTopBar、BottomBar、Card、Button、TextField、Checkbox、OptionDropdownMenu、OverlayDialog 与玻璃 IconButton；材质由 SoftGlass 提供。Foundation 负责布局、滚动和图片承载。深浅主题自动跟随系统，图片图标保留。

## 安装与使用

Android **8.0 / API 26+**；默认发行包仅含 ARM64。Android 26–32 使用组件库自身的材质降级路径，玻璃效果随系统能力不同。

1. 从 Releases 下载 APK 并核对附件 SHA-256。
2. 在“解析”页输入分享文案，点击“解析”。
3. 单条作品选择实际清晰度后保存；作者主页进入双列列表，选中作品后保存。
4. 需要账号权限时切到“账号”，选择对应平台并在官方页面完成登录/验证。

不会固定生成 720P / 1080P / 2K / 4K 档位；选项取决于平台实际返回的视频宽高和账号权限。相同分辨率的码率合并展示，不以虚构档位放大视频。

## 快速编译

当前构建链支持 **Windows x64 + PowerShell 7**。需要 JDK 21、Android Platform 37.2 / Build Tools 37.0.0、NDK r30、Rust 1.100.1；Wrapper 9.9.3、AGP 9.5.3、Compose 插件 2.5.0。AGP 使用内置 Kotlin，不重复应用 kotlin.android 插件。UI 依赖通过限定组名的 JitPack 仓库获取。

```powershell
git clone https://github.com/ruijitian/video-parser-android.git
Set-Location video-parser-android
# 先按 docs/BUILDING.md 安装工具、配置环境
rustup toolchain install 1.100.1 --profile minimal
rustup target add --toolchain 1.100.1 aarch64-linux-android
.\gradlew.bat :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease --console=plain
```

产物：`app/build/outputs/apk/release/app-release.apk`。Release 启用 R8、资源裁剪及原生库压缩。正式交付另存到独立日期目录；不把缓存或构建目录当正式源码。首次编译需要联网下载 Gradle、Maven/JitPack 与 Cargo 依赖。

未配置签名环境变量时 Release 使用本机 Android 调试证书；不同电脑证书通常不同。长期发行应配置自己的签名，不提交私钥。

## 实现与限制

版本 **0.14.66 / versionCode 109**；Rust 桥接协议 **0.14.3**。Rust 负责链接、平台 JSON/H5 解析、原图与画质归并、GIF 编码、MP4 元数据及实况文件构造；Kotlin 负责界面、HTTP、WebView、下载、系统视频解码、DASH 合成、分段 MP4 合并、媒体库和历史。不是全 Rust APK。

主页与作者详情共用解析逻辑。抖音在内存中按作品编号和类型复用成功结果；结果与短链映射各最多 32 项、有效期 60 秒，失败不会作为解析结果缓存。哔哩哔哩按接口实际返回的档位展示，服务端降档不会触发对同一档位的重复补查。作者列表切换标签或打开详情后保留勾选，进程被结束后不恢复下载。X 优先使用官方嵌入接口；必要时向 FxTwitter 请求公开帖子元数据，不发送账号 Cookie，见隐私说明。

仅保存用户有权保存的公开内容；私密、付费解锁、DRM、直播和访问控制绕过不支持。无水印表示选择公开的无水印流或原图，不清除创作者已嵌入画面的标识。

## 许可与参考

原创代码和文档采用 [MIT](LICENSE)；依赖和用户图标素材保留各自权利，根 MIT 不重新许可第三方插画。见 [NOTICE](LICENSES/NOTICE.md) 和 [图标说明](design/README.md)。

- [Pexiov](https://github.com/Rinrroy/Pexiov)：页面组织与视觉参考，采用相同 NexioUI / SoftGlass 组件，按本应用解析下载功能独立组合；不复制 Pexiov 应用源码，不将其 AGPL 源码重新标为 MIT。
- [NexioUI](https://github.com/HaoZai000/NexioUI) / [SoftGlass](https://github.com/HaoZai000/SoftGlass)：实际 UI 和材质依赖，Apache-2.0；上游声明随仓库和 APK 保留。
- [douyin_parse](https://github.com/DLWangSan/douyin_parse)、[bilibilidownloadtool](https://github.com/NANblogink/bilibilidownloadtool)：公开解析流程参考，没有把它们作为运行时服务。
- [FxEmbed / FxTwitter](https://github.com/FxEmbed/FxEmbed)：X 公开元数据回退服务。

贡献及问题反馈见 [CONTRIBUTING](CONTRIBUTING.md) 与 [SECURITY](SECURITY.md)。本轮构建验证记录位于交付目录；未进行真机视觉及交互验收，不能把编译通过等同于逐像素复刻 Pexiov。
