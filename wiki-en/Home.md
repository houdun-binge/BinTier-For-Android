# BinTier For Android — English Wiki

**English** | [简体中文](首页)

Put your phone on your own virtual private network. It shares a subnet with your home computer and office servers — no public IP and no third-party relay provider required.

The desktop companion is [BinTier](https://github.com/houdun-binge/bintier). Both sides share the same network configuration and `bin://` invite links, so instances can be imported across platforms.

**Language note:** the app ships in Simplified Chinese and English. Simplified Chinese is the default regardless of the system language; switch to English in Settings → Language. This wiki uses the English labels and quotes the Chinese labels where useful.

![Home screen](images/android-home.png)

**Current version:** v1.0.3 · **Requires:** Android 8.0 (API 26)+, arm64 · **License:** Apache-2.0

## Start here

| Page | What it covers |
| --- | --- |
| [Getting Started](Getting-Started) | From zero to your first connected network: install, import, consent, connect |
| [Features](Features) | What each of the five tabs does, with screenshots |
| [Configuration Reference](Configuration) | Invite links, TOML fields, the instance editor and every advanced flag |
| [Architecture](Architecture) | How the VpnService, JNI layer and EasyTier kernel fit together |
| [Design](Design) | Visual tokens, status language and interaction rules |
| [Privacy and Security](Privacy-and-Security) | Where data lives, which permissions are used, what leaves the device |
| [Building and Releases](Building-and-Releases) | Local builds, CI, kernel cross-compilation, signing and publishing |
| [FAQ](FAQ) | Connection failures, background kills, permissions, upgrades |

The Simplified Chinese wiki: [简体中文首页](https://github.com/houdun-binge/BinTier-For-Android/wiki/%E9%A6%96%E9%A1%B5) · [Gitee](https://gitee.com/Ru_Liu/BinTier-For-Android/wiki).

## One-minute overview

**One switch, not a pile of knobs.** The home screen shows a big connect button and the current network. Once connected it adds only throughput and the online device count.

**It only takes over the mesh range.** Only private addresses go through the TUN device; other traffic keeps using the carrier. “Per-app proxy” narrows it further.

**You can see what is happening.** Devices and relays are listed separately, with latency, loss and tunnel type. Traffic charts and kernel events refresh live.

**No account, no telemetry.** Configurations and keys are encrypted with the Android Keystore and stay on the device.

## Download

| Channel | Address |
| --- | --- |
| GitHub | https://github.com/houdun-binge/BinTier-For-Android/releases |
| Gitee | https://gitee.com/Ru_Liu/BinTier-For-Android/releases |

“Check for updates” in Settings queries both channels, prefers a release with an attached APK and then the higher version, and downloads it in the app.

- **Mesh implementation**: the EasyTier kernel runs inside the app process; the TUN device is provided by the system `VpnService`. No root.
- **Traffic scope**: by default only the mesh subnet (for example `10.126.126.x`); everything else keeps using the carrier.
- **Privacy**: no account, no telemetry. Network configurations and keys are encrypted with the Android Keystore.
- **Permissions**: VPN consent on the first connection; the installed-app list for per-app proxy; the camera for QR scanning; screen-capture consent for sharing this phone and optional accessibility for remote control.

## What's new in 1.0.3

- **EasyTier remote desktop**: connect to a desktop shared on the current EasyTier virtual LAN, or share this phone's screen view-only with optional accessibility-powered control.
- **Access codes and links**: paste the desktop's full share link, or enter its address plus the 6-character access code. Codes and session tokens stay in memory only.
- **VPN routing fix**: BinTier keeps itself inside its own VPN so the in-app WebView viewer and service probes use the EasyTier route instead of the carrier network.

## What's new in 1.0.2

- **Language selector**: Simplified Chinese is the default regardless of the system language; switch to English in Settings → Language. The choice is persisted and also updates user-visible notifications and feedback.
- **Navigation and deep links**: secondary pages moved to Jetpack Navigation with typed routes; `bintier://detail` and `bintier://settings` open the connection details and settings pages; the network avatar animates between Home and Details. The bottom tab bar is unchanged.
- **State layer**: all five tabs and secondary screens run on a single `MainViewModel` / `StateFlow` state layer, with server probing tied to the foreground lifecycle.
- **Connection correctness**: importing a network or saving edits to the active network while connected restarts the tunnel so the kernel matches the selected configuration; disconnected/reconnecting sessions no longer show stale devices or events.
- **Import and editing fixes**: invites or TOML with a missing or blank network name are rejected consistently; TOML keys containing digits (`ipv4`, `socks5`, `enable_ipv6`) are parsed again; navigation deep links and dismissed invite dialogs are not replayed on rotation.
- **Localization polish**: connection status lines, service/member chips and English plural forms are localized; long chip labels wrap instead of clipping.

> Upgrading from 1.0.1 works in place with local configurations kept. The 1.0.1 release changed the signing key, so upgrading from 1.0.0 still requires uninstalling the old app first. See [FAQ](FAQ#signature-mismatch-when-upgrading).

## Use cases

- Reach the NAS, router or dev machine at home while away
- Mesh a few team machines together for SSH / RDP / shared folders
- Temporarily put a phone on the office network for troubleshooting

Not a good fit: full-tunnel proxying, multi-user account systems or network-level ACLs. Those are outside the current scope.

## Roadmap

- [ ] Diagnostic bundle export (logs and state in one archive)
- [ ] Connect on boot
- [ ] Per-member invites and QR codes
- [ ] Cross-platform configuration export and import

## License

Released under [Apache-2.0](https://github.com/houdun-binge/BinTier-For-Android/blob/master/LICENSE), including an explicit patent grant.

Bundled components (EasyTier kernel, ZXing, AndroidX / Compose, etc.) follow their upstream licenses; see [THIRD-PARTY-NOTICES](https://github.com/houdun-binge/BinTier-For-Android/blob/master/THIRD-PARTY-NOTICES.md).
