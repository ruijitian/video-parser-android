# 编译指南

当前应用为 **0.13.13 / versionCode 42**，Rust 核心协议为 **0.13.13**。X、抖音及 Pixiv 适配使用项目现有 Rust / OkHttp / Gson 依赖，无需安装额外解析服务或配置解析账号；Pixiv 登录由应用内官方 WebView 处理，并由用户明确确认后才提交会话。运行时的 X 第三方公开元数据回退见 [隐私说明](PRIVACY.md)。

## 1. 已验证环境

| 工具 | 版本 / 要求 |
| --- | --- |
| 操作系统 | Windows x64 |
| Shell | PowerShell 7+，命令名 `pwsh` |
| JDK | 21 |
| Gradle | Wrapper 9.5.1 |
| Android Gradle Plugin | 8.13.2 |
| Kotlin / Compose 插件 | 2.2.0 |
| Android SDK | Platform 35，Build Tools 35.0.0 |
| Android NDK | r30，SDK 组件版本 `30.0.16248370` |
| Rust | 1.100.1，Windows GNU 主机工具链已验证 |
| 默认 Android ABI | `arm64-v8a` / `aarch64-linux-android` |

应用最低 Android 8.0（API 26），compileSdk 35、targetSdk 34。脚本调用 Windows NDK 的 `.cmd` 链接器，主机测试加载 `.dll`，因此目前不要直接在 Linux / macOS 上运行整套 Gradle 构建。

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
& $sdkmanager 'platform-tools' 'platforms;android-35' 'build-tools;35.0.0' 'ndk;30.0.16248370'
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

### 0.13.13 已验证版本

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
