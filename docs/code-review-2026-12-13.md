# 代码审查报告（2026-12-13）

范围：v1.0.1 之后的完整代码库（含深色主题与新图标改动）。
方法：6 个维度并行审查（VPN 服务与内核、Compose UI、安全与敏感数据、应用内更新、配置与 TOML、构建发布与文档），共 38 条候选发现；每条均由两个独立的对抗验证代理核对代码事实，**0 条被推翻**，38 条全部确认（其中 1 条严重度下调）。合并重复后共 **32 个独立问题：3 高危、16 中危、13 低危**。

标注「上轮」的条目指 `docs/code-review-2026-12-12.md` 中确认仍未修复或修复不完整的问题。

> **更新（2026-12-14）**：三处高危已修复并在真机验证；修复 diff 另做了一轮对抗复审（15 条发现：13 条确认、2 条存疑），确认项已全部修复。详见文末「七、高危修复进展」。

---

## 一、高危（3）

### 1. 切网重启不终止旧 supervisor 线程，形成双重连接循环
[EasyTierVpnService.kt:93](app/src/main/java/dev/bintier/android/EasyTierVpnService.kt#L93)

`restartAll` 先 `stopAll(keepForeground=true)`（只把 `running` 置 false、无 interrupt/join），同一调用栈里立刻 `startAll()` 把 `running` 复位为 true 并覆盖 `worker` 引用。旧 worker 每 2s 才检查一次 `running`，几乎必然错过这段极短窗口，醒来继续按自己的会话运行。之后同一服务里长期存在两个 supervise 循环：networkChanged 时同时执行 `stopAllInstances`/`runNetworkInstance`/`establish`，共享的 `tun` 字段互相关闭对方刚交给内核的 fd；旧循环还可能因实例名不匹配主动杀掉新内核。用户可见表现为切网后重连抖动、偶发「已连接但无流量」。
修复：引入会话 generation token 校验；restart 前 interrupt + join 旧 worker，或把所有 start/stop/restart 投递到同一单线程执行器串行处理。

### 2. 导出的 MainActivity 静默接受外部 Intent 配置，可被任意应用替换当前网络
[AndroidManifest.xml:26](app/src/main/AndroidManifest.xml#L26)、[MainActivity.kt:254-281](app/src/main/java/dev/bintier/android/MainActivity.kt#L254)

MainActivity exported=true 并注册 `bin://`/`bineasytier://` VIEW 过滤器，onCreate/onNewIntent 把 `intent.data` 直接交给 `importText`，无来源校验、无确认。`Invite.toToml` 对包含 `network_name` 的任意文本按原始 TOML 接受；`ConfigStore.add` 按名字删除同名网络并把 selected 指向新导入项。任意已安装应用可显式启动该组件，携带含 `[[peer]]`、`[[proxy_network]]` 的 TOML 静默替换 VPN 配置，下次连接/重连即生效；Activity 重建（如旋转）还会重放启动链接，覆盖用户之后的编辑。
修复：外部 Intent 一律走确认页（展示网络名/peer/覆盖提示）；只接受邀请 scheme，拒绝外部原始 TOML；不自动切换 selected；记录已处理的 launch intent。

### 3. listeners 解析是死代码，编辑保存清空监听端口
[InstanceEditor.kt:99](app/src/main/java/dev/bintier/android/InstanceEditor.kt#L99)

parse 行循环里任何以引号开头的行在 when 分支直接 `return@forEach`，而 listeners 数组元素恰为 `"tcp://..."` 格式，153-157 行的四个 listener 判断永远执行不到。结果：用「创建新网络」填的监听端口，只要之后打开编辑页保存任意改动，`listeners = []` 即写出，TCP/UDP 监听被静默删除；桌面配置里的 wg/ws 监听同样丢失（ws 端口还固定写 11010，不保真）。
修复：listener 行在提前 return 之前解析；ws 端口建模为实际值。

---

## 二、中危（16）

| # | 问题 | 位置 |
|---|------|------|
| 4 | 网络变化重连期间状态仍停留 Connected、attemptConnect 失败分支不更新状态，旧 TUN 到新 establish 成功才关，期间旧接口挂着吞流量 | EasyTierVpnService.kt:287 |
| 5 | stopAll 在主线程直接调原生停止，与 worker 的 attemptConnect 并发无同步：可能关闭刚绑定的 TUN fd、stop 后内核被重新拉起、状态被写回 Connected 且 `if(!running) return` 使其无法复位 | EasyTierVpnService.kt:521 |
| 6 | selectNetwork 直接发 ACTION_RESTART 跳过 VpnService.prepare：代理模式→TUN 网络会卡在「连接中」无限重试，无授权提示 | MainActivity.kt:295 |
| 7 | 编辑/导入改变当前网络后不重启 VPN：UI/通知/二维码显示新配置，内核仍跑旧配置（导入还会静默切换 selected） | MainActivity.kt:145 |
| 8 | 编辑页「密钥（留空不轮换）」：清空保存会删除 network_secret；密钥框未用密码样式，明文显示 | EditScreen.kt:106 |
| 9 | 分应用代理选「仅选中的应用」且未勾任何 App 时，实际全部应用进 VPN，与文案相反（上轮 #11 未修） | PerAppScreen.kt:128 |
| 10 | Gitee 更新通道零校验：API 无 size/digest，verify() 恒真；发布正文里其实有「APK SHA-256: …」但未解析（上轮 #5 修复不完整） | UpdateChecker.kt:144 |
| 11 | 更新下载用裸 Thread、状态是 remember，离开/旋转后可对同一缓存文件并发下载、互相截断（上轮 #14 未修） | UpdateScreen.kt:185 |
| 12 | best() 排序「有无 APK」优先于版本号：某通道高版本未附 APK 时被低版本压住，误报「已是最新」 | UpdateChecker.kt:80 |
| 13 | 静态 IPv4 不写 `dhcp = false`，重进编辑页显示自动 DHCP 并隐藏地址，再保存即丢弃 ipv4 | InstanceEditor.kt:177 |
| 14 | 字符串只转义不反转义：含反斜杠/引号的密钥、网络名往返保存逐次翻倍，会改坏密钥导致无法入网 | InstanceEditor.kt:108 |
| 15 | 编辑保存丢弃所有未建模字段与段（rpc_portal、[vpn_portal_config]、[[port_forward]]、未知 flags 等），跨端导入的完整配置保存一次即残缺 | InstanceEditor.kt:98 |
| 16 | 同名导入静默覆盖：网络名重复很容易发生，导入同名邀请直接删除本机完整配置，无确认 | ConfigStore.kt:93 |
| 17 | 1.0.1/versionCode 3 被两个不同 APK 原地覆盖且版本未 bump：已装首个 1.0.1 的用户永远收不到更新提示；该流程若用于功能/安全修复会同样失效 | app/build.gradle.kts:25 |
| 18 | `build-apk.ps1 -Release` 打印 `app-release-unsigned.apk`，有 keystore.properties 时实际输出 `app-release.apk`；目录里若残留旧 unsigned 包有误发风险 | build-apk.ps1:90 |
| 19 | 「不创建 TUN」开关双向失效：render 跳过 flags 里的 no_tun、只按 kind 推导（b9994e9 为 #12 引入的回归） | EditScreen.kt:207 |

---

## 三、低危（13）

| # | 问题 | 位置 |
|---|------|------|
| 20 | SOCKS5 代理模式仍 startProbing 直连内网地址，全部误报离线（上轮 #10 未修） | EasyTierVpnService.kt:147 |
| 21 | Connecting/Failed 时首页按钮是「连接」且对运行中服务是空操作，App 内无法取消连接；代理模式不申请通知权限，通知栏「断开」可能没有 | Screens.kt:190 |
| 22 | 断网后恢复：onLost 置的 networkChanged 被消费后，onAvailable 见 previous==null 按首次回调处理，恢复事件不触发重连（上轮 #1 修复遗漏分支） | EasyTierVpnService.kt:475 |
| 23 | Scaffold 默认 systemBars inset 与各页 statusBarsPadding/navigationBarsPadding 叠加，顶部留白翻倍 | MainActivity.kt:156 |
| 24 | 地址簿选择弹窗不可滚动：超过约 6 条服务器后无法选择 | EditScreen.kt:267 |
| 25 | 二维码/密钥界面无 FLAG_SECURE：邀请链接（含密钥）进入系统 Recents 快照，剪贴板未标 EXTRA_IS_SENSITIVE | QrScreen.kt:118 |
| 26 | 更新下载直接用远端文件名拼路径（仅校验 .apk 后缀）：被篡改的发布信息可写 `../` 到私有目录其他位置 | UpdateChecker.kt:100 |
| 27 | Gitee 通道缓存复用条件恒不成立：每次重拉约 47MB，界面显示「0 MB」 | UpdateChecker.kt:101 |
| 28 | Gitee 响应无 html_url：pageUrl 为空，「打开发布页」点击后静默失败 | UpdateChecker.kt:65 |
| 29 | 邀请前缀探测 ignoreCase 但剥离区分大小写：`BIN://` 导入失败；整体带引号的链接去引号逻辑不可达 | Invite.kt:18 |
| 30 | TOML 行内注释（`network_name = "x" # 备注`）导致字段解析失败，保存后写成空串 | InstanceEditor.kt:74 |
| 31 | build-apk.ps1 的 kcp-sys/MinGW/protoc/libclang 路径仍硬编码 D 盘（上轮 #16 未修） | build-apk.ps1:24 |
| 32 | CI 固定 EasyTier/kcp-sys/NDK，但 Rust 工具链（stable）、cargo-ndk、protoc 版本浮动，构建不可复现 | .github/workflows/ci.yml:34 |

---

## 四、上轮问题的状态

- **确认未修复**：#10（代理模式探测）、#11（分应用空集）、#14（更新裸 Thread）、#16（构建脚本硬编码路径）。
- **修复引入回归**：#12 的 no_tun 处理导致编辑页开关双向失效（见 #19）。
- **其余 13 项修复保持有效**，本次未发现回潮。

## 五、建议修复顺序

1. 高危三项：#1（服务线程模型——建议先做，改造后 #4/#5/#21/#22 可一并收敛）、#2（外部 Intent 确认页）、#3（listeners 解析）。
2. 数据安全类：#14（转义）、#15（保留未建模字段）、#13、#8、#16——集中重写 InstanceEditor 的解析/渲染，建议引入成熟 TOML 库。
3. 更新流程：#10、#11、#12、#17（版本号纪律：已发布产物不覆盖、重新出包必 bump）。
4. 其余按中→低顺序排期。

## 六、值得肯定

- 深色主题与图标改动未引入功能性回归（本报告无一条来自这两次改动）。
- 上一轮的 Keystore 加密、进程内内核、只接管组网网段等设计保持正确。
- VPN 主流程的退避重连、双通道更新、发布校验（GitHub 通道）方向正确，问题集中在并发模型与 Gitee 元数据缺失。

---

## 七、高危修复进展（2026-12-14）

### #1 EasyTierVpnService 双重 worker —— 已修复
- 引入 session 代号 + sessionLock：start/stop/restart 递增代号并 interrupt 旧 worker；内核启停、TUN 绑定、连接状态与速率/通知提交都在锁内复核代号，过期会话不会再触碰内核或 fd。
- 附带修复：本服务建立的 VPN 成为系统默认网络时会被误判为「网络切换」，连上后自我重连；现同时过滤 `TRANSPORT_VPN` 的 onAvailable/onLost，并区分「被 VPN 顶替」（不重连）与真实断网（重连）。

### #2 外部 Intent 静默导入 —— 已修复
- 只接受 `bin://` / `bineasytier://` 前缀的邀请链接，拒绝 `bin:<裸 TOML>` 这类不透明 URI；链接先经确认弹窗展示网络名、节点数、同名覆盖警告，用户确认后才导入。
- 已确认链接不因 Activity 重建而重放；取消后重新点击同一条链接会再次弹窗；`onNewIntent` 补 `setIntent`，避免重建时用旧启动 Intent 覆盖。

### #3 listeners 解析清空监听端口 —— 已修复
- 监听行解析移出死代码路径：支持多行数组、单行数组、逗号前置条目与 IPv6 绑定地址；WS 端口建模为端口值并保真往返；编辑页 WS 开关记住自定义端口。

### 真机验证（Redmi 2509FPN0BC，debug 包）
- 外部应用注入邀请：弹出确认框，未确认不落盘。
- 连续 3 次快速切网重启：全程仅 1 个 worker 线程、1 个 VPN 接口；连接状态恢复「已连接」。
- 断开连接：2 秒内 TUN 与 worker/probe 线程全部清理。

### 修复 diff 的对抗复审
- 三视角审查 + 对抗验证：15 条发现中 13 条确认、2 条存疑（probe 线程极端调度竞态；主线程 STOP/RESTART 同步等待锁内原生调用——已作为设计取舍记录）。
- 13 条确认项全部修复，包括：onLost 对「被 VPN 顶替」的误触发、watchConnection 锁外写状态导致通知复活、失败上报锁外写、watchNetworks 初值残留、单行 listeners 数组、`bin:` 不透明 URI 绕过、`onNewIntent` 缺 `setIntent`、取消后重发链接被吞、网络名为空仍可导入、WS 开关端口退化、逗号前置条目、IPv6 端口误判。

### 已知残留（低危，未在本次修复）
- listener 的绑定地址在保存时统一为 `0.0.0.0`：导入配置若特意绑定回环/特定网卡，保存一次会被改写（端口本身不再丢失）。
- 主线程 STOP/RESTART 会同步等待锁内原生调用完成；彻底解决需把内核启停迁到服务内单线程执行器。