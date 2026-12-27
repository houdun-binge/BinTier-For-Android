# AGENTS.md — BinTier For Android 交接与开发指南

> 面向接手开发的 AI/工程师。先读完本文件，再按需读 `README.md`、`README.zh-CN.md` 和 `wiki-en/`。
> 最后更新：2026-12-27，当前发布版本 **v1.0.2**（versionCode 4）。

## 1. 项目是什么

BinTier For Android 是 [BinTier](https://github.com/houdun-binge/bintier) 桌面端的 Android 客户端：把手机接入用户自己的 EasyTier 虚拟内网。
Compose UI → `VpnService`（建 TUN、交出 fd）→ JNI → EasyTier 内核（同进程运行，arm64-v8a）。

- 包名 / namespace：`dev.bintier.android`
- 源码目录：`app/src/main/java/dev/bintier/android/`（全部 UI + 业务，约 33 个 Kotlin 文件）
- 原生资源：`app/src/main/jniLibs/arm64-v8a/libeasytier_android_jni.so`、`libeasytier_ffi.so`（被 gitignore，本地构建依赖 `build-apk.ps1 -BuildKernel` 生成）
- 架构标签：Kotlin 2.0.21 · Compose BOM 2024.10.01 · Material3 · AGP 8.7.3 · Gradle 8.9 · minSdk 26 / targetSdk 35 · arm64 only
- 关键依赖：`navigation-compose 2.8.5`（typed routes + kotlinx.serialization 1.7.3）、`lifecycle-*-compose 2.8.7`、ZXing（扫码）、`appcompat`（zxing 依赖）

## 2. 不可违反的约定（最高优先级）

1. **回复用户用简体中文**；Git commit 标题用英文，正文可中文。
2. **保留底部导航栏**：用户明确拒绝过侧边栏 / NavigationRail。大屏也只限制内容宽度，不换导航形态。
3. **每次推送必须同时推 Gitee 与 GitHub**：`origin` 配置了两个 push URL，`git push origin master` 会同时推两边；只推通一边要主动告知用户。
4. **绝不提交密钥**：`keystore.properties`、`*.jks`、`*.keystore`、`local.properties` 均被 gitignore；release keystore 在 `D:\dev\signing\bintier-android-release.jks`。不要把任何 token、密码写进仓库或提交。
5. **未经用户明确要求不要发版 / 改版本号 / 建 tag / 改远端历史**。发版流程见第 8 节。
6. **不要卸载真机上的 `dev.bintier.android`**：机器上装着正式包（含用户本地配置）。调试共存用临时 `applicationIdSuffix = ".uitest"`，验收后必须还原。
7. 外部动作（发 Release、强推、删除分支/标签）先确认；改完代码必须跑构建 + 单测 + lint 并如实报告结果。

## 3. 本机工具链与常用命令

本机工具链在 D 盘，`build-apk.ps1` 默认路径可用环境变量覆盖：

| 组件 | 路径 / 版本 |
| --- | --- |
| JDK | `D:\dev\jdk21` |
| Android SDK | `D:\dev\android-sdk`（platforms android-35、build-tools 35.0.0、NDK 27.2.12479018） |
| Gradle | `D:\dev\gradle-8.9\bin\gradle.bat`，`GRADLE_USER_HOME=D:\dev\gradle-home` |
| adb | `D:\dev\android-sdk\platform-tools\adb.exe` |
| EasyTier 源码 | `D:\dev\easytier`（仅重建内核时需要） |
| 真机 | Redmi 2509FPN0BC，序列号 `4a0b1f47`（MIUI/HyperOS） |

```powershell
# 日常调试包 / 签名 release 包
./build-apk.ps1                # -> app/build/outputs/apk/debug/app-debug.apk
./build-apk.ps1 -Release       # -> app/build/outputs/apk/release/app-release.apk（脚本里打印的 unsigned 路径是错的）
./build-apk.ps1 -BuildKernel   # 改内核或首次：先交叉编译两个 .so
```

Git Bash 直接跑 Gradle（本会话验证过的写法）：

```bash
export JAVA_HOME=D:/dev/jdk21 GRADLE_USER_HOME=D:/dev/gradle-home ANDROID_HOME=D:/dev/android-sdk
D:/dev/gradle-8.9/bin/gradle.bat -p . :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --console=plain
```

- 单测：`app/src/test/java/dev/bintier/android/`（当前 42 个 JVM 单测，含 TOML、应用内语言规范化、远程桌面地址/脚本/虚拟局域网范围校验与本机共享协议/门控校验）。
- `:app:lintDebug` 目前通过；只剩既有警告类别（IconDuplicates / IconLauncherShape / ModifierParameter 等），不要引入新的 lint error。
- 中英文资源一致性可写脚本校验（`values/strings*.xml` vs `values-en/strings*.xml` 的 key、string/plurals 类型、`%1$s` 占位符、plurals quantity 必须一致）。当前两边各 **485** 个 key。

## 4. 代码地图与数据流

### 入口与导航
- `MainActivity.kt`：单 Activity、`singleTop`、edge-to-edge；创建 `MainViewModel` 后 `collectAsStateWithLifecycle`；`SharedTransitionLayout` 包 `NavHost`；`Scaffold` 的 `bottomBar` 只在 `ShellRoute` 显示；处理深链、邀请确认弹窗、引导页、Snackbar 队列、debug 意图、`onSaveInstanceState` 恢复 tab 与 `consumedKey`。
- `Routes.kt`：`@Serializable` typed routes：`ShellRoute`、`DetailRoute`、`PerAppRoute`、`NewNetworkRoute`、`EditRoute(id)`、`ShareQrRoute(netId)`、`UpdateRoute`、`RemoteDesktopRoute`、`RemoteDesktopViewerRoute`、`RemoteDesktopHostRoute`；`LocalNavController`；`navigatePage()` 统一 `launchSingleTop = true`。
- 底部五个 Tab（`Tab` enum 定义在 `MainActivity.kt`，label 为 `@StringRes`）：Home / Networks / Services / Servers / Settings。Tab 是壳层状态；其余页面是 NavHost 目的地。
- 深链：
  - 邀请：`bin://`、`bineasytier://` → 只进确认弹窗，确认后才写入。
  - 应用内：`bintier://detail`、`bintier://settings`（与邀请 scheme 分开）。
  - 去重：`consumedKey = linkKey(raw/uri)`（SHA-256），在 `onCreate` 从 `savedInstanceState` 恢复；邀请确认/取消与深链处理都会写入；`onNewIntent` 收到带 data 的新 Intent 时清空 `consumedKey`（视为新的用户动作）。
  - `bintier://settings` 会清空 `pendingRoute`，避免引导结束后的排队详情页覆盖设置页。

### 状态层（重要）
- `EtState.kt`：进程级可变状态（Compose `mutableStateOf`）。**VpnService 写运行态（state/detail/nodes/events/rates/history/networkName/virtualCidr），ViewModel 写业务数据**（networks/services/servers/members/perApp/theme/logsExpanded/pendingImport/tab）。还有 `remoteDesktopSession`、`screenShare`（口令只在内存）、`notices` 队列（Snackbar 串行消费，带 action 的撤销提示不丢）和 `logs`。`virtualCidr` 是当前 TUN 的 `ip/prefix`（未连接或 SOCKS5 代理模式为空串），派生 `lanScope`（`RemoteLanScope?`）是远程桌面查看端/被控端唯一的“同一虚拟局域网”判定来源。
- `UiState.kt`：`AppUiState`（tab、themeMode、networks、selectedId、networkName、services、servers、members、perAppMode、allowedApps、logsExpanded、serverStatus、serverProbing、remoteDesktopPrefs/Session、screenShare、派生 `hasConfig`）与 `ConnectionUiState`（state、detail、nodes、events、rxRate/txRate、rxHistory/txHistory、serviceStatus、logs、virtualCidr）。
- `MainViewModel.kt`：`AndroidViewModel`；`init { refreshFromStores() }` 必须在 `appState`/`connection` 初始化之前；两个 `snapshotFlow { snapshot }.stateIn(viewModelScope, SharingStarted.Eagerly, snapshot)`；另一个 `init` 收集 `connection`，当连接不是 `Connected` 或 `virtualCidr` 为空时自动 `stopScreenShare()` 并 `closeRemoteDesktop()`。动作：`importInvite`、`selectNetwork`、`removeNetwork`、`add/removeMember`、`add/removeService`、`add/removeServer`、`copyServer`、`setPerApp`、`setTab`、`setTheme`、`setLogsExpanded`、`startServerProbing`/`stopServerProbing`/`restartProbingIfActive`（20s 循环，`Dispatchers.IO`），以及远程桌面/本机共享的启动、停止、控制门控、地址刷新和复制链接。
- 远程桌面：`openRemoteDesktop(target)` 返回 `Boolean`，先用 `RemoteDesktop.checkTarget(target, EtState.lanScope)` 校验（`NotConnected` / `NotInNetwork` 弹提示并拒绝）；打开会话时在 `RemoteDesktopSession` 中同步捕获目标与画质设置，Activity 从 `currentRemoteDesktopSession()` 读取当前会话，避免 `StateFlow` 首帧滞后误退栈；进程重建后会话为空会退回连接表单。查看器在被控端地址不在 `lanScope` 内或连接断开时自动退回表单。
- 本机共享：`ScreenShareState` 由 `ScreenShareService` 与 `MainViewModel` 写入；只在 `EtState.lanScope != null` 时可开始（否则 `ScreenShareError.NotConnected`），`RemoteShareServer` 的 `allowClient` 只放行 `lanScope` 网段内的本机/对端地址，`RemoteShareNetwork.localIpv4Addresses(scope)` 只列出虚拟网段地址；`controlEnabled` 默认 false，开启需 `RemoteControlAccessibilityService.isReady()` 为 true，且不持久化。View 层只消费状态与回调。
- **约定**：`*Screen.kt` 只接收不可变状态 + 回调，不直接读写 `EtState` 业务字段；目前只允许诊断 `EtState.log/notice` 残留。
- `PerAppViewModel.kt`：`ensureLoaded()` 仅首次加载，旋转复用缓存列表（不要改回无条件 `reload()`）。
- `UpdateViewModel.kt`：检查更新/下载状态机（`UpdateState`）；`downloadInFlight` 原子闸门防止两个下载写同一缓存包。

### 页面与组件
- 页面：`HomeScreen.kt`、`NetworksScreen.kt`、`DetailScreen.kt`、`ServicesScreen.kt`、`ServersScreen.kt`、`SettingsScreen.kt`、`EditScreen.kt`、`NewNetworkScreen.kt`、`QrScreen.kt`、`PerAppScreen.kt`、`RemoteDesktopScreen.kt`、`RemoteDesktopHostScreen.kt`、`UpdateScreen.kt`、`Onboarding.kt`。
- 公共：`Components.kt`（`AppCard`、`IconBubble`、`GhostButton`、`TwoFieldDialog`、`StatusChip` 等）、`Theme.kt`（浅色/深色 token、`Accent`、`Danger`、`OkGreen` 等）、`MotionModifiers.kt`（`pressScale()`）、`Previews.kt`（浅/深色画廊 + 整页 @Preview）。
- 共享元素：首页网络头像与详情页页头 `IconBubble` 使用 `Modifier.sharedElement(rememberSharedContentState("network_avatar"), animatedVisibilityScope)`（Home/Detail 参数 `sharedScope`/`animatedScope` 可空以便预览）。

### 数据与配置
- `Secure.kt`：`Secure`（Android Keystore AES-GCM 加解密）以及 `ConfigStore`（加密存储网络列表/选中项，key blob 在 SharedPreferences）和 `AppStore`（services/servers/members/theme/perApp/onboarding）。
- `Invite.kt`：`toToml()`（`bin://` base64url JSON 或手写 TOML，统一改 `instance_name = "android"`；**末尾用 `networkNameOf(it) != null` 拒绝空/缺失网络名**）；`networkNameOf()` 返回 `String?`（缺失或空白为 null）；`toLink()` 空白网络名返回 null；`renderToml()`、`socks5Port()`。
- `InstanceEditor.kt`：`Draft`、`InstanceToml.parse()`/`render()`。正则键名必须允许数字：`[a-z0-9_]+`（否则 `ipv4`、`socks5`、`enable_ipv6` 解析丢失）。`[flags]` 与顶层字段按 section 区分。
- `EditScreen.kt` 草稿 Saver 通过 `Secure.encrypt/decrypt` 保存，Bundle 不放明文密钥。
- `ConfigStore.add()` 会选中新网络；从 1.0.2 起，**连接中导入新网络、保存当前网络编辑**都会在 `MainActivity` 触发 `ACTION_RESTART`，保证内核与 UI 选中一致；改动这块时不要破坏。
- `Probe.kt`：服务器 TCP/UDP 可达性与延迟探测。
- `RemoteDesktop.kt`：与桌面端一致的远程桌面地址/口令解析（`http` 7444、`https` 7443、短口令 `/t/`、长口令 `token` 查询参数）、同源校验、`RemoteLanScope`（由 `ip/prefix` 与本会话节点构造，前缀 0 视为无效）、`lanScope(...)`/`checkTarget(...)`（只允许隧道网段内 IPv4 或本会话节点名/节点 IP，拒绝未连接、其他网段、公网与 IPv6）、画质偏好归一化与 WebView 初始化脚本；`RemoteDesktopTarget`/`RemoteDesktopSession` 的 `toString()` 不输出地址和口令。初始化脚本还把 TailRemote 面板的 `100dvh` 改为 `100%`，规避真机 Android WebView 将视口单位算成 0 导致面板只剩边框的问题。
- `RemoteDesktopScreen.kt`：服务页远程桌面入口、连接表单与 WebView 查看器；表单顶部按 `lanScope` 显示“未连接提示/已连接网段”，未连接时连接按钮禁用，连接前再次 `checkTarget`；访问口令只在内存中，WebView 禁止文件/内容访问与混合内容，仅允许目标同源导航，TLS 证书错误直接取消。
- `RemoteDesktopHostScreen.kt`：本机屏幕共享状态、访问链接、只读/可控制徽标、无障碍引导与本次控制开关；不直接读写 `EtState`。`lanScope == null` 时显示需先连接 EasyTier 的提示并禁用开始按钮。
- `RemoteShare.kt`：纯 Kotlin 规则层（`ScreenShareState`、6 位口令、常量时间校验、会话 Cookie、HTTP 请求解析、归一化输入解析、`RemoteShareText` 2048 code point 限制、采集尺寸缩放），可直接 JVM 单测。
- `RemoteShareServer.kt`：自有局域网 HTTP 服务（端口 `7444`–`7453` 回退）、状态/输入/流式 MJPEG 路由与最新帧订阅缓存；输入接口受 `controlEnabled` 门控；构造参数 `allowClient(local, remote)` 默认沿用私有地址策略，`ScreenShareService` 传入 `lanScope.contains(local) && lanScope.contains(remote)` 只接受 EasyTier 虚拟网段内的对端。
- `RemoteSharePage.kt`：自编内嵌查看页（无外部脚本/CDN），不包含口令；页面只在控制开启时发送指针/系统导航/文字（写入、清空）与回车。
- `RemoteShareNetwork.kt`：本机 IPv4 接口枚举；`localIpv4Addresses(scope)` 只返回当前 `RemoteLanScope` 网段内的地址（scope 为空返回空列表），Wi-Fi/蜂窝地址不再作为共享入口。
- `ScreenShareService.kt`：`MediaProjection` 前台服务（`mediaProjection`），`VirtualDisplay` + `ImageReader` + JPEG；启动时要求 `EtState.lanScope`，共享链接地址与服务器对端过滤都用该 scope；无观众时低频缓存最新帧，有观众时约 8 fps；旋转重建、停止/失败/系统撤回统一释放资源。
- `RemoteControlAccessibilityService.kt`：可选无障碍服务，声明 `canPerformGestures` 与 `canRetrieveWindowContent`（仅用于定位焦点输入框，不读取/记录/上传文本）；仅在系统已启用且本次共享开关打开时注入点击/滑动/长按、全局导航、整段文字写入（`ACTION_SET_TEXT`，空串清空）和 Android 11+ 的 `ACTION_IME_ENTER`。
- `EasyTierVpnService.kt`：前台服务（`specialUse`）；`startAll/stopAll/restartAll` 用 `sessionLock` + `session` 代号保证过期 worker 不覆盖新会话；`supervise` 断线退避重试；`watchNetworks`/`watchConnection`；SOCKS5 代理模式不建 TUN；分应用白名单（**BinTier 自身始终留在 VPN 内**，否则应用内远程桌面/服务探测绕开 TUN 连不上虚拟网段；仅在选中模式下加 `addAllowedApplication` 列表，不再对自身 `addDisallowedApplication`）；通知本地化；连接状态 `detail` 用 `R.string.service_detail_*`；`virtualCidr` 在 TUN 连上时写 `ip/plen`，启动/重连/失败/停止时清空；`stopAll` 与重连转换时清空 `EtState.nodes/events`（避免详情页显示上一会话离线节点）。

### 更新
- `UpdateChecker.kt`：同时查 Gitee 与 GitHub 的 `releases/latest`；有 APK 的优先，再比数字版本；GitHub asset 带 `digest`（sha256）可校验完整性；下载到 `cacheDir/updates`，经 FileProvider 拉起系统安装器。

### 国际化（i18n）
- 默认 `res/values`（简体中文）+ `res/values-en`（English），按文件拆分为 `strings_app/detail/edit/home/networks/new_network/secondary/servers/service/services/settings.xml`（另有 `strings.xml` 放 `app_name`）。
- 默认固定简体中文，不跟随系统语言；用户可在「设置 → 语言」切换 English，偏好由 `AppStore` 持久化（`zh` / `en`），由 `AppLanguage.wrap` 统一覆盖系统语言与系统 per-app locale。
- 文案用 `stringResource` / `pluralStringResource`；`Tab`、`NewNetworkScreen.Scene` 持有 `@StringRes`。不要在 composable 外调用 `stringResource`（ViewModel/Service 用 `Context.appString(...)` 或 `AppLanguage.wrap(context).getString(...)`，不要直接用 application/service 原生 `getString`，否则会跟随系统语言）。
- 诊断日志 `EtState.log` 仍为中文（有意保留，见第 9 节）。

## 5. 真机验证（MIUI 限制与 debug 钩子）

真机会拒绝 `adb shell input`（INJECT_EVENTS）、`pm clear`、`wm density/size`、`settings put user_rotation` 等，因此 UI 验收依赖仅 debug 包生效的 `applyDebugIntent`：

```powershell
$adb = 'D:\dev\android-sdk\platform-tools\adb.exe'
# 落到某个 Tab / 二级页面 / 主题
& $adb -s 4a0b1f47 shell am start -n dev.bintier.android/.MainActivity --es tab Settings
& $adb -s 4a0b1f47 shell am start -n dev.bintier.android/.MainActivity --es screen detail
& $adb -s 4a0b1f47 shell am start -n dev.bintier.android/.MainActivity --es theme dark
# 应用内语言（仅 debug）：--es language zh|en，走设置页同一条切换路径
& $adb -s 4a0b1f47 shell am start -n dev.bintier.android/.MainActivity --es language en
# 远程桌面查看器（仅 debug）：直接打开解析后的地址，可选 --es remoteToken
& $adb -s 4a0b1f47 shell am start -n dev.bintier.android/.MainActivity --es remote "http://192.168.1.20:7444/t/ABC123"
# 本机共享页面（仅 debug；真实共享仍需系统 MediaProjection 授权）
& $adb -s 4a0b1f47 shell am start -n dev.bintier.android/.MainActivity --es screen remotehost
# 动作：connect / disconnect / restart / recreate（等价旋转重建）/ back
& $adb -s 4a0b1f47 shell am start -n dev.bintier.android/.MainActivity --es action connect
# 灌入示例数据：--es seed 1
# 直接信任邀请链接（绕过弹窗）：-a android.intent.action.VIEW -d "bin://..." --ez trusted true
# 应用内语言在「设置 → 语言」切换并持久化；旧的系统 per-app locale（cmd locale）不再控制界面语言
```

- `screen`: `detail | perapp | new | update | edit | qr | remote | remotehost`
- 调试意图只在 `BuildConfig.DEBUG` 生效；`onCreate` 只在 `savedInstanceState == null` 时应用（避免旋转重放）。
- 截图：`adb exec-out screencap -p -d <displayId>`；唤醒：`adb shell cmd power wakeup`。
- 正式包 `dev.bintier.android` 已装且签名不同：验证 debug 时临时在 `app/build.gradle.kts` 的 debug buildType 加 `applicationIdSuffix = ".uitest"`，验收后**必须删除并重打正常 debug/release 包**。
- 最近一次（2026-12-15）：`.uitest` 包安装成功（此前曾报 `INSTALL_FAILED_USER_RESTRICTED`）；已真机验证应用内语言默认中文（系统 per-app 为 `en-US` 时仍中文）、切 English、强制停止后持久化、切回中文，验收后已卸载测试包并还原 `applicationIdSuffix`。1.0.2 其他历史修复仍未重新走查；VPN 通知在实际连接中的语言刷新尚未真机验证。

## 6. 发版流程（发版前先征得用户同意）

主清单见 `wiki-en/Building-and-Releases.md`，要点：

1. 改 `app/build.gradle.kts` 的 `versionCode`（每次 +1）与 `versionName`；同步 `README.md`、`README.zh-CN.md`、`wiki-en/` 里的版本/下载名/更新说明。
2. `./build-apk.ps1 -Release`（或 gradle `:app:assembleRelease`），确认 `keystore.properties` 存在。
3. 用 build-tools 35 校验：
   - `aapt2 dump badging app/build/outputs/apk/release/app-release.apk` → 版本号、`arm64-v8a`
   - `apksigner verify --verbose --print-certs ...`（Windows 下需先 `set JAVA_HOME=D:\dev\jdk21`）
   - 签名证书 SHA-256：`6e23dc301e275774e419e506ccee6910fba1dd68ff81254b96786e64db32ac60`（1.0.1 起沿用）
4. 用新 APK 替换 `dist/BinTier-Android-<version>.apk`（只保留最新版；`dist/*.apk` 被 gitignore 例外追踪），记录 SHA-256。
5. 提交（`release: vX.Y.Z ...`），打附注标签 `vX.Y.Z`，`git push origin master vX.Y.Z` 推双远端。
6. 建 GitHub Release：`gh release create vX.Y.Z dist/BinTier-Android-X.Y.Z.apk --repo houdun-binge/BinTier-For-Android --title "BinTier Android vX.Y.Z" --notes-file <notes>`。
7. 建 Gitee Release（需要用户提供 Gitee 私人令牌，用完提醒用户撤销）：
   - `POST https://gitee.com/api/v5/repos/Ru_Liu/BinTier-For-Android/releases`，form 字段 `access_token/tag_name/name/body/prerelease=false/target_commitish=master`。
   - 上传附件 `POST .../releases/{id}/attach_files`：**`access_token` 必须放在 query string**（`?access_token=...`），放在 multipart form 里会 401；文件字段名 `file`。
8. 校验：两个渠道 `releases/latest` 都返回新 tag；下载 APK 核对 SHA-256（GitHub 也可用 API 的 asset `digest`；本机直连 GitHub 下载可能极慢）。
9. 注意：Gitee 的 `releases/latest` 返回的 asset 没有 `size`、`digest` 字段（1.0.1 起如此），导致应用内更新对 Gitee 包显示 0 MB 且跳过 SHA-256 校验（见第 9 节待改进）。

### 远端历史说明
- `origin` = Gitee（fetch） + 双 push URL（Gitee HTTPS、GitHub SSH）；`github` = GitHub SSH。
- Gitee 的 master 历史上是同一份树、作者为 `BinTier Dev <dev@bintier.local>` 的镜像历史，与 GitHub（`RuLiu`）无共同祖先。1.0.2 推送时用 `git merge -s ours --allow-unrelated-histories origin/master` 生成合并提交 `2bf03f3` 保留双方历史；现在两远端 master 都在 `2bf03f3`，后续正常 `git push origin master` 即可 fast-forward。如果再次分叉，先 `git fetch origin master` 比较树内容再决定合并/协调，不要直接 force push。

## 7. 当前进度（2026-12-15）

- **v1.0.2 已覆盖重发（2026-12-15）**：Gitee Release id `1456226`、GitHub Release `v1.0.2` 的 `BinTier-Android-1.0.2.apk` 已替换为本次构建（48,559,565 字节，SHA-256 `ccd6fed77db684a9ca8d67667986786e6117dec87d7cfe5254e78e7631142c21`）；`master` 与标签 `v1.0.2` 均已推到两远端。标签此前曾指向 `5f15f44`，历史中的合并提交 `2bf03f3` 保留。
- **工作区新增（2026-12-27，未发版）**：安卓端远程桌面控制端（服务页入口 + 同源 WebView 查看器 + 地址/口令/画质解析）与**被控端只读屏幕共享 + 可选无障碍远程控制**（系统录屏授权、前台通知、自有 HTTP 查看页、6 位一次性口令/会话 Cookie、端口回退、MJPEG 最新帧、输入门控、无障碍手动开启、默认关闭且不持久化）。已通过 `:app:testDebugUnitTest`（36 个 JVM 单测）、`:app:assembleDebug`、`:app:lintDebug`；查看器侧已在 Redmi 真机通过 `adb reverse` 加载 TailRemote 2.5.1 桌面画面，验证会话关闭与 Activity 重建恢复，并确认 TailRemote 的 `tr_direct` Cookie 被降级为会话 Cookie、退出后清空。**被控端仍需真机逐项验证**：MediaProjection 授权、只读画面流、浏览器/WebView 触控与系统导航、关闭无障碍后自动撤销控制。未改版本号或发版。
- **远程桌面限定 EasyTier 虚拟局域网（2026-12-27，未发版）**：`EtState.virtualCidr`（TUN `ip/plen`）+ `RemoteDesktop.lanScope`/`checkTarget` 限定查看端目标（本会话隧道网段或节点列表；未连接、其他网段、公网、IPv6 一律拒绝）；`RemoteShareNetwork.localIpv4Addresses(scope)` 只列虚拟网段地址，`RemoteShareServer.allowClient` 只接受网段内对端，`ScreenShareService` 未连接时报 `NotConnected`；`MainViewModel` 在隧道断开/重连时自动停共享并关查看器；`EasyTierVpnService` 让 BinTier 自身始终留在 VPN 内（分应用模式也强制加入自身；否则同进程 WebView 远程桌面会绑定默认移动网络、绕开 TUN 导致 `SYN_SENT` 转圈）；表中英文 486 key。验证：`:app:testDebugUnitTest` 43 个 JVM 单测全过、`:app:assembleDebug`、`:app:lintDebug` 0 error；已重打 1.0.3（versionCode 5）签名包并覆盖安装到 Redmi 真机（`firstInstallTime` 未变）。**真机联调**：桌面端 BinTier + Redmi 手机连接同一 EasyTier 网络（`10.126.126.0/24`），Android 远程桌面查看端连接 TailRemote `10.126.126.2:7444` 成功并持续出帧（TailRemote `connected`、`frames=1005`）；访问口令为空时只填地址会停在 TailRemote 访问码页，桌面端提供 6 位访问口令/完整链接时必须填入或粘贴完整链接。`addAllowedApplication` 改动后若代理网段覆盖内核自身连接目标（如 `0.0.0.0/0` 出口节点）需重点验证是否回环。
- **远程桌面文字输入（2026-12-27，未发版）**：查看页在控制开启时显示文字输入区（写入/清空/回车），`/api/input` 新增 `{"type":"text","value":"…"}`（≤2048 Unicode code point，空串清空）与 `{"type":"key","action":"enter"}`；无障碍服务新增 `ACTION_SET_TEXT` 与 API 30+ `ACTION_IME_ENTER`，`remote_control_accessibility.xml` 改为 `canRetrieveWindowContent="true"`（只用于定位焦点输入框），中英文隐私文案同步更新。桌面端查看窗口直接加载同一页面，无需改桌面端。
- **1.0.2 包含的主要工作**：
  - 中英文界面（默认固定简体中文、不受系统语言影响；设置页可切换 English；i18n 资源 396 key × 中英；反馈提示与 VPN 通知跟随语言；plurals 与英文换行）
  - 状态层重构（`MainViewModel` + `StateFlow`，所有 Tab/二级页状态与回调提升）
  - Navigation Compose 类型化路由（保留底部栏）+ `bintier://detail` / `bintier://settings` 深链 + SharedTransitionLayout 头像过渡
  - 整页 `@Preview` + JVM 单测
  - 两轮独立审查修复：连接中导入/保存当前网络自动重启隧道；断开/重连清空节点与事件；深链/取消邀请弹窗旋转不重放；空白网络名邀请统一拒绝；含数字 TOML 键名解析；服务类型/成员角色 chips 用 `FlowRow`；服务器探测跟随前后台生命周期；分应用旋转不重读图标。
- 2026-12-14 之前的 P0/P1/P2 UI/UX 优化、深色主题、图标、无障碍、状态恢复均已完成，记录见 `docs/ui-ux-optimization-2026-12-14.md`。

## 8. 下一步可做的任务（按优先级建议）

**路线图（README / wiki-en/Home.md 未勾选）**
- [ ] 诊断包导出（日志 + 状态打包）
- [ ] 开机自动连接（注意 Android 的 VPN always-on 与厂商后台限制，需用户明确开启）
- [ ] 按成员的邀请与二维码（目前只有整网邀请）
- [ ] 跨平台配置导出/导入（桌面端互通；注意密钥不要明文落盘）

**已确认的待改进点 / 技术债**
1. **Gitee 更新通道元数据**：`UpdateChecker` 对 Gitee 的 asset 拿不到 size/digest → 更新页显示 0 MB、下载后不校验。可在发布说明里写 `APK SHA-256: <hex>` 并由 `UpdateChecker` 解析，或在下载完成时显示未知大小；对应 `UpdateChecker.kt` / `UpdateScreen.kt`。
2. **在线 wiki 滞后**：仓库 `wiki-en/` 已更新到 1.0.2，但 GitHub/Gitee 的在线 Wiki 仓库本次未同步（`scripts/sync-wiki.ps1` 需要本地 wiki clone，当前 D 盘没有）；中文 wiki 源不在本仓库。补齐两端在线 wiki 的 1.0.2 内容与英文界面说明。
3. **文档截图**：`docs/screenshots/`（英文，供默认 README 与同步脚本使用）、`wiki-en/images/`（英文 wiki）与 `docs/screenshots/zh-CN/`（供 `README.zh-CN.md`）已更新为 v1.0.2 真机截图；后续新增页面需同时更新英文与中文两套。
4. **真机冒烟与英文引导**：1.0.2 最终修复未重新装机验证；英文 Onboarding 因 MIUI `pm clear` 被拒未截图验证（可考虑 debug 钩子重置 onboarding，或临时 `.uitest` 包配合安装确认）。
5. **导航过渡细节**：壳层 ↔ 二级页切换时 `Scaffold` 的 `padding(padding)` 瞬时变化会让底栏/内容在 ~250ms 过渡中跳一下，可平滑处理或统一 inset。
6. **测试与 CI**：现有 36 个 JVM 单测，仍无 `androidTest`/Compose UI 测试；CI（`.github/workflows/ci.yml`）只构建 debug APK 并上传 artifact，可加 lint / unit test / release 流程。
7. **构建脚本**：`build-apk.ps1 -Release` 成功后打印的是 `app-release-unsigned.apk` 路径，实际签名产物是 `app-release.apk`，建议修正提示。
8. **日志语言**：`EtState.log` 诊断日志仍硬编码中文，英文界面下运行日志是中文；是否本地化需产品决定（至少不要把用户可见状态写入日志）。
9. **应用内语言选择**：已完成初版——默认简体中文（不跟随系统），设置页可切换 English，偏好持久化到 `AppStore`；后续如需更多语言可在 `AppLanguage` 与 `strings.xml` 中扩展。
10. **备份/迁移**：`ConfigStore` 单 blob 加密存储，无导出/迁移；改存储结构时注意旧数据兼容。

**已知限制（非 bug，见 README）**：只路由内网网段；后台存活依赖厂商省电策略；SOCKS5 仅监听 `127.0.0.1`；内核随 APK 打包，无“内核中心”。

## 9. 文档索引

- `README.md`（英文默认）/ `README.zh-CN.md`：功能、安装、构建、路线图
- `wiki-en/`：英文 wiki 源（Home / Getting-Started / Features / Configuration / Architecture / Design / Privacy-and-Security / Building-and-Releases / FAQ）
- `docs/code-review-2026-12-12.md`、`docs/code-review-2026-12-13.md`：历史代码审查（含已修复项，读作背景）
- `docs/ui-ux-optimization-2026-12-14.md`：UI/UX 审查与优化方案
- `scripts/ci-build.ps1`：CI 内核交叉编译 + 构建；`scripts/sync-wiki.ps1`：wiki 同步脚本（需本地 wiki clone）
- 历史会话结论：本文件已覆盖当前状态，无需再翻旧聊天记录。
