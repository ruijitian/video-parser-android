param(
    [ValidateSet('Host', 'Android')][string]$Mode = 'Android',
    [string]$Abis = 'arm64-v8a',
    [Parameter(Mandatory = $true)][string]$OutputDir
)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$OutputEncoding = [System.Text.Encoding]::UTF8
$root = Split-Path $PSScriptRoot
if ($env:CARGO_HOME) {
    $env:Path = (Join-Path $env:CARGO_HOME 'bin') + ';' + $env:Path
}
if (!(Get-Command cargo -ErrorAction SilentlyContinue)) {
    throw '请先安装 Rust，并将 cargo 加入 PATH；自定义安装可设置 CARGO_HOME 和 RUSTUP_HOME'
}
$env:CARGO_TARGET_DIR = Join-Path $root 'app/build/rust-target'
$manifest = Join-Path $root 'native-core/Cargo.toml'
$OutputDir = [IO.Path]::GetFullPath($OutputDir)
# Resolve rust-toolchain.toml from the crate, rather than the caller directory.
Set-Location (Split-Path $manifest)
New-Item -ItemType Directory -Path $OutputDir -Force | Out-Null
if ($Mode -eq 'Host') {
    & cargo build --locked --release --manifest-path $manifest
    if ($LASTEXITCODE -ne 0) { throw 'Rust 主机库构建失败' }
    Copy-Item (Join-Path $env:CARGO_TARGET_DIR 'release/videoparser_core.dll') $OutputDir -Force
    exit 0
}
$ndk = $env:ANDROID_NDK_HOME
if (!$ndk) {
    $sdk = $env:ANDROID_HOME
    if (!$sdk) { $sdk = $env:ANDROID_SDK_ROOT }
    if ($sdk) { $ndk = Join-Path $sdk 'ndk/30.0.16248370' }
}
if (!$ndk) { throw '请设置 ANDROID_NDK_HOME，或在 ANDROID_HOME 下安装 NDK 30.0.16248370' }
$bin = Join-Path $ndk 'toolchains/llvm/prebuilt/windows-x86_64/bin'
if (!(Test-Path $bin)) { throw '请设置 ANDROID_NDK_HOME 为 Android NDK 路径' }
$targets = @(
    @('aarch64-linux-android', 'arm64-v8a', 'aarch64-linux-android26-clang.cmd'),
    @('armv7-linux-androideabi', 'armeabi-v7a', 'armv7a-linux-androideabi26-clang.cmd'),
    @('x86_64-linux-android', 'x86_64', 'x86_64-linux-android26-clang.cmd'),
    @('i686-linux-android', 'x86', 'i686-linux-android26-clang.cmd')
)
$selectedAbis = @($Abis.Split(',') | ForEach-Object { $_.Trim() } | Select-Object -Unique)
if (!$selectedAbis.Count -or @($selectedAbis | Where-Object { $_ -notin @('arm64-v8a', 'armeabi-v7a', 'x86_64', 'x86') }).Count) {
    throw '不支持的 Android ABI'
}
foreach ($spec in $targets) {
    $target, $abi, $linker = $spec
    if ($abi -notin $selectedAbis) { continue }
    $key = $target.ToUpperInvariant().Replace('-', '_')
    [Environment]::SetEnvironmentVariable(('CARGO_TARGET_' + $key + '_LINKER'), (Join-Path $bin $linker), 'Process')
    [Environment]::SetEnvironmentVariable(('CARGO_TARGET_' + $key + '_RUSTFLAGS'), '-C link-arg=-Wl,-z,max-page-size=16384', 'Process')
    & cargo build --locked --release --manifest-path $manifest --target $target
    if ($LASTEXITCODE -ne 0) { throw ('Rust Android 库构建失败：' + $abi) }
    $abiDir = Join-Path $OutputDir $abi
    New-Item -ItemType Directory -Path $abiDir -Force | Out-Null
    Copy-Item (Join-Path $env:CARGO_TARGET_DIR ($target + '/release/libvideoparser_core.so')) $abiDir -Force
}
