# Getting Started

This page takes you from a fresh install to a working connection.

![Onboarding](images/android-onboarding.png)

Screenshots in this wiki use the English interface. The app starts in Simplified Chinese regardless of the system language; switch to English in Settings → Language whenever you like.

## Prerequisites

At least one other device must already have a network running — for example the desktop BinTier with an instance such as `ccb` — and that device must be able to reach a public relay or connect directly to the phone.

The desktop side is [BinTier](https://github.com/houdun-binge/bintier). It shares the same `bin://` invite format, so invites work in both directions.

## Step 0: Install the APK

1. Download `BinTier-Android-1.0.2.apk` from [GitHub Releases](https://github.com/houdun-binge/BinTier-For-Android/releases) or [Gitee Releases](https://gitee.com/Ru_Liu/BinTier-For-Android/releases).
2. Allow “Install unknown apps” for the browser or file manager you use.
3. Install and open BinTier.

Requirements: Android 8.0 (API 26) or newer, arm64 only. The signing certificate SHA-256 is `6e23dc301e275774e419e506ccee6910fba1dd68ff81254b96786e64db32ac60`.

> Upgrading from 1.0.1? Install over the existing app; local configurations are kept. Upgrading from 1.0.0? Uninstall the old version first — 1.0.1 and later are signed with a new key, and the local configurations will be erased.

## Step 1: Get an invite from the desktop

In desktop BinTier, open the instance card and choose “Share”. Enable “include network secret”, and the dialog shows a QR code plus a `bin://` link.

- Scan the QR code with the phone, or
- Copy the link and send it to the phone, then paste it.

The link contains the network name, peer addresses and (optionally) the network secret. Treat it like a password.

## Step 2: Import on the phone

Open the **Networks** tab (网络) and pick one of these:

| Method | What to do |
| --- | --- |
| Scan | Tap “Scan to join” (扫码加入) and point the camera at the QR code. The first scan asks for camera permission. |
| Paste | Tap “Import network” (导入网络), paste the `bin://` link, then confirm. |
| Tap | Tap a `bin://` link in a chat app and open it with BinTier. The app shows a confirmation dialog before importing. |

The import dialog also accepts raw TOML, as long as it contains a `network_name`. Pasted TOML is normalized to use `instance_name = "android"` so it does not collide with a desktop instance name.

When a link arrives from another app, BinTier shows a confirmation dialog with:

- the network name,
- the number of server peers and proxy CIDRs,
- a warning if a network with the same name already exists (importing overwrites it),
- a reminder to verify the source before importing.

The “Import” button stays disabled if the link is invalid or has no usable network name. Cancelling is safe: tapping the same link again will prompt again.

After a successful import, the network appears in the list and is marked “Current network” (当前网络).

## Step 3: Connect

Go to **Home** (首页) and tap “Connect” (连接).

On the first TUN connection Android shows its VPN consent dialog — this is mandatory and BinTier cannot bypass it. On Android 13 and newer, the app also asks for notification permission so the foreground status can be shown. Both are one-time prompts.

Proxy-only instances (a top-level `socks5 = <port>` in the config) do **not** need VPN consent; they only open a loopback SOCKS5 listener.

Once connected:

- The home card shows the virtual address, live upload/download rates, device count and relay count.
- A persistent notification appears with the live rates and a “Disconnect” action.
- Tapping the status card opens the detail screen with online devices, relay servers, the traffic chart and kernel events.

## Step 4: Verify

The detail screen should list the other peer under “Devices” (设备). If the peer is a computer, you can `ping` the phone's virtual address from the computer, or open a private-LAN address from the **Services** tab (服务).

## Disconnect

Use the button on the home screen or the notification action. Disconnecting releases the TUN device and stops the kernel instance; the service's worker and probe threads exit.

## Next

- [Features](Features) — what each tab does
- [Configuration Reference](Configuration) — edit the instance and understand every field
- [FAQ](FAQ) — if something does not connect
