# 架构说明

抖音登录主网页及官方子窗口共用 `LoginWebViewport`：WebView 的逻辑尺寸随容器尺寸确定，双指移动不会引起网页重新排版。两指间距决定缩放（50%–200%），中点位移决定平移；第二个触点到来时只取消一次网页触摸，直到所有手指松开。单指手势完整交给网页。仅内部网页旋转 90°，三平台共享登录卡片；子窗口收到自己的关闭回调时才关闭。

主页结果由 `videoResultContent` 挂载；图片通过 `ImageGalleryPanel` 内嵌展示，图文网格按可用宽度限制为最多三行。作者作品通过 `AuthorBatchPanel` 占据屏幕剩余高度，外层页面及顶栏不消费列表滚动，只有作者双列网格滚动。作者 `LazyGridState` 由主页按平台/作者持有，在进入详情后仍保留；列表内部不设置回到顶部按钮，详情/普通主页回到顶部操作页面滚动。作者详情使用同一 `videoResultContent` 直接渲染在主页，返回动作仅清除当前详情状态，不切换到独立 `Scaffold`。主页解析输入区与底部导航不因作者主页状态隐藏；保存记录和账号页可正常切换。`shouldShowStandaloneMediaDetails` 将多图抖音图集按图文模式展示；`MediaCollectionHeader` 在左侧显示作品标题、作者及编号，各项信息均单行省略；右侧保存按钮填满操作列，全选和取消各占一半，按钮最小高度分别为44dp和40dp，垂直及水平间距8dp。单视频和带视频的 X 混合帖仍显示原视频区域。

## 数据流

```text
分享文案 / Android 分享入口
           ↓
Kotlin 调度 → Rust 链接识别与 URL 检查
           ↓
Kotlin OkHttp 请求分享页 / 平台接口 / Pixiv AJAX
           ↓
Rust H5 / JSON 解析 → 结构化视频、图文或小说
           ↓
Kotlin 有限流探测 ↔ Rust MP4 宽高扫描与清晰度合并
           ↓
NexioUI 展示结果和清晰度选项
           ↓ 用户主动保存
Kotlin 下载 / DASH 合成 / Android 媒体库 / 本地历史
```

本应用没有自建后端，不是全 Rust APK。Android 系统和 UI 代码保留 Kotlin，计算与结构解析通过 JNI 调用 Rust。

UI 通过 SoftGlassTheme → NexioTheme → Scaffold 统一注入主题和材质。底栏在解析、已保存、账号三页间切换；作者列表保持固定头部和内部滚动网格，详情在主页结果区展示并通过返回按钮回到列表。账号及清晰度菜单直接调用库的 OptionDropdownMenu；OverlayDialog 和默认 PopupHost 承载弹层，不再实现自定义箭头、坐标定位或备用折叠列表。公共 UI 组合在 NexioControls.kt：AppButton 统一文字样式和尺寸，AppTextButton 统一轻量操作，AppActionRow 使用等权 Row 对齐双按钮操作。连续圆角由 SoftGlass shape 提供。用户图标资源不改动。

应用版本 0.14.50 / 93，Rust 协议 0.14.1。登录弹窗沿用 OverlayDialog；抖音、Pixiv、哔哩哔哩账号动作在共享 RowScope 操作行内等宽排列。进入官方登录页不受解析/下载忙碌状态阻止；登录页面不采样页面玻璃底图，抖音 WebView 继续使用宽视口概览缩放。平台解析和会话逻辑保持不变；保存操作通过 runSaveAction 统一异常转结果、取消传播与 finally 状态复位。下载临时文件在 try 内创建并在 finally 中清理，作者详情直接显示保存状态与进度。NexioUI / SoftGlass 是实际运行时依赖，Pexiov 只作为页面模式参考，没有复制其应用源码。

## 目录

| 目录 | 职责 |
| --- | --- |
| `app/src/main/java/.../NexioControls.kt` | 共用主题入口、底栏、顶栏、下拉选择、弹窗和详情页外壳 |
| `app/src/main/java/.../MainActivity.kt` | NexioUI UI、共用卡片和菜单选项行、系统主题、三平台账号卡片与官方登录 WebView |
| `app/src/main/java/.../parser/` | HTTP、重定向、重试、解析编排与播放流探测 |
| `app/src/main/assets/douyin-author-feed.js` | 抖音官方作者页 Fetch / XHR 观察器，不修改原始请求 |
| `app/src/main/assets/bilibili-author-feed.js` | B 站官方作者页列表响应观察器及自动备用分页 |
| `app/src/main/java/.../AuthorFeedReader.kt` | 不可见抖音官方 WebView、来源受限消息桥接、自动主页滚动和分页接收 |
| `app/src/main/java/.../BilibiliAuthorFeedReader.kt` | 不可见 B 站官方 WebView 和受限官方接口读取；首屏未返回时直连系列/空间列表，关闭重定向并过滤 Cookie，失败时回退 WebView 会话并自动分页 |
| `app/src/main/java/.../AuthorBatchPanel.kt` | 双列封面、自动读取状态、NexioUI 作品勾选框、顶部保存操作和批量队列界面 |
| `app/src/main/java/.../download/AuthorBatchDownload.kt` | 逐作品解析、逐媒体保存、队列进度和错误统计 |
| `app/src/main/java/.../core/RustCore.kt` | JNI 加载、版本检查与 JSON DTO 桥接 |
| `app/src/main/java/.../download/` | 媒体下载、进度、历史、媒体库及合成 |
| `app/src/main/java/.../auth/` | B 站 / Pixiv 会话清洗、验证与 Keystore 加密 |
| `native-core/src/links.rs` | 分享文本识别、平台和媒体 URL 约束 |
| `native-core/src/douyin.rs` | H5 / JSON、原图、候选及清晰度合并 |
| `native-core/src/douyin_profile.rs` | 作者作品摘要、媒体类型和分页字段解析 |
| `native-core/src/bilibili.rs` | B 站 view / play / DASH 数据转换 |
| `native-core/src/pixiv.rs` | Pixiv 插画原图筛选、小说正文格式转换与内容访问状态处理 |
| `native-core/src/mp4.rs` | 有界 MP4 box 扫描与宽高识别 |
| `native-core/src/motion_photo.rs` | JPG 实况 Camera / Container XMP 与旧版兼容字段 |
| `native-core/src/lib.rs` | 操作分发与两个 JNI 入口 |
| `scripts/build-rust.ps1` | Windows 主机与 Android ABI 编译 |
| `app/src/test/`、`native-core/tests/` | JVM/JNI 和 Rust 契约回归 |

## JNI 契约

0.14.65 的桥接协议 0.14.3 为 X 的每个视频档位保留 `animatedGif` 标记。导出时由 Android 解码并提供单帧像素，Rust `gif` 编码器顺序写入临时文件；只有完整编码成功才发布到图片媒体库。此流程不依赖 FFmpeg 或远程转码服务。

Rust 输出 JSON，Kotlin 通过 Gson 转换为 DTO；MP4 检查返回定长整数数组。0.14.63 使用桥接协议 0.14.2：`MediaVariant.segments` 表示按顺序排列的分段，每段各有自己的候选地址，不能与同段镜像混用。图片 DTO 的 motionVariants、motionMediaId 与 motionSourceEdge 对应各自实况视频，普通图片不触发动态探测。清晰度按实际 MP4 尺寸标注。Motion Photo 的两个 Camera 展示时间戳设为 0，与视频首帧对齐。

R8 必须保留 JNI 类与方法名，以及反射序列化需要的 DTO 字段和构造器。相关规则位于 `app/proguard-rules.pro`。只运行 Debug 测试不能覆盖 Release 混淆风险。

## 性能与边界

- 抖音解析结果与短链映射使用独立、有界的内存缓存（各最多 32 条、60 秒）。已知短链直接复用作品结果，新短链完成跳转后也可命中同一作品；失败结果不缓存。
- 当前作者的勾选、失败记录及批量任务由主页持有，子面板离开组合不会取消任务。此状态不跨进程，也不等同于后台下载服务。
- HTTP 正文最大 5 MiB。正文超限和成功响应解码失败属于确定性结果，不会重复下载；传输错误和 408 / 425 / 429 / 5xx 仍按各解析器的有限策略重试。抖音空分享页保留其会话初始化重试。
- 封面位图用 Android `LruCache` 按约 12 MiB 解码内存上限复用，滚动离屏后再次显示时避免重复下载与解码；作者页面和面板使用 Column weight 分配剩余高度，只有双列网格滚动，头部操作和自然换行的底部说明固定；系统安全区域由 Scaffold 统一避让。
- 抖音多张实况图片的补充档位探测保持原图片顺序、最多两张同时运行；每个视频流内部仍使用既有有限请求与字节上限。
- 抖音网页登录保留真实用户点击：只接受来自抖音官方主域/子域且带用户手势的新窗口请求，设置域名提示并限制主框架 HTTPS 导航；WebView 不使用脚本模拟点击。作者详情通过系统返回回到同一主页列表。
- 抖音作者主页通过 AndroidX WebKit document-start script 观察官方页面 Fetch / XHR。B 站主页先观察同一官方页面；首屏无数据时使用独立官方 API 直连，优先系列列表并回退空间列表；之后的翻页也优先直连，失败再使用 WebView 页面会话。直连仅允许 `api.bilibili.com`，关闭 CookieJar 和跨域重定向，只发送设备标识及白名单登录 Cookie；列表响应按作者 UID、页码、BVID 和封面主机验证。验证码或过期会话停止读取并提示，不保存完整网页或响应日志。用户选中作品后按平台复用解析器和下载仓库逐条刷新媒体 URL；批量状态分别统计作品与媒体文件。作者详情复用主页的结果区，清晰度菜单在当前详情中打开。
- 抖音实况图文同时保留图片并解析 `images[].video` 动态流；每张图片的 motionVariants 保留其专属视频档位和备用地址，单个播放地址也可回退提取。实况保存入口和批量保存调用 downloadMotionPhoto，将 JPEG 主图、Rust 生成的 Camera / Container XMP 与动态 MP4 流式组合为实况 JPG，写入 MediaStore.Images；先验证真实 video/ 轨道，封面使用 BitmapFactory 采样并转为 JPEG，失败或取消删除未完成媒体项与临时文件；静态封面使用单独图片入口；存在图片时不把顶层配乐当作画面下载。
- B 站复用 DASH 的实际视频轨道；只补查缺失且尚未请求的档位。对 progressive `durl`，按序将各段下载到同一可复用临时文件；兼容的 MP4 轨道经 MediaExtractor/MediaMuxer 排到同一时间轴，无需重新编码。全部段成功才发布，失败清理临时文件。会话验证区分有效、过期和暂时不可用；只有明确失效或用户退出才清理已存会话。
- X 先访问官方 syndication 接口，公开媒体不可用时回退 FxTwitter；每源最多两次请求、单次 12 秒、禁重定向和 Cookie，使用 no-cache 重新验证缓存；回退源短暂返回 404 / 无媒体时在本次解析内重试一次。Rust 的 `native-core/src/x.rs` 校验返回帖子编号，隔离被引用帖媒体；按每段视频分别合并同尺寸镜像，拒绝把 HLS 清单作为 MP4。图片下载使用原图，界面预览使用 medium 尺寸。
- Pixiv 通过官方 AJAX 元数据与插画页接口读取单个作品；受限小说没有正文时返回登录要求，不访问未授权内容。只将白名单 Pixiv 会话 Cookie 发给官方 API；登录确认时合并官方登录域和作品域 Cookie，并使用 Android Keystore 加密保存，偏好设置不参与云备份或设备迁移。插画图像 URL 必须为 HTTPS `i.pximg.net`。小说格式转换在 Rust 完成，界面只显示有限预览，完整文档由 Android 保存为 UTF-8 TXT。
- 播放流探测限制候选、并发、读取段数与字节数，按 MP4 box 跳过大媒体区块。
- Rust 对文本输入大小、JSON 嵌套和脚本扫描设限，避免损坏页面的重复扫描。
- 下载复用 OkHttp 客户端，64 KiB 缓冲、取消检查和约 100 ms 进度节流；合成复用两轨缓冲。
- 默认只编译 ARM64，Rust 保留 opt-level 3、thin LTO；Release 使用 R8 和资源裁剪。

平台响应时间、CDN、网络和文件大小仍决定下载耗时。以上实现不构成固定加速倍数承诺。

## 验证范围

初始公开基线已有 64 项 JVM/JNI 测试、8 项 Rust 测试和 Release Lint / 构建验证记录。真实网络验证曾覆盖抖音多清晰度、图文与 B 站视频轨道下载；单次视频轨道下载不等同于 DASH 合成保存，JNI 设备检查也不等同于完整 UI 验收。后续验证以各次构建结果为准。

0.12.0 本地验证通过 74 项 Release JVM/JNI 测试、15 项 Rust 测试及 Lint / 构建；额外两项真实 X 链接测试完成 3 档 MP4 和 3 张原图完整下载。实际混淆 Release APK 的 X JNI / DTO 检查通过；设备处于锁屏状态，未进行界面点击和媒体库保存验收。复测曾观察到 FxTwitter 对同一公开帖子间歇返回 404，有限重试与缓存重新验证不能保证外部服务始终可用。

0.13.0 的 81 项 Release JVM/JNI 测试、20 项 Rust 测试、Lint 和 ARM64 Release 构建通过；Lint 为 0 errors / 13 warnings，APK 验签与 16 KiB 对齐检查通过。真实 Pixiv 插画接口返回 1 页 1440×1080 原图元数据。用户提供的年龄受限小说只验证无正文时提示登录；未获取或保存受限正文。Pixiv 登录及完整设备 UI 未在本轮实机验收，详细范围见版本交付目录的 `verification.md`。


实况封装使用 MotionPhotoWriter，先检查 JPEG 起止标记与 MP4 头，再插入 Rust 生成的 APP1 EXIF（IFD0 方向与 ExifIFD 的小米 MVIMG 0x8897 BYTE=1）、APP1 XMP 并流式追加原视频。MediaDownloadRepository 共用 downloadVideoToTemp 完成镜像回退、重试与音画合成，共用 publishMedia 完成媒体库发布、取消检查及失败清理；普通图片与实况共用图片下载链路，无新增运行时依赖。

0.13.12 精简公共请求与内存路径：下载共用 executeMediaRequest 逐跳校验/关闭响应；公共 isRetryableHttpStatus 保持各平台原重试策略。readParserText 在 5 MiB 上限内直接从 Okio 读取 UTF-8，移除 ByteArrayOutputStream 的完整中间数组；封面客户端页面级复用。实况 EXIF 延迟生成一次，XMP 仍按每个视频的真实长度生成；小说预览与图片统计按结果缓存，完整小说仍保留用于保存。未增加依赖或改变 Keystore 持久化格式；不承诺固定网络加速比例。

0.13.13 修复图文实况只展示接口标注画质：每张实况图片携带自己的媒体 ID 和来源边长，按图验证原始播放流；接口来源边长与现有最高档相同时仍验证 default，而非跳过。最终画质以 Range 读取并由 MP4 元数据检查得到的实际尺寸决定；仅生成同分辨率的不同请求档位时会按分辨率合并，不虚报 1080p/2K/4K。

0.13.13 / versionCode 42 的 ARM64 Release 已完成测试：101 项 Android JVM/JNI、26 项 Rust 测试通过；Rust 格式、Clippy、Lint、APK 签名及 16 KiB 对齐检查完成。测试结果说明该版本构建和当前回归覆盖通过，不构成对平台接口、所有设备或未来版本的永久兼容承诺。


## 图文保存与封面复用（0.14.38）

MediaCoverCard 统一作者作品和多图结果的封面、渐变标题与勾选；ImageGalleryPanel 负责图文列表、单项详情与清晰度。MediaCollectionHeader / MediaCollectionGrid 复用顶部操作与双列 LazyVerticalGrid。0.14.39 曾让主页多图进入独立全高列表；0.14.40 改回主页结果区内嵌，移除多图导航状态及全屏分支，并按主页滚动容器的实际宽度限制网格高度。作者作品页仍是独立列表，嵌入作者详情的网格也有界。runImageSaveBatch 顺序保存、逐项发布历史、保留失败原因、传播取消；ImageDownload 使用逐跳域名校验、有限临时重试和有界流式写入，不向媒体域名发送登录 Cookie。


## 玻璃采样的单向结构（0.14.39）

用户提供的0.14.38原生日志显示RenderThread在libhwui computeClipAndTransformImpl重复递归512帧。AppBackdropContent集中持有录制层，内部将LocalPageBackdrop替换为只绘制主题背景的CanvasBackdrop；外部顶栏和底栏可采样页面，内嵌返回、平台菜单与清晰度控件不会再次读取包含自身的录制层。详情页采用相同结构。保留硬件加速及组件库材质，不以捕获Java异常或关闭所有玻璃效果掩盖原生崩溃。该结构检查不能代替同款手机的实际渲染测试。
