# 代码审查报告（2026-12-12）

范围：`app/src/main/java` 全部 19 个 Kotlin 文件（约 3300 行）、`AndroidManifest.xml`、Gradle 配置、CI 与构建脚本。
结论：架构分层清晰（Compose UI → VpnService → JNI → EasyTier 内核），代码可读性不错。但存在 **3 个会直接影响用户的功能性 Bug**、**2 个安全问题**、**1 个会周期性触发断线重连的缺陷**，以及若干一致性问题。按严重度排列如下。

> 核实状态（2026-12-12）：报告内所有结论均已回读源码逐条核对，位置准确。**未做编译与运行验证**——本机无 JDK / Android SDK / Gradle，无法执行 `gradlew`。下文标注「已核实」的条目为静态确证，标注「需实测」的为推断。

---

## 一、高优先级：功能性 Bug

### 1. 网络回调会在连接**稳定后**触发一次重连（已核实，新发现，与下文 #3 同源）

[EasyTierVpnService.kt:433-440](app/src/main/java/dev/bintier/android/EasyTierVpnService.kt#L433) 注册的是 `registerDefaultNetworkCallback`。这个回调不区分网络是否变化：`onAvailable` 会在默认网络就绪时、以及默认网络切换时都回调。而 `networkChanged` 一旦置位，[EasyTierVpnService.kt:262](app/src/main/java/dev/bintier/android/EasyTierVpnService.kt#L262) 的 `watchConnection()` 就立刻 `return`，让 `supervise()` 走一整轮重建。

问题在于时序：连接过程本身（DNS 解析、P2P 打洞建立连接）常常**引起**默认网络的活动变化，从而让 `onAvailable` 在一次成功连接后紧接着再触发一次——表现为「连上一次，两秒后自动断开重连，反复几次才稳定」。每轮重建都会重跑 `stopAllInstances()` + `runNetworkInstance()`，用户可见为断线抖动、日志里反复出现「网络发生变化，重连」。

修复方向：初次 `onAvailable` 不做判断（记录初始网络 ID），只在默认网络的 `network.id` **真的变了**、或 `onLost` 掉了当前默认网络时置位；或者比较 `NetworkCapabilities` 的 `NET_CAPABILITY_INTERNET` 变化，而不是裸的 `onAvailable`。

### 2. 连接中切网络，600ms 后可能把新连接杀掉（已核实）

[MainActivity.kt:242-252](app/src/main/java/dev/bintier/android/MainActivity.kt#L242) `selectNetwork` 里：

```kotlin
if (wasActive) {
    disconnectClicked()
    Handler(mainLooper).postDelayed({ if (EtState.state != ConnState.Connected) startVpn() }, 600)
}
```

`disconnectClicked()` 是异步的（`startService`），600ms 内 `EtState.state` 是否已经变回 `Connecting`/`Idle` 不确定。如果服务处理 STOP 较慢，回调执行时 `state` 可能还是 `Connected`（旧连接），于是**新配置的 VPN 根本不会启动**；而旧连接随后断开，用户就停在「未连接」状态，需要再点一次。反过来如果 STOP 很快、`startVpn()` 很快，新服务启动时可能和旧实例的 `stopAllInstances()` 竞争。建议改成服务内显式「停止→等待→按新配置启动」的串行流程，而不是 UI 层定时器。

### 3. 「分享」按钮永远分享的是第一个网络，不是点的那一个（已核实）

[Screens.kt:272](app/src/main/java/dev/bintier/android/Screens.kt#L272) 每张网络卡片上的「分享」都调 `onShare()`，而 `onShare` 最终落在 [MainActivity.kt:260](app/src/main/java/dev/bintier/android/MainActivity.kt#L260) 的 `shareInvite()`，它取的是 `ConfigStore.current(this)`——当前**选中**的网络，与点的是哪一张卡无关。

复现：有网络 A（选中）、B 两个，在 B 的卡片点「分享」→ 二维码/链接是 A 的。

修复：`onShare` 改成 `(String) -> Unit` 传 `net.id`，`shareInvite(id)` 用 `ConfigStore.list(this).firstOrNull { it.id == id }`。

### 4. 移除网络没有二次确认，且可能把正在连的网络删掉（已核实）

[MainActivity.kt:254](app/src/main/java/dev/bintier/android/MainActivity.kt#L254) `removeNetwork` 直接删除。README 明确写着「危险操作（移除网络）要二次确认」，但 UI 里没有确认弹窗。另外删除的是当前选中的网络时，[ConfigStore.kt:104-108](app/src/main/java/dev/bintier/android/ConfigStore.kt#L104) 会把 `selected` 切到下一个网络，但**正在运行的 VPN 服务不会断开也不会重连**——内核还在用旧配置跑，而 UI 已经显示另一个网络。这个状态不一致会持续到用户手动断开。

修复：删除前弹确认；若删的是当前网络且连接中，同时触发 `disconnectClicked()`。

---

## 二、安全问题

### 5. 自更新下载的 APK 不校验完整性/签名（已核实；`html_url` 兼容性需实测）

[UpdateChecker.kt:92-126](app/src/main/java/dev/bintier/android/UpdateChecker.kt#L92) 从 Gitee/GitHub 下载 APK 后直接拉起系统安装器，**没有做任何 hash 校验**。GitHub 的 `asset` 里其实有 `digest` 字段（sha256），Gitee 的 API 也可返回 `md5`。虽然系统安装器会用签名校验（不同签名的包装不上），但无法防「同签名、内容被替换」以外的场景，至少也应在下载后核对大小 + 官方 digest，失败则报错。

另外 [UpdateChecker.kt:48](app/src/main/java/dev/bintier/android/UpdateChecker.kt#L48) 解析 `tag_name` 后 [UpdateScreen.kt](app/src/main/java/dev/bintier/android/UpdateScreen.kt) 显示「v${version}」，对 Gitee 的 release 结构（字段基本兼容）基本可用，但 `pageUrl` 用的是 `html_url`，Gitee 的 release 响应里通常没有同名字段或结构不同，需实测确认「打开发布页」按钮不会开空地址。

### 6. 复制/分享的邀请链接里带明文密钥，且二维码无过期（已核实，属产品提示项）

[Invite.toLink](app/src/main/java/dev/bintier/android/Invite.kt#L143) 把 `network_secret` 原样 base64 进 `bin://`，这是设计如此（与桌面端一致），但界面上「邀请加入」的二维码没有任何提示「拿到链接=能进网」，也没有失效机制。这属于产品风险提示，不是代码 bug，但建议在二维码页加一句说明。

---

## 三、一致性与体验问题

### 7. `EtState.showImport` 是死代码（已核实）

[EtState.kt:35](app/src/main/java/dev/bintier/android/EtState.kt#L35) 定义了 `showImport`，只在 `MainActivity.importText` 里被置为 `false`，从未被置 `true`，也没有任何 UI 读它。可以删掉。

### 8. `MainActivity.openUrl` 是死代码（已核实，仅定义处出现一次）

[MainActivity.kt:271](app/src/main/java/dev/bintier/android/MainActivity.kt#L271) 定义了但从未被调用（`openService` 里自己直接 `startActivity`）。删掉或让 `openService` 复用它。

### 9. 删除服务/成员没有入口（已核实）

[Secure.kt](app/src/main/java/dev/bintier/android/Secure.kt) 里有 `removeService` / `removeMember`，但 UI 里：
- 服务卡（Screens.kt:398）**没有删除按钮**，用户只能加不能删；
- 成员卡（Screens.kt:289）同样只能加不能删。

服务器有删除按钮（Screens.kt:665），独独服务/成员没有。建议补齐长按或卡片上的移除操作。

### 10. SOCKS5 代理模式下 `startProbing()` 探测的目标是内网地址，但流量并未进 TUN（已核实）

[EasyTierVpnService.kt:119-125](app/src/main/java/dev/bintier/android/EasyTierVpnService.kt#L119)：代理型实例不建 TUN、不接管流量，只在本机开 `127.0.0.1:socks5`。此时 `startProbing()` 对服务地址（如 `10.0.0.5:22`）做直连探测——手机系统路由里根本没有这条路由，探测必然全部失败，服务页会显示全「离线」，误导用户。建议代理模式下跳过探测，或明确区分「需经代理探测」。

### 11. 分应用代理「selected 但未选任何 App」时行为与文案不符（已核实）

[EasyTierVpnService.kt:139](app/src/main/java/dev/bintier/android/EasyTierVpnService.kt#L139)：`mode == "selected" && allowed.isNotEmpty()` 才走白名单，否则走「全部应用」分支。也就是说用户在 PerApp 页选了「仅选中的应用」但一个都没勾，实际仍是**全部应用**都进组网。PerAppScreen 里只写了「切换后需要重新连接才会生效」，没有提示这个回退行为。建议要么 selected+空时按「无应用进组网」处理，要么在 UI 明确提示「未选择时等同全部应用」。

### 12. `InstanceToml.parse` 的归一化逻辑散落在解析循环里，且 `no_tun` 会覆盖 `kind`（已核实）

[InstanceEditor.kt:141-148](app/src/main/java/dev/bintier/android/InstanceEditor.kt#L141)：

```kotlin
when (section) {
    "flags" -> d.flags[k] = v
    "secure" -> if (k == "enabled") secure = v
    else -> when (k) { ... }
}
when (k) {
    "dhcp" -> d.dhcp = v
    "no_tun" -> d.flags["no_tun"] = v
}
```

第二个 `when` 在**所有** section 都会执行，`flags` 里若有 `dhcp`/`no_tun` 也会被重复处理（无害但不是本意），而且 `secure` 分支外还有冗余。更重要的是：`parse` 里 `RE_BOOL` 匹配 `enabled` 时只对 `section == "secure"` 生效，这点是对的；但 `parse` 结束处 [InstanceEditor.kt:168](app/src/main/java/dev/bintier/android/InstanceEditor.kt#L168) 又用 `no_tun` 反推 `kind`，会覆盖用户在「组网模式」里选的 `proxy` 之类语义。建议把这段整理成明确的「先解析、后归一化」两段，别在解析循环里散落归一化逻辑。

另外 [InstanceEditor.kt:169](app/src/main/java/dev/bintier/android/InstanceEditor.kt#L169) `if (listeners.isEmpty()) Unit` 和 [114-115](app/src/main/java/dev/bintier/android/InstanceEditor.kt#L114) 的一堆 `-> Unit` 是明显的遗留空分支，可读性差。

### 13. `ConfigStore` 与 `Secure` 各自实现了一份完全相同的 Keystore 逻辑（已核实）

[ConfigStore.kt:32-44](app/src/main/java/dev/bintier/android/ConfigStore.kt#L32) 与 [Secure.kt:25-37](app/src/main/java/dev/bintier/android/Secure.kt#L25) 的 `secretKey()` 一字不差，别名也相同（`bintier_config_key`），加密/解密逻辑也重复。建议 `ConfigStore` 直接用 `Secure.encrypt/decrypt`，减少一处维护点（且目前两处若将来改一处忘另一处，会出现「配置能解、应用数据不能解」的隐患）。

### 14. 应用内更新下载用裸 `Thread`，进度跨线程直接写 Compose 状态（已核实）

[UpdateScreen.kt:185-195](app/src/main/java/dev/bintier/android/UpdateScreen.kt#L185) 在 `Thread` 里更新 `state = UpdateState.Downloading(p)`。Compose 的 `MutableState` 写入本身线程安全，但不如 `withContext(Dispatchers.IO)` + `LaunchedEffect` 规范；且用户离开页面后 `Thread` 无法取消（没有 `returnJob`），大文件下载会继续跑。建议改成协程并在页面销毁时 `cancel`。

### 15. 通知小图标用的是系统 `android.R.drawable.ic_dialog_info`（已核实）

[EasyTierVpnService.kt:518](app/src/main/java/dev/bintier/android/EasyTierVpnService.kt#L518)：自定义 App 却用系统 info 图标，通知栏辨识度低，建议换成自己的单色通知图标。

### 16. `build-apk.ps1` 把本机 D 盘路径硬编码（已核实）

[build-apk.ps1:20-28](build-apk.ps1#L20)：`D:\dev\jdk21`、`D:\dev\gradle-8.9` 等虽是「本地工具链」的约定，但脚本开头注释说「可以用环境变量覆盖」，实际却把 `$kcp`、`$mingw`、`$protoc`、`$clang`、`$cargoTools` 硬编码、无环境变量兜底。其他机器上 `-BuildKernel` 必然失败。建议给这些也加 `$env:BINTIER_*` 回退。

### 17. CI 只在 `master` 分支和 PR 上构建，没有 release 出包流程（已核实）

[ci.yml](.github/workflows/ci.yml) 只 `assembleDebug` 出 debug 包。README 里说的「出签名 release 包（需要 keystore.properties）」和「按固定 commit 交叉编译并出包」只在本地脚本里成立，仓库没有 release 工作流（tag 触发 `assembleRelease` + 上传 artifact / 创建 Release 的配置）。若希望 Releases 页面有自动产物，需要补一个 `on: push: tags: ['v*']` 的 job。

### 18. 文档与配置小瑕疵（已核实）

- [README.md:83](README.md#L83) 写「SHA-256 指纹」，签名证书指纹 SHA-256 的格式应为 `XX:XX:…` 冒号分隔，这里是一串无分隔 hex，实际是「证书 SHA-256 摘要」的另一种写法，建议统一格式避免歧义。
- [settings.gradle.kts](settings.gradle.kts) 用 `FAIL_ON_PROJECT_REPOS`，而各模块用 `implementation(...)` + 版本在根 `build.gradle.kts` 的 plugins 块里 —— 这是 AGP 8 的标准写法，没问题，仅提示。
- `gradle.properties` 里 `org.gradle.jvmargs=-Xmx2560m`，对 46MB 级、只编 Kotlin 的项目够用，但 `-BuildKernel` 时 Rust 编译不在 Gradle 内，不冲突，无需改。

---

## 四、值得肯定的地方

- **进程内内核**：`VpnService` 起内核 → 等地址 → 建 TUN → `setTunFd` 交回，避免独立进程和 root，设计干净。
- **断线兜底**：`supervise()` 的退避重连思路正确（但 `watchNetworks()` 的触发条件见 #1，需要收紧）。
- **只接管组网网段**：`addRoute(networkAddress(ip, plen), plen)` + `proxy_cidrs`，符合「不碰全局流量」的定位。
- **密钥不出 Keystore**：配置落盘整体 AES-GCM 加密，`allowBackup=false`，做法正确。
- **`normalizeToml` 强制 `instance_name = "android"`**，避免和桌面实例重名——这个细节很好。
- **容错 TOML 解析**：手机端只要求读懂自己写出去的和桌面导出的，不追求完整语法，注释里写明了取舍，是合理的工程判断。

---

## 五、建议的修复顺序

1. **#1 网络回调误触发重连**、**#2 切网络定时器**、**#3 分享按钮错位**、**#4 移除无确认+运行态不一致** —— 用户能直接撞上的问题，优先修。
2. **#5 APK 下载校验** —— 安全相关，成本低（拿 GitHub `digest` 或 Gitee `md5`）。
3. **#10 代理模式探测**、**#11 分应用回退提示** —— 体验误导，改动小。
4. **#13 配置加密逻辑去重**、**#7/#8 死代码清理**、**#12 解析逻辑整理** —— 维护性。
5. **#17 release CI 工作流** —— 若想让 Releases 自动出包，这是唯一的系统缺口。

---

*本报告由通读全部源码后人工整理。所有条目的代码位置已于 2026-12-12 回读核实；**未运行构建或真机验证**——本机无 JDK / Android SDK / Gradle，`gradlew` 无法执行。涉及运行时行为的结论（#1 的触发频率、#2 的时序窗口、#5 的 Gitee `html_url` 字段）属静态推断，建议实机确认。*