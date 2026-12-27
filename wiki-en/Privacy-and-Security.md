# Privacy and Security

## What is not collected

There is no account, no telemetry, no crash-reporting service and no advertising SDK. The app does not upload:

- network names, secrets or virtual addresses,
- members, services or the server address book,
- runtime logs or diagnostics.

## Where data lives

Everything is in the app's private storage and is removed on uninstall.

| Data | Location | Protection |
| --- | --- | --- |
| Network configurations and secrets | SharedPreferences `bintier` (`cfg_blob`) | AES-256-GCM, key in Android Keystore |
| Services / members / server book / per-app settings / remote-desktop viewer preferences | SharedPreferences `bintier_app` (`app_data`) | Same Keystore key |
| Screen-share code, session cookie, links and viewer count | In memory only | Lost when sharing stops or the process exits |
| Onboarding flag, theme mode, app language | SharedPreferences `bintier_app` | Plain values, no secrets |
| Downloaded update APK | `cache/updates/` | Plain file, used only for installation |
| Runtime log | In memory only | Lost when the process exits |

Encryption details:

- Algorithm: AES-256-GCM (`AES/GCM/NoPadding`), 128-bit authentication tag.
- Key: generated inside the Android Keystore with alias `bintier_config_key`; it is not exportable.
- Storage format: a random 12-byte IV prefix followed by the ciphertext, Base64-encoded.
- `android:allowBackup="false"`: the app data is excluded from Android backup, so the encrypted blob is not copied to cloud backups.

The Keystore key is non-exportable. On devices with a hardware-backed Keystore it is protected by the TEE/StrongBox; when hardware backing is unavailable, the platform falls back to a software Keystore. Root access weakens the device's security model in general, and a rooted device should not be treated as a trusted environment for secrets.

Remote-desktop hosts and access codes are not written to `AppStore`, configuration files or logs. The access code lives only in the current process while the connection form or viewer is open and is discarded when the process exits. Only the frame-rate cap and data-saver preference are persisted.

For phone screen sharing, the random six-character code, session cookie, current links and viewer count exist only in memory. The host service never writes captured frames to disk. Opening `/t/<code>` exchanges the code for an HttpOnly, session-only cookie and redirects to `/`; the generated viewer page does not contain the code.

## Permissions and why they are needed

| Permission | When it is used |
| --- | --- |
| `INTERNET` | Connecting to peers/relays and fetching update metadata |
| `ACCESS_NETWORK_STATE` | Detecting default-network changes to trigger reconnects |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Keeping the mesh connection alive with a visible notification |
| `FOREGROUND_SERVICE_MEDIA_PROJECTION` | Keeping an explicitly authorized screen-sharing session alive with a visible notification |
| `POST_NOTIFICATIONS` | Showing the connection status and live rates (Android 13+) |
| `QUERY_ALL_PACKAGES` | Listing installed apps for the per-app proxy picker |
| `CAMERA` | QR scanning only; requested by the scanner when used |
| `REQUEST_INSTALL_PACKAGES` | Launching the system installer after an in-app update download |
| Accessibility service (optional, not a runtime permission) | Sending touch gestures, system navigation, and text into the focused input field only when enabled manually in system settings and allowed for the current share |

`QUERY_ALL_PACKAGES` is sensitive on Google Play: publishing there would require a declared justification. The app uses it solely to render the per-app selection list; the list never leaves the device.

The VpnService itself requires system consent. Android shows its own VPN authorization dialog on the first connection; BinTier cannot bypass it, and declining simply means no TUN connection is created.

### Screen sharing and remote control

Android requires fresh user consent through its MediaProjection dialog every time phone sharing starts. While active, a foreground notification states whether the session is view-only or has remote control enabled and offers a **Stop sharing** action. Stopping the session or a system cancellation immediately closes the local server, releases the virtual display and image reader, releases MediaProjection and clears the in-memory code and state.

Remote control is off by default and requires two separate user actions: enable BinTier's accessibility service in Android settings, then enable the per-share **Allow remote control** switch. The service declares `canPerformGestures` and `canRetrieveWindowContent`; the latter is used only to locate the currently focused input node so the viewer's text can be written into it. It dispatches taps, swipes/long-presses, Back/Home/Recents, full-text replacement of the focused field (max 2048 Unicode code points, empty clears it), and IME Enter on Android 11+. The service never reads, logs, or uploads field or screen text, does not inspect unrelated apps' UI trees, and cannot unlock hidden controls. Viewer text is sent over the same HTTP session and kept only in memory. Disabling the service or turning the switch off invalidates control immediately, and the switch is never persisted.

The phone endpoint serves BinTier's own page without external scripts or CDNs. It listens only on the EasyTier virtual LAN interface and rejects peers outside the connected tunnel subnet; no public service is used. Content marked `FLAG_SECURE` is captured as black, and screen frames are never recorded to storage.

## Outbound connections

The app initiates only these connections:

1. **Mesh traffic** to the peers and relays in your configuration.
2. **Update checks** against two public APIs:
   - `https://gitee.com/api/v5/repos/Ru_Liu/BinTier-For-Android/releases/latest`
   - `https://api.github.com/repos/houdun-binge/BinTier-For-Android/releases/latest`
3. **Service probes**: a TCP connect test to each saved service while connected (every 20 s).
4. **Address-book probes**: a TCP connect test to saved relay URIs while the Servers tab is open (every 20 s).
5. **Remote desktop viewer**: direct HTTP(S) and WebRTC traffic to the desktop address entered by the user while the viewer is open. The embedded upstream viewer may also fetch its localization files from `https://dl.tailremote.com`; no BinTier account or telemetry data is sent.

There are no other outbound requests. When disconnected, the service probes stop and no worker threads stay resident; the address-book probes still run while the Servers tab is open.

When the phone is the controlled endpoint, it accepts inbound HTTP connections only from peers inside the connected EasyTier virtual LAN and only after a viewer opens the one-time link. It does not initiate any outbound connection for screen sharing, and sharing stops when the EasyTier connection ends.

## Update integrity

- Update metadata and APK downloads use HTTPS.
- The download is rejected if the size does not match the release metadata, and if the channel provides a SHA-256 digest (GitHub does), the file must match it. A mismatch deletes the file and reports an error instead of handing it to the installer.
- The APK must be signed by the same key as the installed app. Android refuses to install an update with a different signature, so a compromised download server cannot silently replace the app.
- Installing still requires the system installer and, on first use, the “install unknown apps” permission.

Release signing certificate SHA-256:

```
6e23dc301e275774e419e506ccee6910fba1dd68ff81254b96786e64db32ac60
```

## Invite-link trust model

A `bin://` link can contain the network secret. Anyone who obtains the link can join the network, so:

- share it only with people you trust,
- do not post it in public groups or screenshots,
- the desktop side includes the secret only when “include network secret” is enabled; if it is off, the recipient still needs the secret.

Because BinTier registers an exported `MainActivity` for `bin://` / `bineasytier://` links (required for Android deep links), any app can send such an intent. The app defends against silent imports:

- only canonical `scheme://…` URIs are accepted; opaque `bin:<raw TOML>` URIs are rejected,
- every external invite opens a confirmation dialog that names the network, shows its size, warns about overwriting an existing network and reminds the user to verify the source,
- confirming a link marks it as consumed so activity recreation does not replay it,
- cancelling leaves the link importable, so a mistaken cancel is recoverable.

Invites pasted manually go through the same parser but are already an explicit user action.

## What the VPN can see

BinTier only installs routes for the mesh subnet and the configured proxy CIDRs. Ordinary internet traffic does not enter the TUN device (unless an app is covered by a route/selection). The kernel can see the mesh traffic it carries, as any VPN client can; it is not a general-purpose traffic monitor and there is no analytics pipeline.

The foreground notification shows the network name and live rates. Android lets users hide notification content or mute the channel if that is a concern.

## Deleting data

- **Remove a network**: deletes its configuration and secret from the device immediately; the confirm dialog warns that this cannot be undone.
- **Uninstall the app**: removes all configurations, keys, service/member/server lists and cached update files.
- There is no server-side copy to delete, because there is no server-side account.

## Residual risks

- Logs contain network names and addresses; they are visible to anyone with the unlocked device and access to the Settings screen.
- A rooted or compromised device can weaken Keystore guarantees; treat the phone as part of the trust boundary.
- The current release has no certificate pinning for update checks; HTTPS plus APK signature continuity is the protection.
- Removing or sharing a network is not a revocation mechanism. To actually revoke access, rotate the network secret (edit the configuration and enter a new secret), then redistribute the new invite.
- A remote desktop served over plain HTTP is not encrypted on the LAN: screen contents, the access code and input can be observed by a network attacker. Use an HTTPS share or a trusted EasyTier network. WebView certificate errors cancel the connection and are never bypassed.
- Phone screen sharing also uses plain HTTP. Anyone able to observe the trusted network can read frames or input; the six-character code and HttpOnly session cookie reduce accidental exposure but do not encrypt traffic. Use it only on a trusted EasyTier virtual LAN, and stop sharing when finished.
