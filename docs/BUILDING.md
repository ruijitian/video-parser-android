# 编译指南

当前构建运行 `:app:testReleaseUnitTest :app:lintRelease :app:assembleRelease :app:assembleReleaseAndroidTest`。前三项检查主机侧回归、静态分析并生成 Release 包；最后一项只编译设备用触摸测试，不会安装到手机。Rust 的分段解析可单独用 `cargo test --manifest-path native-core/Cargo.toml --locked` 验证。

设备测试 `ViewportInstrumentation` 用本地子视图验证旋转后的触点、双指缩放、平移、取消和单指拖动，无需账号。要实际运行，需在兼容 ABI 的测试设备上安装同次构建的应用和测试包，再执行 `adb shell am instrument -w com.example.videoparser.test/com.example.videoparser.ViewportInstrumentation`。它不代替真实登录、相册和分段播放验收。

当前应用 **0.14.66 / 109**，Rust 协议 **0.14.3**。采用 Wrapper 9.9.3、AGP 9.5.3、Kotlin Compose 2.5.0、Compose BOM 2026.12.00、Platform 37.2、Build Tools 37.0.0。AGP 使用内置 Kotlin；默认测试构建类型为 Release。原 Rust Android / Host 任务及签名环境变量继续使用。JitPack 仅允许 `com.github.HaoZai000.*` 依赖组，不给全部依赖开放替代仓库。

重现 GIF 设备回归时，用 `-PtargetAbis=x86_64 -PinstrumentationBuildType=debug :app:assembleDebug :app:assembleDebugAndroidTest` 构建并在专用 x86_64 模拟器安装这两个包。把测试 MP4 放到应用外部文件目录下的 `gif-fixture.mp4`，再运行 `adb shell am instrument -w -e case xGif com.example.videoparser.test/com.example.videoparser.ViewportInstrumentation`。回归直接调用正式下载逻辑，以本地样本代替网络响应，输出成功保存的媒体库 URI 和 MIME。默认 ARM64 发布包不携带样本和设备测试代码。

## 0.14.60 登录外框与滑动触摸

原生 Dialog 不再用不透明全屏背景铺满页面；登录内容被放入统一圆角卡片内，使抖音、哔哩哔哩触摸弹窗边框和尺寸一致。抖音 WebView 按 90° 旋转并交换测量宽高，外层 FrameLayout 保持实际触摸区域，内部 WebView 子视图交换宽高后旋转，由 Android 子视图分发机制反算触摸坐标。外框复用 DialogDefaults 的 42dp 圆角、配色与边距；Dialog 窗口背景透明。三平台登录使用同一窗口外壳。真机官网触摸尚未验收。

## 0.14.58 登录页面内容方向

抖音弹窗继续复用与哔哩哔哩相同的未旋转触摸窗口和圆角内容容器。只旋转官方登录 WebView 90°；通过交换 WebView 的测量宽高，使旋转后的页面在容器内完整显示，标题、状态、按钮和外层边缘保持原方向。

## 0.14.57 登录弹窗统一与抖音方向

抖音与哔哩哔哩均通过同一原生触摸窗口承载 NexioUI 登录布局，避免两种弹窗外壳导致样式不一致；抖音弹窗内容使用 180° Compose 旋转，账号登录 WebView 与官方域名校验逻辑保留。

## 0.14.56 抖音登录触摸窗口

抖音登录弹窗通过原生 Compose Dialog 窗口承载 WebView，绕开 NexioUI `OverlayDialog` 对官网触摸事件的拦截。对话框内部仍使用 NexioUI 标题、关闭按钮、说明和操作按钮，WebView 的官网域名白名单及用户手势弹窗验证保持不变。

## 0.14.55 抖音登录 NexioUI 样式统一

抖音登录弹窗复用哔哩哔哩登录的 NexioUI 对话框、标题、关闭图标、正文、操作按钮及圆角 WebView 容器；底部提供等宽“刷新”和“关闭”按钮。抖音 WebView、登录弹出窗口、官方域名限制和会话 Cookie 行为不变。移除该页面不再使用的 Miuix 依赖。

## 0.14.51 抖音登录页移动布局

抖音登录主 WebView 与弹出窗口统一使用 WebSettings.getDefaultUserAgent 返回的系统 Android UA，按设备宽度布局并关闭 loadWithOverviewMode，关闭 WebView 缩放控件并保留水平滚动条。这样页面按手机宽度渲染，右侧登录入口仍可通过页面自身横向滑动访问。

## 0.14.50 登录入口与弹窗操作

账号登录按钮不再跟随解析或下载的忙碌状态禁用。Pixiv、抖音和哔哩哔哩弹窗复用 NexioUI 按钮和 AppActionRow；两个底部操作均使用相同权重与最小高度，在同一行等宽排列。

## 0.14.49 登录界面布局

账号登录弹窗通过 AppDialog 的 useGlassBackdrop 参数关闭页面玻璃底图，不改变登录页结构和 NexioUI 控件。抖音主 WebView 与登录弹窗窗口同时启用 useWideViewPort、loadWithOverviewMode 和 100% 文本缩放；状态与官方域名说明不设行数上限，使内容完整换行。

## 0.14.48 文案与解析开销

主页、作者详情与批量作品使用同一平台分派函数。抖音成功缓存按作品 ID 与内容类型归并，保留 32 项和 60 秒边界；未解析出 ID 的短链仍按 URL 缓存，失败结果不缓存。无实况 ID 的静态图集直接返回，不创建逐图探测协程。解析入口显式传递协程取消，finally 复位忙碌状态。新增缓存复用、类型隔离与失败重试回归测试。

## 0.14.47 列表操作按钮间距

图文和作者列表继续使用与双列封面相同宽度的操作列。保存按钮横向填满操作列、最小高度44dp；次级全选和取消各分配一半宽度、最小高度40dp；保存与次级行、两个次级按钮之间均为8dp间距。解析结果和保存逻辑不变。

执行Release测试、Lint、APK构建、作者主页Node脚本、签名和16KiB对齐检查；结果见交付目录verification.md。
## 0.14.46 列表信息与保存记录

MediaCollectionGrid 直接承载双列网格，移除内部回到顶部浮动按钮及其协程、可见性状态和覆盖层；主页的页面回到顶部按钮保持可用。MediaCollectionHeader 每项信息单独一行并使用 Ellipsis，图文的作者与加载状态分行。

已保存页的“全部删除”调用 DownloadHistoryStore.clear，仅移除 download_history 的 records 偏好键，再清空当前界面记录；不访问或删除媒体文件。沿用 Release 单测、Lint、构建、作者主页 Node 测试、APK 签名及 16 KiB 对齐检查。设备验收范围见交付目录 verification.md。

## 0.14.45 列表详情与操作区宽度

共享 `MediaCollectionHeader` 以权重分配左右区域，右侧保存、全选和取消操作与下方右侧封面同宽，并随页面可用宽度调整。图文结果左侧显示作品标题、作者及编号；作者列表显示主页编号。混合图文/视频仍留在图文列表展示，不重复创建独立视频详情区。解析器、下载器及 Rust 协议未改动。

执行 Release 测试、Lint 和 APK 构建；同时运行作者主页 Node 测试、签名/版本和 16 KiB 对齐检查。最终结果与真机验收边界见交付目录 verification.md。

## 0.14.44 全局装饰边缘与滚动裁剪

应用启动时将 NexioMaterial.level 设为 Frosted，SoftGlassTheme 同步使用 FROSTED。组件库原生配置保留模糊、关闭边光与折射，覆盖底栏、图标按钮、选择器和弹层；不复制或修改第三方库源码。共享返回/关闭按钮将 shadowAlpha 设为 0，移除输入框额外 drawWithContent/Stroke 覆盖层，保留库原生必要的输入焦点提示。

普通滚动页使用 verticalScroll 后再应用 scaffoldPadding，按库文档将避让留白置于滚动内容内，内容可延伸到底栏后方，不在底栏上缘产生矩形截断。作者列表仍不安装外层滚动，scaffoldPadding 保持在固定布局根节点，只有作品网格滑动。

验证命令保持 :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease。构建、签名、版本、图片/原生库校验和设备验收范围见本轮交付目录 verification.md。

## 0.14.43 作者列表固定与回到顶部

作者列表显示时，主页使用有界高度的 Column，不安装外层 verticalScroll 或顶栏 nestedScrollConnection；输入区、状态、作品操作和底部提示固定。AuthorBatchPanel 使用 weight(1f) 接收剩余高度，网格再分配面板剩余高度；不再按三行封面高度估算作者列表。打开详情时恢复主页滚动，从详情返回后复用按作者身份保存的 LazyGridState。

MediaCollectionGrid 统一提供 NexioUI 圆形回到顶部按钮，点击只滚动自身列表；普通主页与详情的回到顶部按钮控制页面。按钮可见性使用 derivedStateOf，避免每个滚动像素重组整个页面。图文网格原有高度策略保留，列表操作区由 176dp 收窄为 156dp，保存按钮最小高度沿用共享组件的 40dp。

验证仍运行 :app:testReleaseUnitTest、:app:lintRelease、:app:assembleRelease 及两个作者主页 Node 脚本测试；最终结果和设备验收边界见交付目录 verification.md。

## 0.14.42 作者主页内嵌解析结果

作者主页作品列表直接显示在“视频解析”主页的输入区下方；主页输入、状态卡片、底部导航和其他标签页保持可用。作品详情复用主页结果展示，不再创建二级 `Scaffold`。列表由 `BoxWithConstraints` 根据实际宽度限制为最多三行，LazyVerticalGrid 在有限高度内滚动。保存及选择操作沿同一右侧列对齐。

标准 Release 测试、Lint 与 APK 构建命令不变。最终构建、JVM/JNI 与 Node 测试、Lint、签名及 APK 信息以本轮交付目录 `verification.md` 为准；未完成真机验收时会在记录中注明。

## 0.14.41 主页结果组件一致性

多项图文不再触发列表页导航；结果仍由主页 `videoResultContent` 内嵌 `ImageGalleryPanel`，保留主页输入区、底栏、双列选择、保存和详情。按平台及媒体类型隐藏抖音图集重复的视频封面/作品详情/清晰度/下载区，同时保留单视频和X混合帖视频操作。网格用 `BoxWithConstraints` 按实际宽度限制行数。作者主页的独立批量页面不变。删除未使用的 `fullPage` 参数和两条专用布局分支。

标准 Release 测试、Lint 与 APK 构建命令不变。新增7个纯逻辑回归断言，覆盖抖音多图复合响应、普通单视频、单图/多图无视频、Pixiv 图片、哔哩哔哩视频及 X 混合帖。JVM 测试不覆盖 Android RenderThread；交付目录 verification.md 区分源码结构检查与实际设备验证。

执行验证：Windows + PowerShell 7 下运行 .\gradlew.bat :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease --console=plain --offline，主页脚本另用 node --test 验证。最终结果、APK 与校验摘要见交付目录 verification.md；本轮未进行真机点击保存或平台在线验收。
## 0.14.36 全局按钮与文字

统一 14sp 正文、13sp 按钮、12sp 说明与分级标题，保留系统字体缩放。共享 NexioUI Button / FlatTextButton 收紧内容边距，按钮按内容定宽；FlowRow 让多操作区在窄屏自动换行。原生 OptionDropdownMenu、封面内标题、解析/下载/登录及 Rust 协议保持不变。此版本构建产物和验证记录存入独立日期时间目录，验证结果以同目录 verification.md 为准。

验证：Release构建、130 JVM/JNI测试和9 Node测试通过；Lint 0 errors / 23 warnings；v2签名与前版证书一致，16KiB ZIP/ELF对齐通过。APK：`outputs/global-controls-v01436-20261216-102915/VideoParser-v0.14.36-arm64.apk`；SHA-256：`FE8CEEA5DC427AB4CBD837A47EEB14093436E39F3A14427512D796FCB0AFAE51`。未做真机UI验收，详见同目录verification.md。

## 历史构建说明（旧版本，不代表当前 UI）

### 0.14.32 官方 SuperDropdown 接入（样式尚有覆盖）

账号平台、说明和登录/退出操作已改用 Miuix SuperDropdown，但继承了应用压缩 Density 和字体样式覆盖，因此未与官方默认尺寸完全一致；此问题由 0.14.33 修正。

### 0.14.31 Miuix 锚定选择与 Pexiov 折叠

单视频与作者详情的清晰度选项以 Miuix ListPopup/DropdownImpl 锚定触发行右侧弹出，当前清晰度和上下选择图标保留在原行；菜单贴合触发行，不挤动页面，选中、点击外部或系统返回后关闭。账号平台、登录说明及登录/退出按钮继续在同一卡片中按 Pexiov 的连接式展开方式显示。单视频解析、解析下载、账号会话及 Rust 核心未修改。

验证：Release JVM/JNI 测试 130 项通过；Lint 0 errors / 31 warnings；ARM64 APK v2 签名、证书兼容性和 16 KiB 对齐检查通过。APK：projects/video-parser-apk/outputs/miuix-expand-parity-v01431-20261218-024705/VideoParser-v0.14.31-arm64.apk；SHA-256：E65ACC329CC313331824E6E0EF72721B47A79D03C27EE1ED9C4FDFB4BC6ED448。

### 0.14.30 Pexiov 风格与折叠修复

账号管理默认折叠，点击标题可展开三平台选项、当前平台登录说明及账号密码登录/退出按钮；再次点击或系统返回键可收起，切换平台后面板仍保持打开。平台行与清晰度选项均使用 Miuix `BasicComponent`，不创建悬浮菜单。清晰度选择直接在当前页面或作品详情内容中展开，按返回收起，选择后自动关闭。作者作品双列封面采用简洁圆角卡片、底部标题渐变和右上角多选控件。浅色/深色背景随系统模式切换，单视频解析、解析下载协议与 Rust 核心保持不变。

验证：Release JVM/JNI 测试 130 项通过，0 failures/errors/skipped；Release Lint 0 errors / 31 warnings；ARM64 Release APK 构建、v2 签名与 16 KiB ZIP 对齐检查通过。APK 大小 3,699,030 bytes，SHA-256 `0C299D5A51832804986828DF91107084F8AB869DB08710201D9C828D186F5763`；应用签名证书与前一版一致。交付包与验证材料：`projects/video-parser-apk/outputs/pexiov-fold-v01430-20261218-015831/`；修改前完整正式源码备份：`projects/video-parser-apk/backup/formal-source-before-pexiov-fold-20261218-014500/formal-source/`。按用户自行验收安排，本轮未安装 APK 或操作手机界面。

### 0.14.29 原位折叠展开

账号平台、单视频与作者详情清晰度选择器共用 Miuix 原位展开列表。选项直接接在触发行下方，展开不会覆盖详情层，也不会漂浮在滚动区域之外；选择后自动收起。长选项列表限制高度并在列表内部滚动，解析、下载和账号会话逻辑不变。

### 0.14.28 贴合触发行的 Miuix 菜单

保留现有界面布局、配色、字号与尺寸。账号平台、单视频和作者作品详情的清晰度选项统一使用 Miuix 圆角菜单，并移除菜单与触发行之间的额外空隙；登录状态和展开箭头原位垂直居中。其他控件继续使用 Miuix，解析及保存逻辑不变。

### 0.14.27 统一展开菜单

保留 0.14.24 的原有界面布局、配色与尺寸。账号平台、单视频和作者作品详情的清晰度选项统一为右侧锚定的 Miuix 圆角菜单，去掉清晰度内联卡片。登录状态和展开箭头在原位置垂直居中；解析及保存逻辑不变。
### 0.14.26 保持原 UI 的 Miuix 实现

本次恢复 0.14.24 的界面源码，以保留主页、账号、批量网格和详情的原有视觉及交互。核查所有交互控件均来自 Miuix 0.4.9；Foundation 仅用于布局、图片、滚动及语义，官方登录使用 WebView。0.14.25 的默认主题和布局尝试已撤回；未修改平台解析、下载和账号业务逻辑。
产物与验证：`projects/video-parser-apk/outputs/miuix-preserved-v01426-20261217-211113/verification.md`。原 UI 基准：`projects/video-parser-apk/backup/formal-source-before-miuix-native-ui-20261217-184826/formal-source`；回调前源码备份：`projects/video-parser-apk/backup/formal-source-before-preserve-miuix-ui-20261217-211000/formal-source`。

### 0.14.24 Miuix 悬浮账号平台选择

界面交互控件统一由 Miuix 实现，包括按钮、文本框、图标、复选框、卡片、进度条、对话框及下拉菜单。账号平台浮层由 Miuix `BasicComponent`、`ListPopup` 与 `DropdownImpl` 组合，账号卡片不会因展开而被撑高；平台状态及登录/退出行为保持不变。Compose Foundation 负责布局、网格滚动、图片及裁剪，官方登录页由 Android WebView 承载。作者页按剩余高度分配双列网格，仅网格滚动，底部说明自然换行并避让系统导航区域。作品列表视口、封面和卡片统一圆角，详情无额外边框；解析和下载逻辑未变。

最终构建与验证记录见 `projects/video-parser-apk/outputs/miuix-ui-v01424-20261217-183714/verification.md`。本轮修改前的完整正式源码备份见 `projects/video-parser-apk/backup/formal-source-before-miuix-reuse-20261217-182000/formal-source/`。本轮未在真机目视验收。

### 0.14.22 Miuix 控件复用

返回、批量勾选和菜单状态图标改为复用 Miuix 控件；平台与清晰度菜单使用同一选项行。多视频详情返回键已并入结果卡片标题，不再单独悬空。单视频页和媒体处理逻辑保持原行为。

验证：130 项 Release JVM/JNI 测试通过；Lint 0 errors / 27 warnings；ARM64 Release APK 构建、v2 签名和 16 KiB 对齐通过。未安装到手机，尚无设备目视验收。

APK、SHA-256 和验证记录：`projects/video-parser-apk/outputs/miuix-control-reuse-v01422-20261217-165111/`。修改前正式源码备份：`projects/video-parser-apk/backup/formal-source-before-miuix-controls-20261217-163549/formal-source/`。

### 0.14.21 作者多视频导航与详情边框

作者作品列表与详情页的关闭入口统一为 MIUI 风格细线左箭头。详情弹层移除外层画布底色、圆角和额外留白，保留内部解析结果卡片；单视频解析 UI 不变。

验证：Release JVM/JNI 测试、ARM64 APK 构建、签名与 16 KiB 对齐结果见本轮验证记录。未连接手机进行目视验收。

APK、SHA-256 和验证说明：`projects/video-parser-apk/outputs/author-detail-chevron-v01421-20261217-160334/`。修改前完整正式源码备份：`projects/video-parser-apk/backup/formal-source-before-author-detail-chevron-20261217-155540/formal-source/`。

### 0.14.20 作者详情页 UI 修正

作者多视频详情页移除内容卡片外围描边，列表页退出入口和详情弹窗关闭入口均使用 X 按钮。单视频解析仍保留原有结果卡片描边与布局。

验证：Release JVM/JNI 单元测试 130 项通过，Release Kotlin 编译及 ARM64 APK 构建通过。APK v2 签名和 16 KiB 对齐检查通过。构建时跳过 `lintVitalRelease`：本机 lint-cache JAR 被其他进程占用，未清理缓存或结束进程。未安装到手机，尚未目视验收。

APK、SHA-256 和验证说明：`projects/video-parser-apk/outputs/author-detail-close-ui-v01420-20261217-153325/`。修改前完整正式源码备份：`projects/video-parser-apk/backup/formal-source-before-author-detail-close-ui-20261217-151500/formal-source/`。

### 0.14.19 解析与列表性能优化

平台 API 的 2xx JSON 解码失败、超出 5 MiB 的正文不再重复请求；短暂网络故障、可重试 HTTP 状态和抖音首次空分享页仍使用有界重试。多个抖音实况图的清晰度探测最多同时处理两张并保持列表顺序。封面位图以 12 MiB LRU 上限复用；作者作品列表按设备宽度及已加载行数调整高度。

验证：Release JVM/JNI 测试 130 项通过；主页 Node 测试 9 项通过；Release Lint 为 0 errors / 31 warnings；ARM64 Release 构建成功。APK 包名 `com.example.videoparser`、versionCode 62、versionName 0.14.19，大小 3,682,978 bytes；APK v2 签名与 16 KiB 对齐验证通过，签名证书与 0.14.18 相同。SHA-256：`11B7B6154E7301368C7D4D0C3E309BC6C6C7840EF48604E214F8E28FA8DA5174`。APK 和验证材料位于 `projects/video-parser-apk/outputs/review-optimization-v01419-20261217-133144/`。未安装到手机，界面尚未真机目视验收。

0.14.9 Release 验证：121 项 JVM/JNI 测试、31 项 Rust 测试和 6 项主页观察器 Node 测试通过；Rust fmt / Clippy 通过；Lint 为 0 errors / 31 warnings / 1 hint。ARM64 APK 通过 v2 签名和 16 KiB 对齐检查，体积 3,670,258 bytes，SHA-256 `4A01243370F666138911B1E06285697002D750A9BFF090FB344EAAC394FA07A5`。交付目录为 `projects/video-parser-apk/outputs/build-bilibili-profile-v0149-20261216-210351`，使用本机 Android Debug 测试证书签名。

0.14.10 Release 验证：121 项 Android JVM/JNI 测试、6 项主页观察器 Node 测试通过；Lint 为 0 errors / 31 warnings / 1 hint。ARM64 APK 通过 v2 签名和 16 KiB 对齐检查，体积 3,671,730 bytes，SHA-256 `DAAB5E7EEE121F95290C35B47D312F3C53E2F2EB7F7E86D88A0A4D846478E3CF`。交付目录为 `projects/video-parser-apk/outputs/build-login-dropdown-v01410-20261216-214150`，使用本机 Android Debug 测试证书签名；未执行真机目视验收。

0.14.9 复测记录：https://b23.tv/Pj880f6 重定向到 UID 3537107247172282；当时构建主机访问空间页获得验证页，WBI / 旧 Web 接口返回 HTTP 412，APP 回退返回 code -400。该次没有可用 ADB，因此无法确认 0.14.9 的手机导入结果。

### 0.14.17 本地验证构建

修复 Bilibili 作者主页首屏读取：等待官方 WebView 首屏响应后，若没有数据则直连官方系列列表；该接口不可用时再回退官方旧版空间列表。后续页也优先直连，失败时继续用页面会话和原有备用流程。直连只访问 `api.bilibili.com`，关闭重定向和 CookieJar 自动注入，并且最多重试一次短暂网络/服务器错误。账号卡片回到 0.14.15 的布局，在原有文本区域内居中平台、登录状态与折叠箭头。

验证：Android Release 单元测试 128 项通过；主页 Node 测试 9 项通过；Release Lint 0 errors / 31 warnings / 1 hint；ARM64 Release 构建成功。APK v2 签名和 16 KiB 对齐检查通过；新旧 APK 签名证书一致。文件大小 3,682,198 bytes，SHA-256 `756B4B7B49A6932FBC5ED539D968E0B2A7213B10F652F11D2EEF4DAF1B903B7C`。

APK、SHA-256、校验日志与验证摘要见 `projects/video-parser-apk/outputs/build-bilibili-author-direct-fallback-v01417-20261217-125227/`。修改前完整正式源码备份见 `projects/video-parser-apk/backup/formal-source-before-bilibili-direct-fallback-ui-20261217-122010/formal-source/`。未在手机安装或测试；B 站主页实时导入与 UI 对齐需用户复测。

### 0.14.18 登录区样式回归

账号登录标题、说明文字、平台名称及下拉选项恢复 0.14.13 的左对齐结构和相对位置；状态文字与折叠箭头放在固定高度行内垂直居中，选中标记保持在菜单右侧。平台登录、退出及媒体解析行为不变。

验证：Release 单元测试 128 项通过；Release Lint 为 0 errors / 31 warnings；ARM64 Release 构建成功。APK 包名 `com.example.videoparser`、versionCode 61、versionName 0.14.18、ABI `arm64-v8a`，大小 3,681,838 bytes。v2 签名验证通过，证书 SHA-256 与 0.14.17 相同；16 KiB 页面 ZIP 对齐通过。APK SHA-256：`F4969998999C69B6FA0F4525D1E3ECC86211C974B66AE02FCA145D811E87E188`。APK、摘要、Gradle / 签名 / 对齐日志和验证说明位于 `projects/video-parser-apk/outputs/build-account-login-ui-v01418-20261217-131609/`。未安装到手机，尚未进行真机目视验收。

### 0.14.16 本地验证构建

修复 Bilibili 作者主页导入 0 条：自动读取开始前，匿名请求官方 `x/frontend/finger/spi` 接口并将校验后的 `buvid3` / `buvid4` 仅安装到 B 站官方 WebView Cookie；账号 Cookie 不会包含在设备指纹请求中。请求使用当前 Android System WebView User-Agent。主页读取增加脚本就绪和接口 HTTP 错误诊断，便于区分页面未注入、网络/风控响应和设备标识失败。账号登录入口和已登录状态行居中，折叠图标放入固定尺寸容器。

验证：Android Release JVM/JNI 测试 125 项通过；Rust fmt / Clippy 通过、31 项测试通过；作者主页 Node 合同测试 9 项通过；Release Lint 0 errors / 31 warnings；ARM64 Release 构建成功。APK v2 签名与 16 KiB 对齐检查通过，大小 3,677,730 bytes，SHA-256 `E15AB31B358E7745D017C52714FB6DF946191565D0E756D2D0EA0D4C8B85DC44`。

只读官方接口复测（不带账号 Cookie）：获取官方 `buvid3` / `buvid4` 后，`/x/series/recArchivesByKeywords` 返回 HTTP 200、API code 0 和 29 条列表项；同次请求 `/x/space/arc/search` 仍返回 HTTP 412。该结果验证新版实际使用的系列回退接口在设备标识存在时可返回公开列表。未在用户手机执行 UI 或登录态验收；由用户安装后复测。APK、日志和摘要位于 `projects/video-parser-apk/outputs/build-bilibili-fingerprint-login-center-v01416-20261217-111803/`。

### 0.14.15 本地验证构建

应用 0.14.15 / versionCode 58，Rust JNI 协议保持 0.14.1。针对 Bilibili 作者主页长时间等待后仍显示 0 条作品的情况，增加页面资源观察兜底：当 fetch/XHR 钩子遗漏时，只对作者 UID 和官方列表接口校验通过的请求，在同一官方 WebView 会话重放一次；现有分页、备用接口、登录 Cookie 处理及单视频流程保持不变。

验证：Android Release JVM/JNI 测试 123 项通过；作者主页 Node 合同测试 8 项通过；Release Lint 0 errors / 31 warnings / 1 hint；ARM64 Release 构建成功。APK v2 签名与 16 KiB 对齐检查通过，文件大小 3675526 bytes，SHA-256 `CC56C59973F018FC857D2E4F20E9CD6172C22AEB3902C6EB7674596EFF1C5343`。

APK、SHA-256 与验证摘要见 `projects/video-parser-apk/outputs/build-bilibili-feed-observer-v01415-20261217-102049/`。完整正式源码备份见 `projects/video-parser-apk/backup/formal-source-before-bilibili-feed-observer-v01415-20261217-101254/formal-source/`。本轮未操作手机；构建主机匿名列表请求返回 HTTP 412，真实登录态主页导入待用户验收。

### 0.14.14 本地验证构建

应用 0.14.14 / versionCode 57，Rust JNI 协议保持 0.14.1。修复 Bilibili 短链跳转到 `m.bilibili.com/space/{UID}` 后被解析器拒绝的问题；移动站个人空间地址统一转换为 `space.bilibili.com/{UID}/video`，然后进入现有作者主页自动读取流程。主页读取、登录会话和单视频解析下载逻辑未调整。

验证：Android Release JVM/JNI 测试 123 项通过；Rust `cargo test --locked` 31 项通过，`cargo fmt -- --check` 与 Clippy `-D warnings` 通过；作者主页 Node 合同测试 7 项通过。Release Lint 0 errors / 31 warnings；ARM64 Release APK 构建成功。APK v2 签名与 16 KiB 对齐检查通过，文件大小 3,675,186 bytes，SHA-256 `C8A88991C7ED02D09FA13CF2C9AD2C2E877D89D1ADB59C8118764A72C6E2585D`，使用本机 Android Debug 测试证书签名。

APK、Gradle 日志、SHA-256 与验证摘要见 `projects/video-parser-apk/outputs/build-bilibili-mobile-redirect-v01414-20261217-093949/`。修改前完整正式源码备份见 `projects/video-parser-apk/backup/formal-source-before-bilibili-mobile-redirect-20261217/formal-source/`。本轮未安装或操作手机；真实主页作品导入由用户自行验收。

### 0.14.13 本地验证构建

应用 0.14.13 / versionCode 56，Rust JNI 协议保持 0.14.1。修复 B 站作者主页短链解析失败：作者作品列表由隐藏的 Bilibili 官方空间 WebView 加载，并通过现有 AndroidX WebKit 响应观察器自动导入；读取前将加密保存且经过白名单筛选的登录 Cookie 恢复到 .bilibili.com 域，首屏或翻页无响应时在同一官方会话中尝试备用列表。验证、登录失效或响应不兼容时显示错误状态并保留已导入作品。单视频流程与下载流程未调整。

Release 验证：Android JVM/JNI 测试 123 项通过；node --test scripts/test-author-feed.cjs scripts/test-bilibili-author-feed.cjs 7 项通过；Release Lint 成功，0 errors / 31 warnings / 1 hint。ARM64 APK 构建成功，v2 签名与 16 KiB 对齐检查通过；大小 3,675,258 bytes，SHA-256 3A6985BC7BD7A00C3C1ABCE3C3C8096F3B78F5DBDF82744AC8062FBF7E437E68。签名使用本机 Android Debug 测试证书。

APK 和哈希文件位于 projects/video-parser-apk/outputs/build-bilibili-webview-v01413-20261217-090153/。修改前完整正式源码备份位于 projects/video-parser-apk/backup/formal-source-before-bilibili-webview-docs-20261217-090831/formal-source/。APK 已准备给用户在设备上自行验收；本轮自动化检查不代表已确认真实账号态主页作品导入成功。
### 0.14.12 本地验证构建

应用 0.14.12 / versionCode 55。Release JVM/JNI 回归 128 项通过，1 项显式联网探测按默认设置跳过；Rust 31 项、Rust fmt、Clippy 和抖音作者主页 Node 测试 4 项通过。Release lint 0 errors / 31 warnings / 1 hint，Release APK 构建成功。APK 为 ARM64，大小 3,701,242 bytes，SHA-256 F5EE6A9A56988430417DEB5A169AAFF143B8508BCE87532300E49E65DAD01EC2；v2 签名及 16 KiB 对齐验证通过，使用本机 Android Debug 测试证书签名。

APK、校验摘要见 projects/video-parser-apk/outputs/build-bilibili-direct-api-v01412-20261217-004526/。修改前完整正式源码备份见 projects/video-parser-apk/backup/formal-source-before-bilibili-release-20261217-004441/formal-source/。该包已保留数据覆盖安装到设备 2206122SC，系统从 0.14.8 升级至 0.14.12；Activity 启动且进程存活。B 站作者主页的实际导入仍待在设备登录态中手动复测；构建和自动化测试不代表平台实时接口已成功。

## 1. 已验证环境

| 工具 | 版本 / 要求 |
| --- | --- |
| 操作系统 | Windows x64 |
| Shell | PowerShell 7+，命令名 `pwsh` |
| JDK | 21 |
| Gradle | Wrapper 9.9.3 |
| Android Gradle Plugin | 9.5.3 |
| Kotlin / Compose 插件 | 2.5.0（Compose 插件，Kotlin 由 AGP 内置） |
| Android SDK | Platform 37.2，Build Tools 37.0.0 |
| Android NDK | r30，SDK 组件版本 `30.0.16248370` |
| Rust | 1.100.1，Windows GNU 主机工具链已验证 |
| 默认 Android ABI | `arm64-v8a` / `aarch64-linux-android` |

应用最低 Android 8.0（API 26），compileSdk 37.2、targetSdk 34。脚本调用 Windows NDK 的 `.cmd` 链接器，主机测试加载 `.dll`，因此目前不要直接在 Linux / macOS 上运行整套 Gradle 构建。

## 2. 安装工具与环境

先安装 [Git](https://git-scm.com/)、[PowerShell 7](https://github.com/PowerShell/PowerShell/releases)、[JDK 21](https://adoptium.net/temurin/releases/?version=21)、[Android SDK Command-line Tools](https://developer.android.com/studio#command-tools) 和 [Rustup](https://rustup.rs/)。Windows Rust 主机工具链需要相应链接器：GNU 版本需要 MinGW GCC，MSVC 版本需要 Visual Studio C++ Build Tools。Android 交叉编译使用 NDK 内的 Clang。

以下从 PowerShell 7 执行，将示例路径改为自己的安装位置。工具和缓存目录无需放进源码：

```powershell
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8
$env:JAVA_HOME = 'D:\Tools\jdk-21'
$env:ANDROID_HOME = 'D:\Tools\android-sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

# 将官方 command-line tools 解压为此布局：cmdline-tools/latest/bin/sdkmanager.bat
$sdkmanager = Join-Path $env:ANDROID_HOME 'cmdline-tools/latest/bin/sdkmanager.bat'
& $sdkmanager 'platform-tools' 'platforms;android-37.2' 'build-tools;37.0.0' 'ndk;30.0.16248370'
& $sdkmanager --licenses
$env:ANDROID_NDK_HOME = Join-Path $env:ANDROID_HOME 'ndk/30.0.16248370'

rustup toolchain install 1.100.1 --profile minimal
rustup component add --toolchain 1.100.1 rustfmt clippy
rustup target add --toolchain 1.100.1 aarch64-linux-android
java -version
pwsh --version
cargo +1.100.1 --version
```

默认沿用 Rustup 和 Gradle 标准缓存位置。如需自定义缓存，在首次安装前设置 `CARGO_HOME`、`RUSTUP_HOME`、`GRADLE_USER_HOME`，并把 `$env:CARGO_HOME\bin` 加入 PATH。**不要将真实凭据或缓存路径写入已跟踪文件。** 脚本不依赖维护者的工作区目录。

如果 NDK 安装在 SDK 之外，直接设置 `ANDROID_NDK_HOME` 指向 NDK 根目录，根目录应存在 `toolchains/llvm/prebuilt/windows-x86_64/bin`。未设置时脚本会查找 `$ANDROID_HOME/ndk/30.0.16248370`，并兼容 `ANDROID_SDK_ROOT`。

## 3. 获取源码和编译

```powershell
git clone https://github.com/ruijitian/video-parser-android.git
Set-Location video-parser-android
.\gradlew.bat :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease --console=plain
```

Gradle 自动构建 Rust 主机 JNI（用于 JVM 单测）和所选 Android ABI JNI。无需手动复制 `.so`，也无需 Python。首次运行会联网下载工具与依赖；后续缓存完整时可追加 `--offline`。

| 内容 | 输出位置 |
| --- | --- |
| ARM64 Release APK | `app/build/outputs/apk/release/app-release.apk` |
| R8 mapping | `app/build/outputs/mapping/release/mapping.txt` |
| JVM 测试结果 | `app/build/test-results/testReleaseUnitTest/` |
| Lint 报告 | `app/build/reports/lint-results-release.html` |
| Android JNI | `app/build/generated/rust-jni/` |
| 主机 JNI | `app/build/generated/rust-host/` |

Debug 编译：`.\gradlew.bat :app:assembleDebug`；Debug 包更大，不能用其体积代替 Release 结果。Release 启用 R8、资源裁剪和原生库压缩，JNI 名称及 Gson DTO 的必要保留规则在 `app/proguard-rules.pro`。

## 4. 编译其他架构

先安装所需 target，再通过一个带引号的 Gradle 参数选择 ABI：

```powershell
rustup target add --toolchain 1.100.1 armv7-linux-androideabi x86_64-linux-android i686-linux-android
.\gradlew.bat :app:assembleRelease '-PtargetAbis=x86_64'
# 多架构通用包，体积会更大：
.\gradlew.bat :app:clean :app:assembleRelease '-PtargetAbis=arm64-v8a,armeabi-v7a,x86_64,x86'
```

| ABI | Rust target |
| --- | --- |
| arm64-v8a | aarch64-linux-android |
| armeabi-v7a | armv7-linux-androideabi |
| x86_64 | x86_64-linux-android |
| x86 | i686-linux-android |

切换架构后建议先 `:app:clean`，确保交付包只有当前选择的原生库。每种架构应在相应设备或模拟器上验证。

## 5. 发布签名

未设置签名变量时，Release 使用 Android 插件在本机生成的测试签名。这不会发布维护者私钥，也不保证与从 Releases 下载的 APK 可以互相覆盖安装。

长期公开发行应生成并妥善备份自己的密钥（终端交互输入密码，不把密码写入命令历史）：

```powershell
# 目录请放在仓库外，先自行创建该目录
& "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -v -keystore 'D:\PrivateKeys\video-parser.jks' -alias video-parser -keyalg RSA -keysize 3072 -validity 10000
$env:VP_KEYSTORE_FILE = 'D:\PrivateKeys\video-parser.jks'
$env:VP_KEY_ALIAS = 'video-parser'
$env:VP_KEYSTORE_PASSWORD = Read-Host 'Keystore password' -MaskInput
$env:VP_KEY_PASSWORD = Read-Host 'Key password' -MaskInput
.\gradlew.bat :app:assembleRelease
# 编译结束后清除当前会话中的密码变量
Remove-Item Env:VP_KEYSTORE_PASSWORD,Env:VP_KEY_PASSWORD
```

四个 `VP_*` 变量必须全部提供或全部不设置；部分缺失时配置会失败。密钥、密码文件、`local.properties` 都由 `.gitignore` 排除，提交前仍应检查 `git diff --cached`。签名丢失后无法对相同包名做保留数据更新。

## 6. 测试与校验

可单独运行抖音作者主页观察器 JavaScript 合同测试：`node --test scripts/test-author-feed.cjs`。Bilibili WBI 签名、Cookie 传递与分页使用 Android 回归测试；自动化测试不模拟真实平台登录、风控或手机网络环境。Android System WebView 的 document-start 与 Web Message Listener 仅用于抖音作者主页功能。

### 0.14.4 本地验证构建

应用 0.14.4 / versionCode 47；Rust JNI 协议保持 0.14.1。单条解析结果恢复到页面内展示，清晰度选项保持当前内联展开；批量作品详情继续使用独立窗口。哔哩哔哩、抖音、Pixiv 共用 Miuix 平台选择和登录/退出操作；作者主页多视频界面隐藏账号管理。抖音登录窗口使用桌面版官网并自动触发官方登录面板。

0.14.4 Release 的 Android JVM/JNI 测试 115 项、Rust 测试 30 项、作者主页 Node 合同测试 4 项通过；Rust fmt 与 Clippy `-D warnings` 通过。Lint 为 0 errors / 28 warnings。ARM64 APK 为 3,656,406 bytes，SHA-256 `A0C988A43D4A9854C1F516C5B36D439A43DD5A1B6C0677FAE1C138E93ADD0405`；APK v2 签名与 16 KiB zipalign 校验通过。本机 Android Debug 测试证书签名。

最终 APK、Gradle 日志、SHA-256 与验证摘要见 `projects/video-parser-apk/outputs/build-single-ui-shared-login-v0144-final-20261216-150123/`；修改前完整源码备份见 `projects/video-parser-apk/backup/formal-source-before-shared-login-single-ui-20261216-143504/formal-source/`，批量页提示修正前快照见 `projects/video-parser-apk/backup/formal-source-before-author-login-hint-20261216-145817/formal-source/`。

APK 已保留数据覆盖安装到设备 8ef72f13，系统确认 versionCode 47 / 0.14.4，应用 Activity 可启动。检查时设备处于熄屏待机，单条解析布局、登录平台弹出列表和抖音官网自动打开登录面板未完成真机点按验收。

### 0.14.3 本地验证构建

应用 0.14.3 / versionCode 46；Rust JNI 协议保持 0.14.1。单条链接恢复旧入口文案，作者主页通过不可见官方 WebView 自动读取和分页，不弹出网页读取窗口或显示手动读取按钮。账号管理按哔哩哔哩、抖音、Pixiv 分别折叠展开。

Release JVM/JNI 测试 115 项通过；Rust 测试 30 项、`cargo fmt -- --check`、Clippy `-D warnings` 通过；Node 作者响应观察器合同测试 4 项通过。Release Lint 0 errors / 26 warnings，Release 构建成功；APK v2 签名及 16 KiB zipalign 检查通过。

APK 大小 3,647,070 bytes，SHA-256 `815D3F52EECDF4236DF5ACE7243BE52879E44A529B0D2A567215D3D4B8C909CD`，使用本机 Android Debug 测试证书签名。产物和校验清单位于 `projects/video-parser-apk/outputs/build-author-auto-reader-accounts-v0143-20261216-140408/`。

APK 已保留数据覆盖安装至小米 2206122SC（Android 17 / HyperOS 4.0），系统报告 versionCode 46 / 0.14.3。安装后设备返回锁屏，未进行主页自动读取、账号折叠项或单视频页面的真机交互验收；构建及自动化测试不等同于上述 UI 实机验收。

### 0.14.2 本地验证构建

应用 0.14.2 / versionCode 45；Rust JNI 协议保持 0.14.1。主页识别后先进入作品页，用户主动点按后才打开读取窗口；抖音登录使用官方 WebView；账号卡片可折叠；批量保存操作位于作者列表上方。无 Rust 协议变化或新增依赖。

Release JVM/JNI 测试 115 项通过；Rust 测试 30 项通过，`cargo fmt -- --check` 与 Clippy `-D warnings` 通过；Node 作者响应观察器测试 4 项通过。Lint 0 errors / 26 warnings，Release 构建成功；APK v2 签名及 16 KiB zipalign 检查通过。

APK 为 3,648,814 bytes，SHA-256 `EE80C0949235D2414A15FAB137DE65F77575A1A8284D56AF0EB1988E8AE827C6`，使用本机 Android Debug 测试证书签名。产物与哈希见 `projects/video-parser-apk/outputs/build-author-account-ui-v0142-20261216-133143/`。

0.14.2 已保留应用数据覆盖安装到小米 2206122SC（Android 17 / HyperOS 4.0）。设备 UI 层级检查在作者作品页看到列表顶部“保存所选”按钮且未显示读取对话框；系统拒绝 ADB 输入注入，因此未手动点按折叠账号卡片、抖音登录页或重新解析主页链接。

### 0.14.1 本地验证构建

应用 / Rust 核心 0.14.1 / versionCode 44。本次 ARM64 Release 包含 AndroidX WebKit 作者响应观察器、作者双列/批量 UI 与详情内联清晰度选择器。Release JVM/JNI 测试 115 项通过；Rust 30 项测试、fmt、Clippy `-D warnings` 通过；Node 响应观察器合同测试 4 项通过。Release Lint 0 errors / 26 warnings。APK 的 v2 签名与 Android 16 KiB zipalign 校验通过。

APK 大小 3,646,562 bytes，SHA-256 `C273A298781E8A3889D923CFD4C6B18C458127D37185DBE8E2E1259C5ADEC405`。本地产物使用 Android 本机测试证书签名；不可据此与其他签名的安装包保证覆盖更新。带时间戳的 APK、哈希和完整构建日志见 `projects/video-parser-apk/outputs/build-author-batch-ui-retry-v0141-20261216-130700/`。

设备曾在 0.14.0 开发包中以抖音官方登录导入该测试作者的 261 条主页作品。0.14.1 APK 已覆盖安装并保留数据；用户后来确认详情档位菜单与两条作品批量保存均正常。该结果只覆盖当前设备及已测试作品。

### 0.13.13 历史验证版本

当前发布版本为 0.13.13 / versionCode 42（ARM64），已完成测试。对应构建记录为 Android Release JVM/JNI 101 项、Rust 26 项，`cargo fmt --check`、Clippy `-D warnings`、Release Lint、APK 签名和 Android 16 KiB 对齐检查均已执行。Release Lint 为 0 errors / 20 warnings；警告详情以构建报告为准。APK 大小为 3,583,343 bytes，SHA-256 为 `83200832CE1D441877DA2BC336FECEF59FC58E6389FE9391A52AF31D44634444`。APK 使用本机 Android Debug 测试证书签名。

上述结果对应已发布构建。自行构建时仍应重新执行以下校验；构建成功不代表平台接口、网络环境或所有设备相册的行为永久一致。

```powershell
# Rust 独立验证：从 crate 目录运行，确保 rust-toolchain.toml 生效
Push-Location native-core
cargo fmt -- --check
cargo clippy --locked --all-targets -- -D warnings
cargo test --locked
Pop-Location

# JVM/JNI、Lint 和实际精简包
.\gradlew.bat :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease --console=plain
$apk = 'app/build/outputs/apk/release/app-release.apk'
& "$env:ANDROID_HOME\build-tools\35.0.0\apksigner.bat" verify --verbose $apk
& "$env:ANDROID_HOME\build-tools\35.0.0\zipalign.exe" -c -P 16 4 $apk
Get-FileHash $apk -Algorithm SHA256
```

仓库提供 Windows GitHub Actions 检查，运行 Rust fmt / clippy / tests、Release JVM 测试、Lint、打包及签名/对齐检查，并上传 APK、mapping 和报告。CI 采用临时测试签名，产物用于验证；公开发行签名不在 CI 中配置。

纯单测不代表真实平台接口始终可用。发布前还应在设备上验证：解析、清晰度菜单、官方登录、视频保存、DASH 合成、图文保存以及深色模式；不要把锁屏状态下的启动检查称为完整 UI 验收。

## 7. 常见问题

- **找不到 pwsh**：安装 PowerShell 7，并重新打开终端；Windows PowerShell 5.1 不满足此项目要求。
- **找不到 SDK / NDK**：检查当前终端环境变量和安装目录；仅 `local.properties` 不足以让 Rust 脚本定位 SDK，仍应设置 `ANDROID_HOME` 或 `ANDROID_NDK_HOME`。
- **Rust target 未安装**：运行对应的 `rustup target add --toolchain 1.100.1 ...`。
- **主机 linker 错误**：检查 Windows GNU 所需 GCC，或为 MSVC Rust 配置 C++ Build Tools。Android 链接器由 NDK 提供，与主机 JNI 的链接器不同。
- **下载依赖失败**：先联网构建；`.cargo/config.toml` 当前使用 rsproxy 稀疏镜像。镜像不可用时，可在自己的工作副本取消 `[source.crates-io] replace-with`，改用 crates.io；不要提交代理密码或访问令牌。
- **INSTALL_FAILED_UPDATE_INCOMPATIBLE**：已安装应用与新包签名不同。优先使用原签名；卸载会删除应用私有数据，请先处理需要保留的记录。
- **APK 只有 ARM64 / Lint 提示 ChromeOS x86_64**：这是默认小体积交付选择；需要模拟器或其他设备时显式选 ABI。
- **清理失败、文件被占用**：停止当前项目自己的 Gradle 构建后执行 `.\gradlew.bat --stop`，再 `.\gradlew.bat :app:clean`，不要强制结束其他项目进程。


0.14.33 最终全局默认样式产物：outputs/miuix-global-defaults-v01433-20261218-085308/VideoParser-v0.14.33-arm64.apk。Release 构建、130 项测试、Lint（0 errors / 31 warnings）、v2 签名、前版证书一致性和 16 KiB ZIP 对齐通过；APK 3705814 bytes，SHA-256：10A3C25FF0768654A4587FBD2E0404B671F40F1A4FD90C98710ED2CF281B2264。完整证据见同目录 verification.md；未做真机目视验收。早先 miuix-native-defaults 目录是局部恢复中间构建，请使用本次全局版本。


### 0.14.34 NexioUI / SoftGlass 最终本地构建

Release构建通过；130 JVM/JNI测试和9作者主页Node测试通过，Lint0 errors / 23 warnings；v2签名、与0.14.33证书一致性及16KiB ZIP对齐通过。APK 3,903,218 bytes，SHA-256 `EBD6525A5723D269100961A7F980B405A1371A6B92A7FE1283EEFAE708864AC7`。交付：`outputs/pexiov-nexio-v01434-20261218-093412/VideoParser-v0.14.34-arm64.apk`，完整证据见同目录 verification.md。14个原图片资源哈希一致，Rust JNI二进制与0.14.33一致。未安装手机，未真机视觉或交互验收。

### 0.14.35 紧凑排版与封面内标题

全应用主题字号在 NexioUI 默认样式基础上缩小约 8%，保留系统字体缩放；常用按钮通过共享 NexioUI 包装使用 40dp 最小高度及较小内容留白，不修改系统 Density。首页、账号、详情与作者列表间距收紧。作者双列封面的类型与两行标题恢复到图片底部渐变层，保留圆角、勾选和详情入口。

Release 构建通过；130 项 JVM/JNI 测试、9 项作者主页脚本测试通过；Lint 0 errors / 23 warnings。APK v2 签名、与 0.14.34 的证书一致性、16 KiB ZIP 及 ELF LOAD 对齐通过；14 个图片资源和 2 个原生库未变。未安装手机或进行真机视觉、登录/清晰度交互及在线解析验收。

APK：outputs/compact-pexiov-ui-v01435-20261216-102026/VideoParser-v0.14.35-arm64.apk；3904542 bytes；SHA-256：0DEBABFCD73E783FDF571A28E59FC9081C9A797CDB50FF8311389CFC99801BD1。详细验证见同目录 verification.md。修改前完整正式源码备份：backup/formal-source-before-density-overlay-20261216/formal-source。
