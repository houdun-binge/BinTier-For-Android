# BinTier For Android

把手机接进你自己的虚拟内网：和家里的电脑、公司的服务器处在同一个网段，不需要公网 IP，也不经过第三方中转。

桌面端在 [houdun-binge/bintier](https://github.com/houdun-binge/bintier)，两个项目共用同一套网络配置与 `bin://` 邀请链接，可以互相导入。

## 下载安装

| 渠道 | 下载 |
| --- | --- |
| GitHub | [BinTier-Android-1.0.0.apk](https://github.com/houdun-binge/BinTier-For-Android/releases/download/v1.0.0/BinTier-Android-1.0.0.apk) |
| Gitee | [发布页](https://gitee.com/Ru_Liu/BinTier-For-Android/releases) |

下载后允许「安装未知来源应用」即可安装，装上就能用，不需要电脑配合。arm64，Android 8.0 及以上。

装好之后设置页里有「检查更新」：同时查询 GitHub 与 Gitee 的发布，取版本更高的那条，带安装包的优先，然后直接在应用内下载并拉起系统安装器。

签名指纹 SHA-256：`71da310236e59452d5a9eebe98c9ce62d6ffac7a15cff2bfae59b6dceb8db77e`

> 现阶段没有上架任何应用商店，升级需要手动下载新版本。

## 界面

| | | |
| --- | --- | --- |
| ![引导](docs/screenshots/android-onboarding.png) | ![首页](docs/screenshots/android-home.png) | ![网络](docs/screenshots/android-networks.png) |
| ![新建实例](docs/screenshots/android-new-instance.png) | ![编辑实例](docs/screenshots/android-edit.png) | ![邀请二维码](docs/screenshots/android-qr.png) |
| ![服务](docs/screenshots/android-services.png) | ![服务器](docs/screenshots/android-servers.png) | ![设置](docs/screenshots/android-settings.png) |

## 能做什么

| 功能 | 说明 |
| --- | --- |
| 加入已有网络 | 粘贴 `bin://` 邀请链接、扫码，或点聊天里的链接直接拉起 |
| 扫描二维码 | 应用内扫码（zxing，不依赖 Google 服务）；也可以用系统相机扫 |
| 新建网络 | 先选场景（加入 / 创建 / 连服务器 / 仅代理），只填这个场景需要的字段 |
| 编辑实例 | 字段与桌面端一一对应，含高级设置五组（传输、P2P、性能、网络服务、安全模式）|
| 多网络管理 | 保存多条网络，点按切换；编辑、分享、移除 |
| 连接详情 | 设备与中继服务器分开列出，带延迟、丢包、隧道类型；流量曲线；内核事件 |
| 通知栏常驻 | 实时上下行速率，一键断开，不用回 App |
| 断线重连 | 内核实例消失或系统网络切换时自动重建，带退避重试 |
| 分应用代理 | 选择哪些 App 走内网，其余照常走运营商网络 |
| 服务卡 | 记录内网地址并按类型打开（网页 / RDP / SSH / 共享目录），连上后探测可达性 |
| 服务器地址簿 | 常用中继地址，带可达性与延迟探测 |
| 成员簿 | 记录成员与角色（管理员 / 家人 / 同事 / 访客）|

## 安装

目前是 **debug 包**，需要手动安装：

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

小米 / HyperOS 需要在开发者选项里打开「USB 安装」；被拦时可以用
`adb shell pm install -t /data/local/tmp/app-debug.apk` 绕开部分限制。

正式签名包与 APK 自更新还在路线图上。

## 首次使用

1. 打开 App，看完三屏引导
2. 让已经在网里的人分享：桌面端点「分享」出二维码，或发一条 `bin://` 链接
3. 手机点「扫码加入」扫二维码，或「导入网络」粘贴链接
4. 回到首页点「连接」，首次会弹系统 VPN 授权
5. 连上后首页有实时速率，进详情页能看到设备和中继

## 构建

本地（Windows，工具链按 `build-apk.ps1` 里的默认路径准备）：

```powershell
# 只改 Kotlin/Compose 时
./build-apk.ps1

# 内核有更新、或第一次构建时（交叉编译两个 .so）
./build-apk.ps1 -BuildKernel
```

CI（GitHub Actions，`windows-latest`）：push 到 `master` 会自动拉固定版本的
EasyTier、交叉编译内核、出 APK，产物在工作流的 Artifacts 里。

### 工具链

| 组件 | 说明 |
| --- | --- |
| JDK 21 | Gradle 与 AGP 需要 |
| Android SDK 35 + NDK 27 | `platforms;android-35`、`build-tools;35.0.0`、`ndk;27.2.12479018` |
| Rust + `aarch64-linux-android` 目标 | 编译内核 |
| cargo-ndk | 交叉编译驱动 |
| protoc | protobuf 代码生成 |
| libclang | bindgen 需要 |

### 交叉编译踩过的坑

1. **`kcp-sys` 在 Android 目标下缺 NDK sysroot**，bindgen 连 `<stddef.h>` 都找不到。补丁在
   `patches/kcp-sys-android-sysroot.patch`，脚本会自动应用。
2. **EasyTier 自带 `rust-toolchain.toml`**，会切到它 pin 的版本，那版没有 android 目标。
   构建时用 `RUSTUP_TOOLCHAIN=stable` 顶掉。
3. **配置字段是 `instance_name`，不是 `inst_name`**。写错内核会静默用 `default` 当实例名，
   表现为「内核起来了但一直等不到地址」。
4. **`collectNetworkInfos` 的 JSON 是** `{"map": {实例名: {"my_node_info": {"virtual_ipv4": …}}}}`。
5. **通知权限回调不能调回调用方**，否则权限已授予时会自循环，`startVpn()` 永远执行不到。
6. **编辑页草稿必须是 Compose 状态**，普通 data class 改了不会触发重组，看起来像「点不动」。

## 结构

```
app/src/main/java/dev/bintier/android/
  MainActivity.kt      应用外壳：引导、底部导航、各覆盖层与返回栈
  Screens.kt           首页 / 网络 / 服务 / 服务器 / 设置
  DetailScreen.kt      连接详情：流量曲线、设备与中继、事件
  EditScreen.kt        编辑实例（对齐桌面端字段）
  NewNetworkScreen.kt  新建实例的场景向导
  PerAppScreen.kt      分应用代理
  QrScreen.kt          邀请二维码
  EasyTierVpnService.kt  VpnService、内核生命周期、断线重连、通知、服务探测
  InstanceEditor.kt    TOML 解析与渲染
  Invite.kt            bin:// 链接编解码
  ConfigStore.kt       多网络配置（Keystore 加密）
  Secure.kt            加密与本地数据（服务/成员/地址簿）
  Theme.kt             Google 风格浅色主题
```

内核通过 `easytier-contrib/easytier-android-jni` 提供的 JNI 跑在**本进程内**：
没有独立内核进程，TUN 由 `VpnService` 交出 fd 后交给内核。

## 已知限制

- 只接管组网网段，不做全局代理；需要全局走代理的应用请用有 TUN 的模式
- `QUERY_ALL_PACKAGES` 用于分应用代理列应用，上架 Google Play 需单独申请理由
- 后台存活受厂商省电策略影响，建议在系统设置里把 BinTier 设为「无限制」
- 内核版本随 APK 走，没有桌面端那种「内核中心」
- 代理（SOCKS5）模式只监听 `127.0.0.1`，需要应用自己支持设置代理

## 路线图

- [ ] 正式签名包 + APK 自更新
- [ ] 诊断包导出
- [ ] 开机自连
- [ ] 成员专属邀请与二维码
- [ ] 服务与配置的跨端导出

## 许可

Apache-2.0。内嵌的 EasyTier 内核与其依赖遵循各自上游许可证。
