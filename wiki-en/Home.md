# BinTier For Android — English Wiki

**English** | [简体中文](首页)

Put your phone on your own virtual private network. It shares a subnet with your home computer and office servers — no public IP and no third-party relay provider required.

The desktop companion is [BinTier](https://github.com/houdun-binge/bintier). Both sides share the same network configuration and `bin://` invite links, so instances can be imported across platforms.

**Language note:** the app interface is Simplified Chinese. This wiki translates screen names and quotes the original labels where useful.

![Home screen](images/android-home.png)

**Current version:** v1.0.1 · **Requires:** Android 8.0 (API 26)+, arm64 · **License:** Apache-2.0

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
- **Permissions**: VPN consent on the first connection; the installed-app list for per-app proxy; the camera for QR scanning.

## What's new in 1.0.1

- **Dark theme** with three modes: follow system, light and dark. The dark palette uses a dark-gray background (`#121316`) instead of pure black.
- **New launcher icon**: a stacked-layer artwork with an adaptive gradient background.
- **Stability and security fixes**: connecting no longer triggers a reconnect loop when the VPN becomes the system default network; external `bin://` invites always require explicit confirmation before import; saving an edited instance no longer drops its listener ports.

> The 1.0.1 release uses a new signing key. If you are upgrading from 1.0.0, uninstall the old app first; local configurations will be erased. See [FAQ](FAQ#signature-mismatch-when-upgrading).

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