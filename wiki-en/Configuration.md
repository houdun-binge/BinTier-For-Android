# Configuration Reference

This page describes how BinTier stores configurations, how invite links are encoded, and what every field in the instance editor maps to in the generated TOML.

## Where configurations live

All data stays in the app's private storage and is removed when the app is uninstalled.

| Data | Storage | Protection |
| --- | --- | --- |
| Saved networks (including secrets) | SharedPreferences `bintier`, key `cfg_blob` | AES-256-GCM with an Android Keystore key (`bintier_config_key`) |
| Services, members, server book, per-app settings | SharedPreferences `bintier_app`, key `app_data` | Same Keystore key |
| Onboarding flag, theme mode, app language | SharedPreferences `bintier_app` | Plain values (no secrets) |
| Downloaded update APK | `cache/updates/` | Plain file, only used for installation |

The encrypted blob is a JSON document `{"nets": [{"id", "name", "toml"}], "selected": "id"}`. The 12-byte AES-GCM IV is stored as a prefix of the Base64 blob. Network IDs are `name#<hash>`; importing a network with an existing name replaces it.

## Invite links

BinTier accepts two URL schemes: `bin://` and `bineasytier://` (an alias). The rest of the URL is an unpadded Base64URL-encoded JSON object.

### Payload fields

| Field | Meaning |
| --- | --- |
| `v` | Format version; the Android app writes `1` |
| `name`, `network_name` | Network name (the importer requires `network_name`) |
| `secret` | Optional network secret |
| `peers` | Array of peer URIs, for example `tcp://relay.example.com:11010` |
| `kind` | `tun` for normal mesh instances |
| `dhcp` | Whether the virtual address is assigned by DHCP |
| `listeners` | Object with `tcp`, `udp`, `wg` ports and a `ws` flag |
| `proxy_networks` | Array of CIDRs to proxy into the mesh |

The Android importer currently uses only `network_name`, `secret` and `peers`; the other fields are emitted when sharing and kept for compatibility with the desktop app. When the phone imports a link it generates a TOML instance with:

```toml
instance_name = "android"
hostname = "android"
dhcp = true
listeners = []

[[peer]]
uri = "tcp://…"

[network_identity]
network_name = "…"
network_secret = "…"

[flags]
latency_first = true
private_mode = true
encryption_algorithm = "aes-gcm"
```

When sharing a saved network, the app builds the link from the stored TOML: it reads `network_name`, `network_secret` and every `uri` peer, and writes `v=1`, `kind="tun"`, `dhcp=true`, zero listeners and an empty `proxy_networks` array. The QR code contains exactly this link.

### Security checks on import

- Only `bin://` and `bineasytier://` URLs with a `//` separator are accepted from external apps. An opaque `bin:<raw TOML>` URI is rejected.
- An external invite never imports silently. It opens a confirmation dialog showing the network name, peer count, proxy count, an overwrite warning and a source warning.
- A link that has already been confirmed is not re-processed when the activity is recreated. Cancelling does not mark it as consumed, so the user can try again.
- Invalid links or links without a network name are rejected; the confirmation button stays disabled.

### Raw TOML import

The “Import network” dialog also accepts TOML. The text must contain `network_name`. BinTier removes any `instance_name` / `inst_name` line and prepends `instance_name = "android"`, so a configuration exported from a desktop instance can be imported without name collisions.

## Instance editor and TOML mapping

The editor writes a TOML file that the EasyTier kernel consumes. Only non-default values are written for flags, which keeps configurations short and compatible with the desktop defaults.

### Basic fields

| Editor label | TOML key | Notes |
| --- | --- | --- |
| Name (名称) | `hostname` | Defaults to `android` when blank |
| `network_name` | `[network_identity] network_name` | Required; used as the display name |
| Secret (密钥) | `[network_identity] network_secret` | Prefilled from the config; if cleared, no secret is written |
| DHCP / manual (自动分配 / 手动指定) | `dhcp = true` or `ipv4 = "…"` | DHCP by default |
| Mesh mode (组网模式) | top-level `socks5` and `[flags] no_tun` | See below |

### Mesh modes

| Mode | Generated configuration |
| --- | --- |
| TUN mesh (TUN 组网) | No `socks5`; `no_tun` absent/false. Creates a TUN device and routes the mesh subnet. |
| No-TUN proxy (无 TUN 代理) | `socks5 = <port>` at the top level and `no_tun = true`. Opens a loopback SOCKS5 listener; no VPN consent is required. |
| Relay only (仅中转) | `no_tun = true`, no SOCKS5. The instance forwards traffic for others but does not join the data plane. |

### Servers and proxy networks

- **Servers** (服务器地址): one URI per line, written as repeated `[[peer]]` blocks with `uri = "…"`.
- **Proxy networks** (代理网段): one CIDR per line, written as repeated `[[proxy_network]]` blocks with `cidr = "…"`. These CIDRs become additional TUN routes when connected.

The server picker pulls entries from the Servers tab and de-duplicates them.

### Listeners

| Editor field | Generated listener |
| --- | --- |
| TCP listen | `tcp://0.0.0.0:<port>` |
| UDP listen | `udp://0.0.0.0:<port>` |
| WireGuard (`0 = off`) | `wg://0.0.0.0:<port>` when > 0 |
| WebSocket listen | `ws://0.0.0.0:<port>` when enabled |

No listeners produce `listeners = []`. The two switches in the same section (`latency_first`, `private_mode`) are written to `[flags]`.

The TOML parser accepts hand-written forms too: multi-line arrays, single-line arrays, comma-prefixed lines, comments, and IPv6 listener hosts such as `[::1]:11010`. The port is read from the last colon after `]`.

### Advanced settings

**Transport** (传输协议)

| Field | TOML / default |
| --- | --- |
| Enable encryption | `[flags] enable_encryption = true` |
| Encryption algorithm | `[flags] encryption_algorithm = "aes-gcm"` (written only if different) |
| Default protocol | `[flags] default_protocol = "tcp"` (written only if different) |
| KCP proxy | `enable_kcp_proxy = true` |
| Disable KCP input | `disable_kcp_input = false` |
| QUIC proxy | `enable_quic_proxy = false` |
| Disable QUIC input | `disable_quic_input = false` |
| Disable QUIC relay | `disable_relay_quic = false` |
| Relay foreign KCP | `enable_relay_foreign_network_kcp = false` |
| Relay foreign QUIC | `enable_relay_foreign_network_quic = false` |

**P2P**

| Field | Default |
| --- | --- |
| P2P only | `p2p_only = false` |
| Need P2P | `need_p2p = false` |
| Lazy P2P | `lazy_p2p = false` |
| Disable P2P | `disable_p2p = false` |
| Disable UDP hole punching | `disable_udp_hole_punching = false` |
| Disable TCP hole punching | `disable_tcp_hole_punching = false` |
| Disable UPnP | `disable_upnp = false` |
| Disable symmetric-NAT punching | `disable_sym_hole_punching = false` |
| Relay all peer RPC | `relay_all_peer_rpc = false` |
| Physical NIC only | `bind_device = true` |

**Performance & system**

| Field | TOML / default |
| --- | --- |
| Multi-threading | `multi_thread = true` |
| User-space stack | `use_smoltcp = false` |
| No TUN | `no_tun` — derived from the mesh mode in the generated TOML; the advanced toggle is present but the mode selection is authoritative |
| IPv6 | `enable_ipv6 = true` |
| MTU | `[flags] mtu = 1380`; values outside 576–1500 fall back to 1380 |
| TUN device name | `[flags] dev_name = "…"` (blank = random) |

**Network services**

| Field | Default |
| --- | --- |
| Exit node | `enable_exit_node = false` |
| System forwarding | `proxy_forward_by_system = false` |
| Magic DNS | `accept_dns = false` |
| Relay network whitelist | `relay_network_whitelist = "*"` (written only if not `*`) |

**Secure mode**

```toml
[secure_mode]
enabled = true
local_private_key = "…"
```

The section is written when secure mode is enabled or a private key is present. The key field is Base64; blank means the kernel generates one.

## Per-app proxy

Per-app selection is not part of the TOML. It is stored in `bintier_app` as:

- `perAppMode`: `"all"` or `"selected"`
- `allowed`: an array of package names

When the TUN device is built, selected mode calls `addAllowedApplication` for each checked package plus BinTier itself; all mode leaves BinTier inside the VPN. Keeping the app itself inside the VPN is what lets the in-app remote desktop viewer and service probes reach the EasyTier subnet — with the default routes (mesh subnet and proxy CIDRs only) its other traffic still uses the system default network. Changing the selection requires reconnecting.

## Services, members and servers

These are local conveniences; they are not sent to the kernel and not included in invites:

- **Services**: id, name, URL, note, type (`auto` / `http` / `https` / `rdp` / `ssh` / `smb`).
- **Members**: id, name, role (a free-form label; no access control).
- **Servers**: id, URI, note.

All three lists are stored in the encrypted `app_data` JSON blob.

## Compatibility notes

- The desktop BinTier and the Android app share the `bin://` link format, so invites can be imported in both directions.
- Android instances always use `instance_name = "android"` to avoid colliding with a desktop instance name.
- Importing a network with an existing name replaces the old configuration completely.
- Removing a network deletes its secret from the device; there is no undo.
