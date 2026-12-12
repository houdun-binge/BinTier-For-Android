<#
  CI 构建脚本（GitHub Actions windows-latest 上跑）。

  做三件事：按固定版本取 EasyTier 与 kcp-sys、交叉编译两个 .so、出 APK。
  本地开发仍用根目录的 build-apk.ps1（走 D 盘那套工具链）。
#>
param(
    [string]$Task = "assembleDebug",
    [string]$EasyTierRef = "0897615fc55ae654cd5d368cdcf032f7dea8709a",
    [string]$KcpRef = "268533568d734ae89dc89603078da3ca522effe1"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$work = Join-Path $root ".build"
New-Item -ItemType Directory -Force -Path $work | Out-Null

$sdk = $env:ANDROID_SDK_ROOT
if (-not $sdk) { throw "ANDROID_SDK_ROOT 未设置" }

# 固定用 27.2：runner 上可能预装了更新的 NDK，而 CLI 的 30 对这套源码有兼容问题。
# 本地验证过的就是 27.2，CI 保持一致。
$pinnedNdk = Join-Path $sdk "ndk\27.2.12479018"
$ndk = if (Test-Path $pinnedNdk) {
    $pinnedNdk
} else {
    (Get-ChildItem (Join-Path $sdk "ndk") -Directory | Sort-Object Name | Select-Object -Last 1).FullName
}
$env:ANDROID_HOME = $sdk
$env:ANDROID_NDK_HOME = $ndk
Write-Host "NDK: $ndk"

if (Test-Path "C:\Program Files\LLVM\bin\libclang.dll") {
    $env:LIBCLANG_PATH = "C:\Program Files\LLVM\bin"
} else {
    Write-Warning "没找到 libclang.dll，bindgen 可能失败"
}

# protoc：choco 装完不一定进了当前 PATH，找不到就自己下
if (-not (Get-Command protoc -ErrorAction SilentlyContinue)) {
    $protocDir = Join-Path $work "protoc"
    if (-not (Test-Path (Join-Path $protocDir "bin\protoc.exe"))) {
        Write-Host "==> 下载 protoc"
        $zip = Join-Path $work "protoc.zip"
        Invoke-WebRequest "https://github.com/protocolbuffers/protobuf/releases/download/v29.3/protoc-29.3-win64.zip" -OutFile $zip
        Expand-Archive $zip -DestinationPath $protocDir -Force
    }
    $env:PROTOC = Join-Path $protocDir "bin\protoc.exe"
    $env:PATH = (Join-Path $protocDir "bin") + ";" + $env:PATH
}

function Fetch-Repo([string]$url, [string]$dir, [string]$sha) {
    if (Test-Path (Join-Path $dir ".git")) { return }
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    Push-Location $dir
    git init -q
    git remote add origin $url
    git fetch -q --depth 1 origin $sha
    git checkout -q FETCH_HEAD
    # kcp-sys 的 kcp/ 是子模块；只用 fetch+checkout 不会带下来，编译时找不到 ikcp.c
    if (Test-Path (Join-Path $dir ".gitmodules")) {
        git submodule update -q --init --recursive --depth 1
    }
    Pop-Location
    Write-Host "fetched $url @ $sha"
}

$et = Join-Path $work "easytier"
$kcp = Join-Path $work "kcp-sys"
Fetch-Repo "https://github.com/EasyTier/EasyTier.git" $et $EasyTierRef
Fetch-Repo "https://github.com/EasyTier/kcp-sys.git" $kcp $KcpRef

# EasyTier 自带 rust-toolchain.toml，会切到它 pin 的版本；那个版本没有 android 目标。
# 用环境变量顶掉，并明确装一次目标，避免 rustup 各版本行为差异。
$env:RUSTUP_TOOLCHAIN = "stable"
rustup target add aarch64-linux-android

if (-not (Select-String -Path (Join-Path $kcp "build.rs") -Pattern "ANDROID_NDK_HOME" -Quiet)) {
    Write-Host "==> 应用 kcp-sys 的 Android sysroot 补丁"
    git -C $kcp apply (Join-Path $root "patches\kcp-sys-android-sysroot.patch")
}

$etToml = Join-Path $et "Cargo.toml"
if (-not (Select-String -Path $etToml -Pattern "kcp-sys-patched" -Quiet)) {
    $path = ($kcp -replace "\\", "/")
    Add-Content -Path $etToml -Value "`n[patch.`"https://github.com/EasyTier/kcp-sys.git`"]`nkcp-sys = { path = `"$path`" }`n"
}

Push-Location $et
Write-Host "==> 交叉编译 easytier-ffi"
cargo ndk -t arm64-v8a build --release -p easytier-ffi
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "easytier-ffi 编译失败" }
Write-Host "==> 交叉编译 easytier-android-jni"
cargo ndk -t arm64-v8a build --release -p easytier-android-jni
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "easytier-android-jni 编译失败" }
Pop-Location

$abi = Join-Path $root "app\src\main\jniLibs\arm64-v8a"
New-Item -ItemType Directory -Force -Path $abi | Out-Null
Copy-Item (Join-Path $et "target\aarch64-linux-android\release\libeasytier_android_jni.so") $abi -Force
Copy-Item (Join-Path $et "target\aarch64-linux-android\release\libeasytier_ffi.so") $abi -Force

Push-Location $root
& ./gradlew.bat $Task --no-daemon
if ($LASTEXITCODE -ne 0) { throw "gradle $Task 失败" }
Pop-Location
