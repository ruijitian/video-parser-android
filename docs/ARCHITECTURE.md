# 架构说明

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
Miuix 展示结果和清晰度选项
           ↓ 用户主动保存
Kotlin 下载 / DASH 合成 / Android 媒体库 / 本地历史
```

本应用没有自建后端，不是全 Rust APK。Android 系统和 UI 代码保留 Kotlin，计算与结构解析通过 JNI 调用 Rust。

## 目录

| 目录 | 职责 |
| --- | --- |
| `app/src/main/java/.../MainActivity.kt` | Miuix UI、系统主题、交互和官方登录 WebView |
| `app/src/main/java/.../parser/` | HTTP、重定向、重试、解析编排与播放流探测 |
| `app/src/main/java/.../core/RustCore.kt` | JNI 加载、版本检查与 JSON DTO 桥接 |
| `app/src/main/java/.../download/` | 媒体下载、进度、历史、媒体库及合成 |
| `app/src/main/java/.../auth/` | B 站会话清洗、验证与 Keystore 加密 |
| `native-core/src/links.rs` | 分享文本识别、平台和媒体 URL 约束 |
| `native-core/src/douyin.rs` | H5 / JSON、原图、候选及清晰度合并 |
| `native-core/src/bilibili.rs` | B 站 view / play / DASH 数据转换 |
| `native-core/src/pixiv.rs` | Pixiv 插画原图筛选、小说正文格式转换与内容访问状态处理 |
| `native-core/src/mp4.rs` | 有界 MP4 box 扫描与宽高识别 |
| `native-core/src/lib.rs` | 操作分发与两个 JNI 入口 |
| `scripts/build-rust.ps1` | Windows 主机与 Android ABI 编译 |
| `app/src/test/`、`native-core/tests/` | JVM/JNI 和 Rust 契约回归 |

## JNI 契约

Rust 输出 JSON，Kotlin 通过 Gson 转换为 DTO；MP4 检查返回定长整数数组。应用版本 0.13.0，核心桥接协议版本 0.13.0；二者不要求一起升级，但修改桥接契约时必须同步版本检查、DTO 和测试。

R8 必须保留 JNI 类与方法名，以及反射序列化需要的 DTO 字段和构造器。相关规则位于 `app/proguard-rules.pro`。只运行 Debug 测试不能覆盖 Release 混淆风险。

## 性能与边界

- 抖音成功解析缓存采用 60 秒 TTL 和最多 32 条 LRU。
- B 站复用单次 DASH 响应的实际视频轨道，只补请求缺失档位。
- X 先访问官方 syndication 接口，公开媒体不可用时回退 FxTwitter；每源最多两次请求、单次 12 秒、禁重定向和 Cookie，使用 no-cache 重新验证缓存；回退源短暂返回 404 / 无媒体时在本次解析内重试一次。Rust 的 `native-core/src/x.rs` 校验返回帖子编号，隔离被引用帖媒体；按每段视频分别合并同尺寸镜像，拒绝把 HLS 清单作为 MP4。图片下载使用原图，界面预览使用 medium 尺寸。
- Pixiv 通过官方 AJAX 元数据与插画页接口读取单个作品；受限小说没有正文时返回登录要求，不访问未授权内容。只将白名单 Pixiv 会话 Cookie 发给官方 API；插画图像 URL 必须为 HTTPS `i.pximg.net`。小说格式转换在 Rust 完成，文档由 Android 保存为 UTF-8 TXT。
- 播放流探测限制候选、并发、读取段数与字节数，按 MP4 box 跳过大媒体区块。
- Rust 对文本输入大小、JSON 嵌套和脚本扫描设限，避免损坏页面的重复扫描。
- 下载复用 OkHttp 客户端，64 KiB 缓冲、取消检查和约 100 ms 进度节流；合成复用两轨缓冲。
- 默认只编译 ARM64，Rust 保留 opt-level 3、thin LTO；Release 使用 R8 和资源裁剪。

平台响应时间、CDN、网络和文件大小仍决定下载耗时。以上实现不构成固定加速倍数承诺。

## 验证范围

初始公开基线已有 64 项 JVM/JNI 测试、8 项 Rust 测试和 Release Lint / 构建验证记录。真实网络验证曾覆盖抖音多清晰度、图文与 B 站视频轨道下载；单次视频轨道下载不等同于 DASH 合成保存，JNI 设备检查也不等同于完整 UI 验收。后续验证以各次构建结果为准。

0.12.0 本地验证通过 74 项 Release JVM/JNI 测试、15 项 Rust 测试及 Lint / 构建；额外两项真实 X 链接测试完成 3 档 MP4 和 3 张原图完整下载。实际混淆 Release APK 的 X JNI / DTO 检查通过；设备处于锁屏状态，未进行界面点击和媒体库保存验收。复测曾观察到 FxTwitter 对同一公开帖子间歇返回 404，有限重试与缓存重新验证不能保证外部服务始终可用。

0.13.0 的 81 项 Release JVM/JNI 测试、20 项 Rust 测试、Lint 和 ARM64 Release 构建通过；Lint 为 0 errors / 13 warnings，APK 验签与 16 KiB 对齐检查通过。真实 Pixiv 插画接口返回 1 页 1440×1080 原图元数据。用户提供的年龄受限小说只验证无正文时提示登录；未获取或保存受限正文。Pixiv 登录及完整设备 UI 未在本轮实机验收，详细范围见版本交付目录的 `verification.md`。
