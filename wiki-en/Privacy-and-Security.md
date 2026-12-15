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
| Services / members / server book / per-app settings | SharedPreferences `bintier_app` (`app_data`) | Same Keystore key |
| Onboarding flag, theme mode, app language | SharedPreferences `bintier_app` | Plain values, no secrets |
| Downloaded update APK | `cache/updates/` | Plain file, used only for installation |
| Runtime log | In memory only | Lost when the process exits |

Encryption details:

- Algorithm: AES-256-GCM (`AES/GCM/NoPadding`), 128-bit authentication tag.
- Key: generated inside the Android Keystore with alias `bintier_config_key`; it is not exportable.
- Storage format: a random 12-byte IV prefix followed by the ciphertext, Base64-encoded.
- `android:allowBackup="false"`: the app data is excluded from Android backup, so the encrypted blob is not copied to cloud backups.

The Keystore key is non-exportable. On devices with a hardware-backed Keystore it is protected by the TEE/StrongBox; when hardware backing is unavailable, the platform falls back to a software Keystore. Root access weakens the device's security model in general, and a rooted device should not be treated as a trusted environment for secrets.

## Permissions and why they are needed

| Permission | When it is used |
| --- | --- |
| `INTERNET` | Connecting to peers/relays and fetching update metadata |
| `ACCESS_NETWORK_STATE` | Detecting default-network changes to trigger reconnects |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Keeping the mesh connection alive with a visible notification |
| `POST_NOTIFICATIONS` | Showing the connection status and live rates (Android 13+) |
| `QUERY_ALL_PACKAGES` | Listing installed apps for the per-app proxy picker |
| `CAMERA` | QR scanning only; requested by the scanner when used |
| `REQUEST_INSTALL_PACKAGES` | Launching the system installer after an in-app update download |

`QUERY_ALL_PACKAGES` is sensitive on Google Play: publishing there would require a declared justification. The app uses it solely to render the per-app selection list; the list never leaves the device.

The VpnService itself requires system consent. Android shows its own VPN authorization dialog on the first connection; BinTier cannot bypass it, and declining simply means no TUN connection is created.

## Outbound connections

The app initiates only these connections:

1. **Mesh traffic** to the peers and relays in your configuration.
2. **Update checks** against two public APIs:
   - `https://gitee.com/api/v5/repos/Ru_Liu/BinTier-For-Android/releases/latest`
   - `https://api.github.com/repos/houdun-binge/BinTier-For-Android/releases/latest`
3. **Service probes**: a TCP connect test to each saved service while connected (every 20 s).
4. **Address-book probes**: a TCP connect test to saved relay URIs while the Servers tab is open (every 20 s).

There are no other outbound requests. When disconnected, the service probes stop and no worker threads stay resident; the address-book probes still run while the Servers tab is open.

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
