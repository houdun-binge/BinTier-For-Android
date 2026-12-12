# 第三方组件声明

BinTier For Android 本体以 Apache-2.0 发布（见 [LICENSE](LICENSE)）。分发包中包含以下第三方组件，各自遵循其上游许可证。

## 运行时分发

| 组件 | 用途 | 许可证 |
| --- | --- | --- |
| [EasyTier](https://github.com/EasyTier/EasyTier) | 组网内核（`libeasytier_android_jni.so` / `libeasytier_ffi.so`，进程内运行） | Apache-2.0 |
| [ZXing](https://github.com/zxing/zxing) | 二维码生成与扫描 | Apache-2.0 |
| [zxing-android-embedded](https://github.com/journeyapps/zxing-android-embedded) | 扫码界面 | Apache-2.0 |
| [AndroidX / Jetpack Compose](https://developer.android.com/jetpack) | UI 与基础库 | Apache-2.0 |
| [Kotlin](https://kotlinlang.org/) | 语言运行时 | Apache-2.0 |

## 构建期

| 组件 | 用途 | 许可证 |
| --- | --- | --- |
| Android Gradle Plugin | 构建 | Apache-2.0 |
| Gradle | 构建 | Apache-2.0 |
| Rust 工具链与 crate 依赖 | 编译内核 | MIT / Apache-2.0 双许可（逐 crate 见 `Cargo.lock`） |

## 说明

- 内核由本仓库的 CI 从 EasyTier 源码交叉编译，编译时应用了一个本地补丁（`patches/kcp-sys-android-sysroot.patch`），补丁内容与原因见 [构建与发布](https://github.com/houdun-binge/BinTier-For-Android/wiki/构建与发布)。
- 桌面端 BinTier 的第三方组件声明见 [bintier/THIRD-PARTY-NOTICES.md](https://github.com/houdun-binge/bintier/blob/master/THIRD-PARTY-NOTICES.md)。