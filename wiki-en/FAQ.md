# FAQ

## Nothing happens on Connect, or it stays on “Connecting”

Open **Settings → Runtime log** (设置 → 运行日志) and look at the last lines.

| Log line | Meaning | What to do |
| --- | --- | --- |
| `内核启动失败` (kernel failed to start) | Usually a wrong network name or secret | Re-import the invite, or re-enter the secret |
| `没有拿到虚拟地址` (no virtual address) | The kernel started but was not assigned an address — usually it cannot reach any relay | Check the Servers tab for reachability; verify the peer URI and network name |
| `绑定 TUN 失败` (failed to bind TUN) | The VPN consent was refused earlier | Revoke/re-grant BinTier's VPN authorization in system settings, then reconnect |
| `establish 失败` (establish failed) | The system refused to create a TUN, often because another VPN holds the VPN slot | Disconnect the other VPN and reconnect |
| `网络发生变化，重连` (network changed, reconnecting) | Normal behaviour after switching Wi-Fi/cellular | Wait for the automatic reconnect |

If the kernel starts but never gets an address, the most common causes are a mistyped `network_name`, a wrong `network_secret`, or a relay that is unreachable from the current network.

## Signature mismatch when upgrading

Android reports `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (or “app not installed”) when the new APK is signed with a different key than the installed one.

The 1.0.1 release introduced a new signing key, so upgrading from 1.0.0 requires uninstalling the old app first. Upgrading from 1.0.1 to 1.0.2 and later works in place, and local configurations are kept. Uninstalling removes all local configurations and keys; re-import an invite afterwards, or create it again from the desktop instance if you no longer have one.

This is also why the release keystore must be backed up: losing it forces every future update to go through the same uninstall dance.

## Installation is blocked on MIUI / HyperOS

`INSTALL_FAILED_USER_RESTRICTED` and similar errors usually mean one of:

- the screen is locked — unlock the phone and keep it on during installation;
- “Install unknown apps” is not allowed for the browser/file manager;
- MIUI's security settings block USB/side-loaded installs — allow installation from the source you are using, or temporarily disable the restriction;
- an old copy signed with another key exists — uninstall it first.

## Scanning a QR code does nothing

1. The first scan requests camera permission. If it was denied, re-enable it in system settings.
2. Glare on a dark screen can prevent recognition; raise brightness or change the angle.
3. The phone's system camera can also scan: a recognized `bin://` link opens BinTier and shows the import confirmation.

## The connection drops after a while in the background

Vendor power management kills background apps. Recommended:

1. Set BinTier to “No restrictions” / “Allow background activity” in system settings.
2. Enable “Always-on VPN” for BinTier in the system VPN settings.
3. Do not swipe away the persistent notification.
4. On aggressive OEM ROMs, also allow autostart.

BinTier has its own fallback: if the kernel instance disappears or the network changes, it rebuilds the connection with backoff. But it cannot survive the process being force-stopped.

## The per-app list is empty

The picker needs the “installed apps” permission (`QUERY_ALL_PACKAGES`). Xiaomi/HyperOS shows a separate prompt; choose “Always allow”. If it was denied, open **Settings → Apps → BinTier → Permissions** and enable it.

Only apps with a launcher entry are listed; BinTier excludes itself.

## Why does it only route the mesh subnet?

Routing all traffic would conflict with other VPNs, increase battery drain and surprise users. BinTier installs routes only for the mesh network and configured proxy CIDRs. To send a specific app through the mesh, select it in “Per-app proxy”.

There is no full-tunnel mode. If an app supports a SOCKS5 proxy, a proxy-mode instance can be used instead.

## How do I use SOCKS5 proxy mode?

An instance with a top-level `socks5 = <port>` creates **no TUN device** and needs no VPN consent. It listens on `127.0.0.1:<port>` only.

- Most mobile apps cannot be configured to use a proxy, so this mode is mainly for apps that support it.
- For normal use, prefer a TUN instance.
- To create one, use the “SOCKS5 proxy only” scene in the new-network wizard, or edit an instance and choose “No-TUN proxy”.

## Update check fails

The app queries Gitee and GitHub independently. If both fail, check:

- the phone can reach at least one of the two sites (some networks block GitHub);
- a system proxy or VPN is not interfering;
- try again later — both APIs are subject to rate limits and regional availability.

You can always download the APK manually from the releases pages. If one channel has no APK attached, the update screen offers to open the release page.

## The APK downloaded but cannot be installed

- Allow BinTier to install unknown apps when the system prompts.
- The downloaded file is verified against the release size and, when available, its SHA-256 digest; a corrupted download is rejected and must be retried.
- A signature mismatch means the installed app was signed with another key — uninstall it first (see above).

## Why did my configurations disappear after updating?

Uninstalling to change signing keys erases app data, and there is currently no configuration export. Re-import invites from another peer or the desktop app.

Configuration export/import is on the roadmap.

## Is the app available in English?

Yes, since 1.0.2. The app ships in Simplified Chinese and English. English is selected when the system or per-app language is English (Android 13+ lets you set the app language in system settings); other system languages fall back to Simplified Chinese. This wiki uses the English labels and quotes the Chinese labels where useful; the tab glossary is in [Features](Features#features).

## Can I run it on an emulator or an x86 device?

No. The APK ships only `arm64-v8a` native libraries. An arm64 emulator image or a real arm64 phone is required.

## Can I use BinTier as a global VPN / proxy?

No. It is a mesh VPN scoped to your private network. It is not designed for bypassing geo-restrictions or for full-device tunneling. Use “Per-app proxy” for apps that need mesh access, and SOCKS5 mode for proxy-aware apps.

## How do I update the kernel?

The EasyTier kernel is bundled with the APK; there is no separate kernel download or “kernel center”. Updating the kernel requires building and releasing a new app version.

## Where are the logs, and are they uploaded anywhere?

**Settings → Runtime log** shows the latest 300 lines in memory. They are not persisted across process death and are never uploaded. When reporting a problem, copy the relevant lines or take a screenshot.

## Why do devices and relays show separately?

Relay servers are public infrastructure peers; they usually have no virtual address. Mixing them with actual devices would inflate the device count and confuse the topology. The detail screen lists them separately and labels relays “中继”.

## Removing a network did not disconnect me?

Removing the currently connected network does disconnect it. Removing another network leaves the active connection alone. If the service was already stopped, the UI simply returns to the idle state.

## Known limitations

- Only the mesh subnet is routed; no full tunnel.
- Background survival depends on vendor power management.
- SOCKS5 mode is loopback-only.
- The kernel version is fixed per APK release.
- No configuration export/import yet.
- No English UI yet.

See [Home](Home) for the roadmap.