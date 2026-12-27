# Features

The app has five bottom tabs. This page walks through each of them. Screenshots show the English interface; the app defaults to Simplified Chinese and lets you switch to English in Settings → Language. Chinese screenshots live in `docs/screenshots/zh-CN/` in the main repository and are shown in `README.zh-CN.md`.

| Tab (English) | Label in the app | Responsibility |
| --- | --- | --- |
| Home | 首页 | Current network, connection state, one connect/disconnect button |
| Networks | 网络 | Saved networks, import/scan/create, sharing, member notes |
| Services | 服务 | Private-LAN addresses you open often |
| Servers | 服务器 | Address book of public relays |
| Settings | 设置 | Appearance, language, per-app proxy, logs, updates |

## Home

The home screen shows the current network, connection state, virtual address, live upload/download rates and the number of devices and relays. A single button connects or disconnects.

![Home screen](images/android-home.png)

Status chips: green “Connected” (已连接), blue “Connecting” (连接中), red “Failed” (失败), gray “Not connected” (未连接).

When connected, the card adds:

- the virtual address (for example `10.126.126.5/24`),
- live upload and download rates,
- “N devices · N relays”.

Tapping the status card while connected opens the detail screen. Disconnecting removes the persistent notification and stops all background threads.

Reconnection is automatic: if the kernel instance exits, or the system switches networks (Wi-Fi ↔ cellular), the service retries with an increasing delay (2 s × attempt, capped at 30 s). No manual tap is needed.

If no network has been imported yet, the home screen shows an empty state with a “Go import” (去导入) button that jumps to the Networks tab.

## Networks

The Networks tab lists saved networks. Tapping the card selects the network; if a connection is active, the service restarts the kernel on the new configuration. The second row of each card offers:

- **Edit** (编辑) — opens the full instance editor,
- **Share** (分享) — creates a `bin://` link and QR code,
- **Remove** (移除) — asks for confirmation because it deletes the configuration **and the key** from this device.

Below the list:

- **Import network** (导入网络) — paste a `bin://` link or TOML,
- **Scan to join** (扫码加入) — in-app QR scanner,
- **Create new** (新建网络) — scenario wizard.

![Networks screen](images/android-networks.png)

### Create new: the scenario wizard

Instead of exposing every field, the wizard asks what you want to do and only requests the fields that scenario needs:

| Scene | What it asks | What it produces |
| --- | --- | --- |
| Join an existing network (加入已有网络) | A `bin://` link or TOML | A TUN configuration built from the link's network name, secret and peers |
| Create a new network (创建新网络) | Device name, network name, secret, optional listen port | A new TUN instance acting as the first node |
| Connect to a server node (连接服务器节点) | Device name, network name, secret, server address | A TUN instance that dials the given peer |
| SOCKS5 proxy only (仅开 SOCKS5 代理) | Network name, secret, server, local proxy port | A proxy instance with no TUN and no VPN consent |

![New instance wizard](images/android-new-instance.png)

### Edit an instance

The editor mirrors the desktop fields one-to-one. The basic sections are:

- device name, `network_name`, network secret (leave blank to keep the current secret),
- virtual address: DHCP or a manually assigned IPv4,
- mode: TUN mesh / no-TUN proxy / relay only,
- servers and proxy CIDRs (the server list can be filled from the address book, with live latency),
- listeners: TCP, UDP, WireGuard and WebSocket ports, plus low-latency-first and private-mode switches.

“More advanced settings” contains five groups: transport, P2P, performance & system, network services and secure mode. See [Configuration Reference](Configuration) for every field.

![Instance editor](images/android-edit.png)

### Members

The member book records names and roles (Admin 管理员, Family 家人, Colleague 同事, Guest 访客).

> This is a local memo only. It does not grant or deny access — joining a network is controlled by the network name and secret, and the kernel has no per-member ACL. Use it to remember who you sent the invite to.

## Services

Save the private-LAN addresses you open often: a router admin page, a dev machine over SSH, a NAS share, a remote desktop.

![Services screen](images/android-services.png)

Each service has a name, an address and a type: Auto (自动), Web (网页), Remote desktop (远程桌面), SSH, Shared folder (共享目录). The type decides which URL scheme is handed to the system:

| Type | Scheme | Default probe port |
| --- | --- | --- |
| Web | `http://` or `https://` | 80 / 443 |
| Remote desktop | `rdp://` | 3389 |
| SSH | `ssh://` | 22 |
| Shared folder | `smb://` | 445 |

While connected, BinTier probes every saved service with a TCP connect test every 20 seconds (1.2 s timeout). The card shows a status dot: green “Online” (在线), red “Offline” (离线), gray “Not probed” (未探测). Only port reachability is tested; no application data is sent, so probing is safe for SSH and RDP.

Tapping a service launches the system handler for its scheme. If no app can handle it, BinTier copies the address to the clipboard and writes a line to the log instead of failing silently.

## Remote desktop

BinTier desktop can share its own desktop on the EasyTier virtual LAN, and the Android app can also share the phone's own screen. Open **Services → Remote desktop** to connect to another device, or choose **Share this phone** to act as the controlled endpoint. Remote desktop is available only while the phone is connected to an EasyTier network: targets must be inside the connected tunnel's IPv4 subnet (or nodes listed in the current session), other subnets, public addresses and arbitrary hostnames are rejected, and the connection is closed when the tunnel drops or reconnects. Enter the desktop's full share link, or enter its address together with the 6-character access code shown on the desktop; an address alone opens the host's passcode prompt instead of connecting automatically.

- Bare addresses default to `http://` on port `7444`; explicit `https://` addresses without a port default to `7443`.
- Links and short six-character codes use the `/t/<code>` path. Long codes or URLs with another path are passed through the `token` query parameter.
- The frame-rate cap can be automatic (up to 120 fps), 60, 90 or 120 fps. Data saver fixes streaming at 30 fps and limits the bitrate to roughly 3 Mbps.
- The viewer runs in an in-app WebView. Top-level navigation is restricted to the selected origin, file/content access and mixed content are disabled, and TLS certificate errors cancel the connection rather than being bypassed.
- Only the frame-rate and data-saver preferences are persisted. The access code is held in memory, is never written to configuration or logs, and is discarded when the process exits.

### Sharing this phone

Phone sharing starts with Android's own screen-capture consent dialog every time. A foreground service mirrors the display, encodes the newest frame as JPEG, and serves BinTier's own small viewer page over the EasyTier interface only; the HTTP server rejects peers outside the connected tunnel subnet, and sharing stops automatically when the EasyTier connection ends. Links show only the EasyTier virtual address. Ports `7444`–`7453` are tried in order, so another service occupying `7444` does not necessarily block sharing.

- The phone screen is **view-only by default**. The generated page shows a read-only badge and does not send pointer input.
- Full control is an optional capability that requires two separate user actions: enable **BinTier remote control** in Android accessibility settings, then enable **Allow remote control** for the current sharing session. The control switch is not persisted and turns off when sharing stops.
- The accessibility service retrieves window content only to locate the currently focused input field; it never reads, records, or uploads text. Remote input is limited to taps, swipes/long-press, Back / Home / Recents, replacing the focused field's text (up to 2048 Unicode code points, empty clears it), and IME Enter on Android 11+.
- Each sharing session generates a random six-character code. Opening `/t/<code>` sets an HttpOnly, session-only cookie and redirects to `/`; the viewer page contains no code. The code, cookie and session state stay in memory and disappear when sharing stops.
- A low-importance foreground notification shows whether sharing is read-only or control-enabled and provides a Stop sharing action. Revoking capture or accessibility permission immediately ends the affected capability.
- Apps or screens marked `FLAG_SECURE` are captured as black. The service never records frames to disk.

Remote desktop and phone sharing are restricted to the EasyTier virtual LAN. Plain HTTP viewer traffic, phone frames and input are not encrypted in transit; use an HTTPS desktop share or a trusted EasyTier network.

## Servers

The Servers tab is an address book of public relays.

![Servers screen](images/android-servers.png)

- Entering the tab probes every entry and refreshes every 20 seconds while the screen is open.
- Only `tcp://` addresses can be probed by a connect test. `udp://`, `wg://` and `ws://` show a neutral “unprobeable” label (不可探测) — or a dash before the first probe — instead of a misleading red “unreachable”.
- Tapping a server copies its URI.
- Entries are available in the instance editor's server picker and in the new-network wizard.

## Settings

![Settings screen](images/android-settings.png)

**Appearance** — theme mode: Follow system (跟随系统), Light (浅色), Dark (深色). The choice is persisted and applied before the first frame to avoid a white flash.

**Language** — Simplified Chinese (简体中文) is the default regardless of the system language; choose English to switch the whole UI and user-visible notifications. The choice is persisted on the device.

**Connection**

- **Per-app proxy** (分应用代理): choose “All apps” (全部应用) or “Selected apps only” (仅选中的应用). In selected mode, only checked apps have their traffic routed into the mesh TUN. Changes take effect after reconnecting.
- **Auto reconnect** (自动重连): always on; the row documents that the service recovers after network switches.

**Kernel**

- Kernel version: EasyTier 2.7.1, bundled with the app.
- Run mode: in-process, no root.

**Diagnostics**

- **Runtime log** (运行日志): expandable list of the latest 300 lines, newest first.

**About**

- **Check for updates** (检查更新): current version and the update screen.
- Data storage: configurations and keys are encrypted with the Android Keystore.

![Update screen](images/android-update.png)

## Per-app proxy

The per-app screen lists launchable installed apps with icons. Two modes:

- **All apps** — the list is shown dimmed; every app can reach the mesh.
- **Selected apps only** — check the apps that should enter the mesh; everything else keeps using the carrier.

The list excludes BinTier itself and apps without a launcher entry. On Android 11+, this needs the “installed apps” permission (`QUERY_ALL_PACKAGES`); if the list is empty, grant it in system settings. See [FAQ](FAQ#the-per-app-list-is-empty).

The mode is stored locally and applied when the TUN device is built — reconnect after changing it.

## Detail screen

Tap the connected status card on Home.

- **Traffic** — download and upload curves for the last 3 minutes, sampled every 2 seconds (90 points).
- **Devices** — peers that are not public relays, including this phone (“This device” 本机). Each row shows virtual IP, tunnel type, latency and packet loss when available.
- **Servers** — public relay peers, marked “relay” (中继).
- **Events** — the last 30 kernel events, newest first.

## Sharing a network

“Share” on a network card generates a QR code and a `bin://` link from the saved configuration.

![Invite QR](images/android-qr.png)

The QR code contains the same link. The screen warns that the link includes the network secret — anyone who has it can join. Only send it to people you trust.

## Themes

Since 1.0.1 the app supports light, dark and follow-system modes. The dark theme uses a dark-gray background (`#121316`) and dark cards (`#1E1F24`), with a softer blue accent (`#8AB4F8`) to reduce glare at night.
