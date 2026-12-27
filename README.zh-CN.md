# BinTier For Android

[English](README.md) | **简体中文**

> 把手机接进你自己的虚拟内网。一个开关，剩下的不用管。

家里的 NAS、公司的服务器、朋友的开发机，装好之后都像是同一个局域网里的设备。不需要公网 IP，不经过第三方中转，也不需要 root。

从本仓库的 [Releases](/releases) 下载 `BinTier-Android-*.apk` 直接安装。桌面端是同名项目 BinTier，两端共用同一套网络配置与 `bin://` 邀请链接，可以互相导入。

## 为什么用它

**一个开关，不是一堆参数。** 打开 App 就是一个大按钮和当前网络。连上之后首页只多两行：速率和在线设备数。配置项都在「编辑」里，不连网的时候你不需要看它们。

**只接管该接管的那一段。** 手机只把 `10.x` 这类内网地址交给 BinTier，刷视频、点外卖照旧走运营商。想更省心还能用「分应用代理」，只让指定的几个 App 进内网。

**看得见发生了什么。** 详情页把「设备」和「中继服务器」分开列，延迟、丢包、隧道类型一眼可见；流量曲线和内核事件实时刷新；连不上时日志里写的是人话，不是错误码。

**没有账号，没有遥测。** 不需要注册，不收集任何使用数据。网络配置和密钥用 Android Keystore 加密存在本机，密钥不出安全芯片。

## 界面

下表为简体中文界面截图；英文界面截图见 [README.md](README.md) 与 `docs/screenshots/`。

| | | |
| --- | --- | --- |
| ![引导](docs/screenshots/zh-CN/android-onboarding.png) | ![首页](docs/screenshots/zh-CN/android-home.png) | ![网络](docs/screenshots/zh-CN/android-networks.png) |
| ![新建实例](docs/screenshots/zh-CN/android-new-instance.png) | ![编辑实例](docs/screenshots/zh-CN/android-edit.png) | ![邀请二维码](docs/screenshots/zh-CN/android-qr.png) |
| ![服务](docs/screenshots/zh-CN/android-services.png) | ![服务器](docs/screenshots/zh-CN/android-servers.png) | ![设置](docs/screenshots/zh-CN/android-settings.png) |

## 功能

### 连接

- 一个开关完成连接/断开，通知栏同步显示状态与实时上下行速率
- 断线自动重建：内核实例退出或系统网络切换时带退避重试重新连接
- 首次连接走系统 VPN 授权，之后不再打扰
- 支持浅色 / 深色 / 跟随系统主题；界面默认简体中文（不受系统语言影响），可在「设置 → 语言」切换 English；`bintier://detail`、`bintier://settings` 可直达连接详情与设置页

### 加入网络

| 方式 | 场景 |
| --- | --- |
| 扫码 | 桌面端点「分享」出二维码，手机对准即可，无需复制粘贴 |
| 粘贴链接 | 聊天里收到的 `bin://` 链接，贴进「导入网络」 |
| 点链接 | 直接在聊天里点 `bin://` 链接，用本 App 打开并确认后导入 |
| 新建 | 场景向导：加入已有网络 / 创建新网络 / 连接服务器节点 / 仅开 SOCKS5 代理 |

### 管理

- 多网络保存与一键切换，编辑、分享、移除
- 编辑实例的字段与桌面端一一对应，含高级设置五组：传输协议、P2P、性能与系统、网络服务、安全模式
- 服务器地址簿：常用中继带可达性与延迟探测，可一键导入到实例
- 服务卡：内网地址按类型（网页 / 远程桌面 / SSH / 共享目录）打开，连接后探测在线状态
- EasyTier 远程桌面：在同一虚拟局域网内连接桌面共享，也可只读共享手机屏幕，并按需额外开启无障碍远程控制
- 成员簿：记录谁能进这张网，按角色区分

### EasyTier 远程桌面

远程桌面只在手机已连接 EasyTier 网络时可用，并且只能连接当前 EasyTier 虚拟局域网内的设备（其他网段、公网地址和主机名都会被拒绝，本次会话节点列表里的设备除外）。在「服务」页进入「远程桌面」，输入 BinTier 桌面端共享面板显示的地址或分享链接，即可在应用内查看并控制电脑。只填写地址时，还需要填写桌面端显示的 6 位访问口令；直接粘贴完整分享链接时口令已包含在链接中。默认按 `http://` 的 `7444` 端口或 `https://` 的 `7443` 端口连接；短口令可放在 `/t/` 路径中，长口令使用 `token` 查询参数。画质可选自动、60、90、120 fps，或开启固定 30 fps 的省流模式。BinTier 自身会留在 VPN 内，让应用内查看器与服务探测走 EasyTier 路由。

同一页面也可以把手机作为被控端：选择「共享本机屏幕」，确认系统录屏授权后，在同一 EasyTier 虚拟局域网内的浏览器/另一台 BinTier 设备中打开一次性链接即可查看。共享只在 EasyTier 连接期间有效，断开连接或切换网络会自动停止；链接只显示 EasyTier 虚拟地址，HTTP 服务也只接受同一虚拟网段内的对端连接。**默认只读**；完整控制必须先在系统设置中单独开启 BinTier 无障碍服务，再在本次共享里打开控制开关。该服务可注入触摸手势与系统导航，并把对方发送的文字写入当前焦点输入框；它只为定位该输入框而检索窗口内容，不读取、记录或上传界面文字。停止共享或撤回任一权限都会立即结束会话。

访问口令与屏幕共享会话令牌只保留在内存中，不写入配置或日志。查看器限制在目标同源地址内，证书错误会直接取消而不会绕过；手机共享端用随机 6 位口令换取 HttpOnly 会话 Cookie，自带查看页面中不包含口令。

### 更新

设置页「检查更新」同时查询 GitHub 与 Gitee 的发布，取版本更高的那条（带安装包的优先），在应用内下载并拉起系统安装器。两个渠道互为备份，哪个通就用哪个。

![检查更新](docs/screenshots/zh-CN/android-update.png)

## 设计

界面按 Material You 的思路做：浅色底、白色大圆角卡片、彩色图标圆、胶囊形主按钮。目标是「打开就知道该干什么」，而不是「功能很多，慢慢找」。

- **简洁**：五个标签页，每个只放一件事。首页除了连接按钮几乎没有别的东西。
- **美观**：统一 28dp 卡片圆角、按名称散列的柔和图标注色、状态用色块区分（绿=已连接、蓝=进行中、红=失败），不靠文字解释。
- **流畅**：Compose 状态驱动，数据变化只重绘受影响的部分；内核信息两秒合并刷新一次，详情页开着也不卡。

看得见的细节：空状态会说明下一步该做什么；失败会给原因和重试；操作有反馈（复制成功、导入成功）；危险操作（移除网络）要二次确认。

## 技术

```
Compose UI  →  VpnService（建 TUN、交出 fd）  →  JNI  →  EasyTier 内核（同进程）
```

- **内核跑在进程内**：没有独立内核进程，任务管理器里只有一个 `BinTier`；TUN 由 `VpnService` 交出 fd 后交给内核
- **不碰全局流量**：只对组网网段下发路由，与手机上其它 VPN、系统代理互不冲突
- **密钥不出硬件**：网络配置经 Android Keystore 的 AES-GCM 加密后落盘
- **轻量**：APK 约 46 MB，其中 34 MB 是内核的 `.so`；断开后不驻留、不轮询

## 语言说明

应用提供简体中文与 English 两套界面。无论系统语言是什么，默认都显示简体中文；可在「设置 → 语言」切换为 English，选择会保存在本机。`README.md` 与 `wiki-en/` 使用英文界面术语，本 README 使用中文原文标签。

## 安装

1. 下载 `BinTier-Android-1.0.3.apk`
2. 允许「安装未知来源应用」
3. 安装后按引导导入网络

要求：arm64，Android 8.0 及以上。安装包签名指纹 SHA-256：`6e23dc301e275774e419e506ccee6910fba1dd68ff81254b96786e64db32ac60`

> 从 1.0.1 升级：直接覆盖安装即可，本地配置保留。从 1.0.0 升级：1.0.1 起更换了签名密钥，需先卸载旧版再安装（本地配置会清空）。
>
> 界面支持简体中文和英文：默认固定显示简体中文（不受系统语言影响），可在「设置 → 语言」切换 English。

## 构建

```powershell
# 只改 Kotlin/Compose
./build-apk.ps1

# 第一次或内核更新后：交叉编译两个 .so 再出包
./build-apk.ps1 -BuildKernel

# 出签名 release 包（需要 keystore.properties）
./build-apk.ps1 -Release
```

CI 在 `windows-latest` 上按固定 commit 拉 EasyTier、应用 kcp-sys 补丁、交叉编译内核并出包。

<details>
<summary>交叉编译踩过的坑</summary>

1. `kcp-sys` 在 Android 目标下缺 NDK sysroot，bindgen 连 `<stddef.h>` 都找不到。补丁在 `patches/`，脚本自动应用。
2. EasyTier 自带 `rust-toolchain.toml`，会切到它 pin 的版本，那版没有 android 目标；构建时用 `RUSTUP_TOOLCHAIN=stable` 顶掉。
3. NDK 版本要对齐：CI 的 runner 可能预装更新的 NDK，这里固定用 27.2。
4. 配置字段是 `instance_name`，写错会静默变成 `default`，表现为「内核起来了但一直等不到地址」。
5. `collectNetworkInfos` 的 JSON 结构是 `{"map": {实例名: {"my_node_info": {"virtual_ipv4": …}}}}`。
6. 通知权限回调不能调回调用方，否则已授权时自循环，`startVpn()` 永远执行不到。
7. 编辑页草稿必须是 Compose 状态，普通 data class 改了不触发重组，看起来像「点不动」。

</details>

## 已知限制

- 只接管组网网段。需要全局代理的应用请用「分应用代理」选中它
- 后台存活受厂商省电策略影响，建议把 BinTier 设为「无限制」并开启「始终开启 VPN」
- SOCKS5 代理模式只监听 `127.0.0.1`，需要应用自己支持配置代理
- 内核版本随 APK 发布，没有桌面端那种「内核中心」
- 手机屏幕共享默认只读，必须单独开启系统无障碍服务和本次控制开关才能远程操作；标记为 `FLAG_SECURE` 的页面会显示为黑屏。查看器与手机共享端的 HTTP 流量都未加密，请只在可信的 EasyTier 虚拟局域网中使用

## 路线图

- [ ] 诊断包导出（一键把日志与状态打包）
- [ ] 开机自连
- [ ] 成员专属邀请与二维码
- [ ] 配置跨端导出与导入

## 文档

- [English wiki](https://github.com/houdun-binge/BinTier-For-Android/wiki)：入门、功能、配置参考、架构、隐私、构建与 FAQ
- 简体中文 wiki：[GitHub](https://github.com/houdun-binge/BinTier-For-Android/wiki/%E9%A6%96%E9%A1%B5) / [Gitee](https://gitee.com/Ru_Liu/BinTier-For-Android/wiki)
- Wiki 源文件（英文）：[wiki-en/](wiki-en)
- 开发交接指南：[AGENTS.md](AGENTS.md)

## 许可

本项目以 [Apache-2.0](LICENSE) 许可发布，含显式专利授权条款，可用于商业项目。

分发包中捆绑的第三方组件（EasyTier 内核、ZXing、AndroidX / Compose 等）适用其各自的上游许可证，详见 [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
