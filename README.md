# BinTier For Android

> Put your phone on your own private network. One switch, nothing else to manage.

**English** | [简体中文](README.zh-CN.md)

Your NAS at home, the server at the office, a friend's dev machine — once connected, they all feel like devices on the same LAN. No public IP, no third-party relay you have to trust, and no root.

Download `BinTier-Android-*.apk` from [Releases](https://github.com/houdun-binge/BinTier-For-Android/releases) (or [Gitee Releases](https://gitee.com/Ru_Liu/BinTier-For-Android/releases)) and install it directly. The desktop companion is [BinTier](https://github.com/houdun-binge/bintier); both sides share the same network configuration and `bin://` invite links, so instances can be imported across platforms.

## Why BinTier

**One switch, not a pile of knobs.** Open the app and you get one big button and your current network. Once connected, the home screen only adds two lines: throughput and online device count. Everything else lives under “Edit” and stays out of your way until you need it.

**It only takes over what it should.** The phone hands only private ranges such as `10.x` to BinTier; video streaming, food delivery and everything else keep using the carrier network. If you want tighter control, “Per-app proxy” lets only selected apps enter the private network.

**You can see what is happening.** The detail screen lists devices and relay servers separately, with latency, packet loss and tunnel type at a glance. The traffic chart and kernel events refresh live, and connection failures are written in plain language instead of error codes.

**No account, no telemetry.** Nothing to sign up for, no usage data collected. Network configurations and keys are encrypted on-device with the Android Keystore; the key is non-exportable and stays inside the Keystore.

## Screenshots

English interface screenshots are shown below; Simplified Chinese screenshots are shown in [README.zh-CN.md](README.zh-CN.md) and stored in `docs/screenshots/zh-CN/`.

| | | |
| --- | --- | --- |
| ![Onboarding](docs/screenshots/android-onboarding.png) | ![Home](docs/screenshots/android-home.png) | ![Networks](docs/screenshots/android-networks.png) |
| ![New instance](docs/screenshots/android-new-instance.png) | ![Edit instance](docs/screenshots/android-edit.png) | ![Invite QR](docs/screenshots/android-qr.png) |
| ![Services](docs/screenshots/android-services.png) | ![Servers](docs/screenshots/android-servers.png) | ![Settings](docs/screenshots/android-settings.png) |

## Features

### Connect

- Connect and disconnect with a single switch; the notification shows the state and live upload/download rates
- Automatic recovery: if the kernel instance exits or the system network changes, the service reconnects with backoff — no manual tap needed
- The first connection goes through the system VPN consent dialog; after that it never asks again
- Light, dark and follow-system themes, with a dark-gray palette designed to stay readable at night
- Simplified Chinese by default regardless of the system language, with English selectable in Settings → Language; `bintier://detail` and `bintier://settings` deep links jump straight to the details and settings pages

### Join a network

| Method | When to use it |
| --- | --- |
| Scan a QR code | The desktop side shows an invite QR; point the phone at it — no copy-paste |
| Paste a link | A `bin://` link received in chat; paste it into “Import network” |
| Tap a link | Tap a `bin://` link in chat and open it with BinTier; the app asks for confirmation, then imports |
| Create new | Scenario wizard: join an existing network / create a new network / connect to a server node / SOCKS5 proxy only |

### Manage

- Multiple saved networks with one-tap switching; edit, share and remove
- The instance editor mirrors the desktop fields one-to-one, including five groups of advanced settings: transport, P2P, performance & system, network services, secure mode
- Server address book: frequently used relays with reachability and latency probes, importable into an instance
- Service cards: private-LAN addresses opened by type (web page / remote desktop / SSH / shared folder), with online status probed after connecting
- EasyTier remote desktop: connect to a shared desktop on the same virtual LAN, or share this phone's screen view-only with optional accessibility-powered control
- Member book: keep track of who you invited, grouped by role

### EasyTier remote desktop

Remote desktop works only while the phone is connected to an EasyTier network, and can reach only devices on the current EasyTier virtual LAN (other subnets, public addresses and hostnames are rejected, except for nodes listed in the current session). Open **Services → Remote desktop**, then enter the address or share link shown by the BinTier desktop sharing panel to view and control that computer inside the app. If you enter only the address, also enter the 6-character access code shown on the desktop; pasting the full share link already includes it. Bare addresses use port `7444` over `http://`, while `https://` defaults to `7443`; short codes use the `/t/` path and long codes use the `token` query parameter. Quality options are auto, 60, 90 and 120 fps, or a 30 fps data-saver mode. BinTier keeps itself inside its own VPN so the in-app viewer and service probes use the EasyTier route.

The same page can act as a controlled endpoint. Choose **Share this phone**, confirm the system screen-capture prompt, and open the one-time link from a browser or another BinTier device on the same EasyTier virtual LAN. Sharing is active only while EasyTier stays connected and stops automatically when the connection ends or the network changes; links show only EasyTier virtual addresses and the HTTP server accepts only peers inside that subnet. Sharing is **view-only by default**. Full control is an opt-in capability: enable BinTier's accessibility service separately in Android settings, then turn on the per-share control switch. The service injects touch gestures, system navigation, and text into the currently focused input field; it retrieves window content only to locate that field and never reads, records, or uploads screen text. Stopping sharing, or revoking either permission, ends the session immediately.

Access codes and screen-share session tokens remain in memory only and are never written to configuration or logs. The remote viewer stays on the target origin, and certificate errors cancel the connection instead of being bypassed. On the phone-sharing side, a random six-character code authenticates an HttpOnly session cookie; the generated viewer page never contains the code.

### Updates

“Check for updates” in Settings queries both GitHub and Gitee releases, prefers a release with an attached APK and then the higher version, downloads it in the app and launches the system installer. The two channels back each other up — whichever is reachable wins.

![Check for updates](docs/screenshots/android-update.png)

## Design

The interface follows a Material You-inspired direction: a light-gray background, white rounded cards, colorful icon bubbles and pill-shaped primary buttons. The goal is “open it and you know what to do”, not “many features to discover slowly”.

- **Simple**: five tabs, each responsible for one thing. The home screen contains almost nothing except the connect button.
- **Good-looking**: a consistent 28 dp card corner radius, soft icon tints hashed from the name, and status conveyed by color blocks (green = connected, blue = in progress, red = failed) rather than a wall of text.
- **Smooth**: Compose state drives rendering, so only affected areas recompose; kernel information is merged and refreshed every two seconds, and the detail screen stays responsive.

Details you can see: empty states explain the next step; failures give a reason and a retry; actions give feedback (copied, imported); destructive actions (removing a network) ask for confirmation.

## Under the hood

```
Compose UI  →  VpnService (creates TUN, hands over the fd)  →  JNI  →  EasyTier kernel (in-process)
```

- **The kernel runs in-process**: there is no separate kernel service; Task Manager shows a single `BinTier`. The VpnService creates the TUN device and passes its file descriptor to the kernel.
- **It does not touch global traffic**: only routes for the mesh subnet are installed, leaving other traffic and system proxies alone.
- **Keys stay in the Keystore**: network configurations are encrypted with AES-GCM using a non-exportable key held by the Android Keystore.
- **Lightweight**: the APK is about 46 MB, of which 34 MB is the kernel `.so`; after disconnecting the service stops polling and its worker threads exit.

## A note on language

The app ships in Simplified Chinese and English. Simplified Chinese is the default regardless of the system language; switch to English in Settings → Language. This README and the English wiki use the English labels; the Chinese README quotes the original labels.

## Install

1. Download `BinTier-Android-1.0.3.apk`
2. Allow “Install unknown apps” for the browser or file manager you use
3. After installing, follow the onboarding to import a network

Requirements: arm64, Android 8.0 (API 26) or newer. APK signing certificate SHA-256: `6e23dc301e275774e419e506ccee6910fba1dd68ff81254b96786e64db32ac60`.

> Upgrading from 1.0.1: install over the existing app; local configurations are kept. Upgrading from 1.0.0: uninstall the old version first (1.0.1 and later use a new signing key, so local configurations will be erased).

## Build

```powershell
# Kotlin/Compose changes only
./build-apk.ps1

# First build, or after updating the kernel: cross-compile both .so files, then package
./build-apk.ps1 -BuildKernel

# Signed release build (requires keystore.properties)
./build-apk.ps1 -Release
```

CI runs on `windows-latest`: it fetches EasyTier at a pinned commit, applies the kcp-sys patch, cross-compiles the kernel and builds the APK.

<details>
<summary>Cross-compilation notes (pitfalls we hit)</summary>

1. `kcp-sys` lacks the NDK sysroot for Android targets, so bindgen cannot even find `<stddef.h>`. The patch lives in `patches/` and is applied automatically by the build script.
2. EasyTier ships its own `rust-toolchain.toml`, which switches to a pinned toolchain that has no Android target; override it with `RUSTUP_TOOLCHAIN=stable` during the build.
3. NDK versions must match: CI runners may preinstall a newer NDK, so the build pins 27.2.
4. The config field is `instance_name`; a typo silently falls back to `default`, which looks like “the kernel started but never gets an address”.
5. `collectNetworkInfos` returns `{"map": {instanceName: {"my_node_info": {"virtual_ipv4": …}}}}`.
6. The notification-permission callback must not call back into its caller, otherwise an already-granted permission self-loops and `startVpn()` is never reached.
7. The editor draft must be Compose state; a plain data class does not trigger recomposition and the UI looks “unclickable”.

</details>

## Known limitations

- Only the mesh subnet is routed. Apps that need full-tunnel proxying must be selected in “Per-app proxy”
- Background survival depends on vendor power management; set BinTier to “No restrictions” and enable “Always-on VPN”
- SOCKS5 proxy mode listens on `127.0.0.1` only; applications must support configuring a proxy themselves
- The kernel version is bundled with the APK; there is no desktop-style “kernel center”
- Phone screen sharing is view-only unless you separately enable accessibility and the per-share control switch; apps marked `FLAG_SECURE` appear black. Both viewer and phone-sharing HTTP traffic are unencrypted, so use them only on a trusted EasyTier virtual LAN

## Roadmap

- [ ] Diagnostic bundle export (logs and state in one archive)
- [ ] Connect on boot
- [ ] Per-member invites and QR codes
- [ ] Cross-platform configuration export and import

## Documentation

- [English wiki](https://github.com/houdun-binge/BinTier-For-Android/wiki) — getting started, features, configuration reference, architecture, privacy, building and FAQ
- 简体中文 wiki: [GitHub](https://github.com/houdun-binge/BinTier-For-Android/wiki/%E9%A6%96%E9%A1%B5) / [Gitee](https://gitee.com/Ru_Liu/BinTier-For-Android/wiki)
- Wiki source (English): [wiki-en/](wiki-en)
- Development handoff and agent guide: [AGENTS.md](AGENTS.md)
- Code review reports (Chinese): [docs/code-review-2026-12-13.md](docs/code-review-2026-12-13.md) and [docs/code-review-2026-12-12.md](docs/code-review-2026-12-12.md)

## License

Released under the [Apache-2.0](LICENSE) license, including an explicit patent grant, so it can be used in commercial projects.

Third-party components bundled in the distribution (EasyTier kernel, ZXing, AndroidX / Compose, etc.) are covered by their respective upstream licenses; see [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
