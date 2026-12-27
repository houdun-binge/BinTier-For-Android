# Building and Releases

## Toolchain

The project builds on Windows with the toolchain below. The helper script defaults to a portable setup on the `D:` drive; every path can be overridden with an environment variable.

| Component | Version / path |
| --- | --- |
| JDK | 21 (`BINTIER_JDK`, default `D:\dev\jdk21`) |
| Android SDK | `platforms;android-35`, `build-tools;35.0.0` (`BINTIER_SDK`, default `D:\dev\android-sdk`) |
| NDK | `27.2.12479018` |
| Gradle | 8.9 (`BINTIER_GRADLE`, default `D:\dev\gradle-8.9`) |
| Android Gradle Plugin | 8.7.3 |
| Kotlin / Compose compiler | 2.0.21 |
| Compose BOM | 2024.10.01 |
| Rust | stable + `aarch64-linux-android` target |
| Kernel helpers | `cargo-ndk`, `protoc`, `libclang` |
| EasyTier source | `BINTIER_EASYTIER`, default `D:\dev\easytier` |

On Windows without MSVC, the local script uses the GNU Rust toolchain (`stable-x86_64-pc-windows-gnu`) and a patched `kcp-sys` checkout at `D:\dev\kcp-sys-patched`.

## Local builds

```powershell
# Kotlin/Compose changes only
./build-apk.ps1

# First build, or after updating the kernel: cross-compile both .so files, then package
./build-apk.ps1 -BuildKernel

# Signed release build (requires keystore.properties)
./build-apk.ps1 -Release
```

Outputs:

| Task | Path |
| --- | --- |
| Debug | `app/build/outputs/apk/debug/app-debug.apk` |
| Release, signing configured | `app/build/outputs/apk/release/app-release.apk` |
| Release, no signing config | `app/build/outputs/apk/release/app-release-unsigned.apk` |

The script sets `JAVA_HOME`, `ANDROID_HOME`, `ANDROID_NDK_HOME`, `GRADLE_USER_HOME`, `PROTOC`, `LIBCLANG_PATH` and `RUSTUP_TOOLCHAIN` for the build process.

## Kernel cross-compilation

With `-BuildKernel`, the script:

1. Applies `patches/kcp-sys-android-sysroot.patch` to the local `kcp-sys` checkout if it is not already applied.
2. Adds a `[patch]` entry for `kcp-sys` into EasyTier's `Cargo.toml`, pointing at the patched local checkout.
3. Runs `cargo ndk -t arm64-v8a build --release -p easytier-ffi`.
4. Runs `cargo ndk -t arm64-v8a build --release -p easytier-android-jni`.
5. Copies `libeasytier_android_jni.so` and `libeasytier_ffi.so` into `app/src/main/jniLibs/arm64-v8a/`.

The `.so` files are not committed; they are generated artifacts.

### Pitfalls we hit

1. `kcp-sys` lacks the NDK sysroot for Android, so bindgen cannot find `<stddef.h>`. The patch supplies it.
2. EasyTier's `rust-toolchain.toml` pins a toolchain without Android targets; override it with `RUSTUP_TOOLCHAIN=stable`.
3. Pin the NDK (27.2). CI runners may preinstall a newer one that breaks this source tree.
4. The instance name field is `instance_name`; a typo silently becomes `default`, which shows up as “kernel started but no address”.
5. `collectNetworkInfos` nests data under `map` → instance name → `my_node_info`.
6. The notification-permission callback must not call its caller, or an already-granted permission loops forever.
7. Editor drafts must be Compose state, not a plain data class, or the UI stops recomposing.

## CI

`.github/workflows/ci.yml` runs on `windows-latest` for pushes to `master`, pull requests and manual dispatch:

1. Checkout, install Temurin JDK 21.
2. Install SDK packages (`android-35`, `build-tools;35.0.0`, NDK `27.2.12479018`) with the runner's `sdkmanager` (not the removed `tools` package).
3. Install the Rust stable toolchain with the `aarch64-linux-android` target, cache cargo, install `cargo-ndk` and `protoc`.
4. Run `scripts/ci-build.ps1 -Task assembleDebug`: fetch pinned EasyTier/kcp-sys commits, apply the patch, cross-compile both libraries, run Gradle.
5. Upload `app/build/outputs/apk/debug/app-debug.apk` as the `BinTier-Android-debug` artifact.

Pinned upstream revisions live in `scripts/ci-build.ps1` (`EasyTierRef`, `KcpRef`). Update them together when bumping the kernel.

## Signing

Signing configuration is read from `keystore.properties` at the repository root (template: `keystore.properties.example`):

```properties
storeFile=D:/path/to/bintier-android.keystore
storePassword=…
keyAlias=bintier
keyPassword=…
```

When the file exists, Gradle creates a `release` signing config and signs `assembleRelease`; otherwise the release APK is unsigned. `keystore.properties`, `*.jks` and `*.keystore` are gitignored and must never be committed.

Keep an offline backup of the keystore and its passwords. Losing them means existing users cannot update in place — they would have to uninstall and lose local configurations.

Current release certificate SHA-256:

```
6e23dc301e275774e419e506ccee6910fba1dd68ff81254b96786e64db32ac60
```

## Versioning

Set both values in `app/build.gradle.kts`:

- `versionCode` — currently `5` for 1.0.3; must increase for every published release.
- `versionName` — currently `1.0.3`.

The in-app updater compares numeric version segments, so a new release must have a higher `versionName` through the update check.

## Release checklist

1. Bump `versionCode` and `versionName`.
2. Confirm `keystore.properties` points at the release keystore.
3. Build: `./build-apk.ps1 -Release`.
4. Install and smoke-test the signed APK on a device (connect, disconnect, import, update screen).
5. Copy the APK to `dist/BinTier-Android-<version>.apk` (the `dist/*.apk` exception is tracked in git).
6. Record the SHA-256: `Get-FileHash -Algorithm SHA256 dist\BinTier-Android-<version>.apk`.
7. Commit, create an annotated tag `v<version>` and push the commit and tag to both remotes (the `origin` remote has two push URLs: Gitee and GitHub).
8. Publish the release and upload the APK to both GitHub and Gitee. Put the SHA-256 and the main changes in the release notes.
9. Verify both `releases/latest` endpoints and download the asset once from each channel.

If a tag must be moved (for example, replacing an asset with a rebuilt APK under the same version), force-update the annotated tag and push it explicitly:

```powershell
git tag -f -a v1.0.3 -m "v1.0.3"
git push --force origin refs/tags/v1.0.3
```

> Same-version replacement does not notify existing users: the app only prompts when the release version is higher than the installed one. To reach users who already installed the current version, publish a new version (for example 1.0.4).

## In-app update channels

`UpdateChecker` queries, with 6-second connect/read timeouts:

| Channel | API |
| --- | --- |
| Gitee | `https://gitee.com/api/v5/repos/Ru_Liu/BinTier-For-Android/releases/latest` |
| GitHub | `https://api.github.com/repos/houdun-binge/BinTier-For-Android/releases/latest` |

Both are queried independently; the results are sorted with “has an APK” first, then by numeric version descending. The update screen takes the first result, compares it with the installed version and offers download + install when it is newer. If the chosen release has no APK, the screen opens the release page instead.

Downloads go to `cache/updates/`, are size-checked, and are SHA-256-verified when the channel exposes a digest (GitHub does, Gitee does not). Installation is delegated to the system installer through a `FileProvider` URI.

## Icons

Launcher icons are generated from a square source image; the current artwork came from a 1024×1024 image. Current resources:

- `mipmap-{mdpi..xxxhdpi}/ic_launcher.png`, `ic_launcher_round.png`, `ic_launcher_foreground.png`
- `mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml` referencing `@drawable/ic_launcher_bg` and the foreground mipmap
- `drawable/ic_launcher_bg.xml` — a gradient from `#1F48BE` to `#235ADB` at 315°

`scripts/make-icons.ps1 -Source <path.png>` regenerates the density PNGs (92% fill for legacy icons, 62% safe area for adaptive foregrounds). It writes a flat-color adaptive background by default; the shipped gradient is maintained in `drawable/ic_launcher_bg.xml`.

## Publishing the wiki

`scripts/sync-wiki.ps1` copies Markdown pages and images into local clones of the GitHub and Gitee wiki repositories:

```powershell
./scripts/sync-wiki.ps1 -Source D:\WorkCode\BinTierForAndroid\wiki-en
```

- Pages live in `wiki-en/*.md`; `Home.md` is the English landing page and serves as the GitHub wiki home. Images live in `wiki-en/images/` (English copies of `docs/screenshots/`; the Gitee output rewrites image URLs to the main repository's raw `docs/screenshots/` files). Simplified Chinese screenshots live in `docs/screenshots/zh-CN/` and are referenced by `README.zh-CN.md`.
- The Simplified Chinese pages live alongside the English pages; their landing page is `首页.md`.
- The sync script maps `Home.md` to `首页.md` for Gitee, so publishing there requires preserving the Chinese home first. The GitHub wiki uses the English home as the default landing page.
- The wiki repositories must already exist locally and be configured as parameters `-GithubWiki` / `-GiteeWiki`.

## Dependencies

Runtime: AndroidX Core/Activity/AppCompat, Jetpack Compose (BOM 2024.10.01), Material3, extended Material icons, ZXing core and zxing-android-embedded. The kernel is built from EasyTier and loaded as two native libraries. See [THIRD-PARTY-NOTICES](https://github.com/houdun-binge/BinTier-For-Android/blob/master/THIRD-PARTY-NOTICES.md) for licenses.
