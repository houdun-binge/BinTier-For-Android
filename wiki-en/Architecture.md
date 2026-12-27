# Architecture

BinTier Android is a thin, single-module Kotlin app around the EasyTier mesh kernel. The kernel runs **inside the app process** through JNI; there is no separate kernel service or daemon.

```
┌──────────────────────────────────────────────────────────┐
│ Compose UI (shell tabs + NavHost secondary screens)      │
│        │ collects immutable state                        │
│ MainViewModel / UiState (StateFlow)  EtState (process)   │
│        │                                                 │
│ ConfigStore / AppStore (Keystore-encrypted storage)      │
│        │ Intents (START / STOP / RESTART)                │
│ EasyTierVpnService (VpnService, foreground service)      │
│        │ JNI                                              │
│ libeasytier_android_jni.so  →  EasyTier kernel (in-proc) │
│        │ TUN fd                                           │
│ Android VpnService TUN device                             │
└──────────────────────────────────────────────────────────┘
```

## Modules

| File | Responsibility |
| --- | --- |
| `MainActivity.kt` | Single activity, bottom-tab shell, Navigation Compose host, dialogs, VPN/notification consent, deep-link handling, debug intents |
| `Routes.kt` | `@Serializable` typed routes for secondary pages; the five bottom tabs stay shell state |
| `HomeScreen.kt`, `NetworksScreen.kt`, `ServicesScreen.kt`, `ServersScreen.kt`, `SettingsScreen.kt` | The five tab screens |
| `MainViewModel.kt` / `UiState.kt` | `AppUiState` and `ConnectionUiState` StateFlows, persistence-backed actions, server-probing lifecycle |
| `EtState.kt` | Process-shared Compose state written by the VPN service and view models |
| `AppLanguage.kt` | In-app language selection (Simplified Chinese default, English optional) and localized `Context` helpers |
| `NewNetworkScreen.kt` | Scenario wizard for creating an instance |
| `EditScreen.kt` / `InstanceEditor.kt` | Full editor and the TOML parser/renderer |
| `DetailScreen.kt` | Traffic chart, node list and kernel events |
| `PerAppScreen.kt` / `PerAppViewModel.kt` | Per-app proxy selection and cached app list |
| `Onboarding.kt` | First-run onboarding flow |
| `QrScreen.kt` | Invite QR generation |
| `RemoteDesktop.kt` | TailRemote-compatible address/token parsing, same-origin checks, `RemoteLanScope` subnet/node target validation, viewer preferences and init script |
| `RemoteDesktopScreen.kt` | LAN remote desktop connection form and origin-restricted WebView viewer |
| `RemoteDesktopHostScreen.kt` | Phone screen-sharing controls, links, viewer count and optional accessibility gate |
| `RemoteShare.kt` | Share state, one-time code/session auth, request and input validation, capture-size rules |
| `RemoteShareServer.kt` | Loopback/LAN HTTP server, MJPEG frame hub and gated input endpoint |
| `RemoteSharePage.kt` | Self-authored viewer page served by the phone endpoint |
| `RemoteShareNetwork.kt` | Local IPv4 interface discovery for share links |
| `ScreenShareService.kt` | MediaProjection foreground service, ImageReader/JPEG capture and lifecycle cleanup |
| `RemoteControlAccessibilityService.kt` | Optional accessibility service that injects gestures, system navigation, and text into the focused input field |
| `UpdateScreen.kt` / `UpdateViewModel.kt` / `UpdateChecker.kt` | Dual-channel update check, download and install |
| `EasyTierVpnService.kt` | Connection lifecycle, TUN, reconnect, monitoring, probing |
| `com/easytier/jni/EasyTierJNI.kt` | JNI declarations for the EasyTier kernel |
| `Invite.kt` | `bin://` invite parsing/generation and TOML construction |
| `ConfigStore.kt` / `Secure.kt` | Encrypted network storage (`Secure` + `ConfigStore`) and app data (`AppStore`) |
| `Probe.kt` | TCP reachability probe for the address book |
| `Theme.kt`, `Components.kt`, `MotionModifiers.kt`, `Previews.kt` | Design tokens, shared composables, motion helpers and previews |

Remote desktop is deliberately split between pure JVM-testable rules and a thin Compose shell. `RemoteDesktopTarget` stores the validated target only in the process-wide `EtState` session; `MainViewModel` opens and closes that session, and `AppStore` persists only frame-rate/data-saver preferences. `EtState.virtualCidr` holds the connected tunnel address (`ip/prefix`) and `EtState.lanScope` builds a `RemoteLanScope` from it plus the session nodes; both the viewer (before opening a session) and the phone share endpoint (when accepting connections and listing links) require that scope, so remote desktop is unavailable when disconnected or in SOCKS5 proxy mode and cannot reach other LANs or public addresses. The viewer injects its quality settings through AndroidX WebKit's document-start script API when available and falls back to injection in `onPageStarted`. WebView navigation is limited to the selected scheme, host and port; cleartext is allowed at application level because a LAN share normally serves its viewer over HTTP.

The controlled-endpoint path is separate from the desktop viewer. `ScreenShareService` owns a `MediaProjection`, a `VirtualDisplay` and an `ImageReader`; only the newest frame is converted to JPEG, with one-second idle caching when nobody is watching and roughly 8 fps while viewers are connected. `RemoteShareServer` exposes the self-authored `RemoteSharePage` HTML, an MJPEG stream, status JSON and input POSTs, and its `allowClient` filter accepts only local/remote addresses inside the EasyTier subnet. A random six-character code is exchanged for an in-memory HttpOnly session cookie. `controlEnabled` defaults to false: input requests are rejected until the Activity has recorded a manual per-share enable and `RemoteControlAccessibilityService.isReady()` is true. The accessibility service declares `canPerformGestures` and `canRetrieveWindowContent`; window content is queried only to locate the currently focused input node for text input and IME Enter, and the service never reads, logs, or uploads text. Input is limited to normalized tap/swipe gestures, Back/Home/Recents, replacing the focused field's text (up to 2048 Unicode code points), and IME Enter on Android 11+. Rotation recreates the capture target, and stop, failure, service destruction, system projection cancellation or losing the EasyTier connection all release the server, display, reader and projection. `MainViewModel` watches `connection` and stops sharing or closes the viewer session when the tunnel is no longer connected.

## Connection lifecycle

`ACTION_START` (or a plain start) triggers `startAll()`:

1. Mark `running`, create the low-importance notification channel and call `startForeground`.
2. Set the UI state to “Connecting”, register a default-network callback.
3. Increment the session counter under `sessionLock` and start the `bintier-tunnel` worker.

The worker loop (`supervise`) calls `attemptConnect` and, on success, `watchConnection`:

1. Load the selected network TOML from `ConfigStore`.
2. Under the session lock: stop any existing kernel instance, then call `runNetworkInstance(config)`.
3. Resolve the instance name from `listInstances` (fallback: `instance_name` in the TOML).
4. **Proxy mode** (top-level `socks5 = <port>`): commit the connected state with address `127.0.0.1:<port>`, start probing, done.
5. **TUN mode**: poll `collectNetworkInfos` up to 40 times, once per second, until the instance reports a `virtual_ipv4` address and its proxy CIDRs.
6. Build a `VpnService.Builder`: session name `BinTier`, MTU from the config (576–1500, default 1380), the virtual address, a route for the mesh network address, one route per proxy CIDR, and per-app filtering.
7. Under the session lock: `establish()` the TUN, close any previous fd, store the new fd and call `setTunFd(instance, fd)`.
8. Commit the connected state (address, notification, log) and start the probe thread.

If any step fails, the worker logs the reason, sets a failure or retrying state and loops (with a delay from the second attempt onward).

## Concurrency and session model

STOP and RESTART can arrive while the worker is in the middle of native calls or TUN setup. The service uses a generation counter plus a lock:

- `session` is a volatile integer. START increments it; STOP/RESTART increment it too.
- Every worker checks `isActive(gen) = running && session == gen && !interrupted`.
- All native kernel mutations (`stopAllInstances`, `runNetworkInstance`, `setTunFd`, `closeTun`) and all state commits happen inside `synchronized(sessionLock)` with a generation re-check.
- STOP sets `running = false`, increments `session`, stops the kernel and closes the TUN **inside the lock**, then interrupts the worker and probe threads outside it.
- Old workers see a stale generation and exit without touching the new session. This prevents a restart from racing a previous kernel start, binding a stale TUN fd, or resurrecting the “Connected” notification.

## Reconnect and backoff

- The worker exits its watch loop when the kernel instance disappears (two consecutive 2 s checks) or when the network callback reports a default-network change.
- On failure, retry delay is `min(30 s, 2 s × attempt)`. The attempt counter resets after a successful connection.
- Backoff and probe sleeps are sliced into 200 ms chunks so `interrupt()` stops them promptly after STOP/RESTART.
- Changing the selected network while connected sends `ACTION_RESTART`; the service stops the old kernel and starts the new configuration serially.

## Network monitoring

The service registers `registerDefaultNetworkCallback`:

- The initial active network is recorded as a baseline, excluding VPN transports.
- `onAvailable` ignores VPN networks. The phone's own VPN becomes the system default network after connecting; treating that as a “network change” would trigger an endless reconnect loop. Only a genuinely different default network sets `networkChanged`.
- `onLost` ignores VPN networks. If the lost network is the current baseline, the callback checks whether it is still alive and whether the active network is a VPN (i.e. it was replaced by BinTier's own VPN). In that case it only clears the baseline; otherwise it sets `networkChanged`.
- A network change makes the watch loop leave “Connected”, show “Reconnecting”, and hand control back to the supervisor.

## Health, traffic and node data

Once connected, the watch loop wakes every 2 seconds:

- `collectNetworkInfos(10)` returns a JSON object whose `map` is keyed by instance name.
- The instance's `running` flag is checked; two consecutive misses mean the kernel died.
- Traffic counters (`rx_bytes` / `tx_bytes` summed over all peer connections) are sampled and divided by the elapsed time to produce upload/download rates. 90 samples are kept for the chart (3 minutes at 2 s).
- `routes` provides hostname, virtual IPv4, path latency and the `is_public_server` flag; `peers[].conns[]` provides tunnel type, `latency_us` and `loss_rate`, merged by `peer_id`.
- `events` keeps the last 30 kernel events, displayed newest first.

Protobuf JSON may use snake_case or camelCase; the parser accepts both. `uint64` values may arrive as strings and are parsed accordingly.

## Address book and service probing

- The address book probes only `tcp://` URIs with a TCP connect test (1.5 s timeout, default port 11010). Other protocols are reported as “unprobeable”, not “unreachable”. Probing runs when the Servers tab is visible and every 20 s while it stays open.
- Service reachability does the same for saved services (1.2 s timeout) every 20 s while connected, using the type's default port when the URL has none. Only a TCP handshake is performed; no application protocol data is sent.

## JNI surface

`libeasytier_android_jni.so` exposes (all `@JvmStatic external`):

| Method | Used by |
| --- | --- |
| `setTunFd(instance, fd)` | Bind the established TUN fd to the kernel instance |
| `runNetworkInstance(toml)` | Start a mesh instance from the config |
| `retainNetworkInstance(names)` / `stopAllInstances()` | Stop instances (`stopAllInstances` is the convenience wrapper) |
| `deleteNetworkInstance(name)` | Stop one instance |
| `collectNetworkInfos(max)` | Address, routes, peers, events, traffic stats |
| `listInstances(max)` | Resolve the running instance name |
| `parseConfig`, `getLastError` | Diagnostics |
| `startConfigServerClient` / `stopConfigServerClient` / `isConfigServerClientConnected` | Remote config client (not used by the current UI) |
| `callJsonRpc(service, method, domain, payload)` | Generic EasyTier RPC (not used by the current UI) |

`libeasytier_ffi.so` is the kernel's Rust FFI library loaded by the JNI layer.

## Threads

| Thread | Lifetime | Work |
| --- | --- | --- |
| Main/UI | App | Compose rendering, dialogs, user actions |
| `bintier-tunnel` | Start → stop/restart | Kernel start, TUN setup, watch loop, reconnect |
| `bintier-probe` | Connected → stop | TCP service probes every 20 s |
| `bintier-screen-capture` | Screen share active | ImageReader callbacks, frame conversion and JPEG encoding |
| `bintier-share-accept` | Screen share active | Accepts local HTTP connections |
| `bintier-share-http-*` | Per HTTP connection | Auth, status, gated input and long-lived MJPEG streams |
| Address-book probe | Servers tab visible | TCP relay probes every 20 s (Kotlin coroutine on `Dispatchers.IO`) |
| Update download | User taps download | HTTP download into `cache/updates/` |

Disconnecting interrupts all worker/probe threads, removes the network callback, zeroes rates and stops the foreground notification.

## Foreground notification

- Channel: `bintier_vpn`, name “Mesh status” (组网状态), importance low.
- ID `1001`, ongoing, no timestamp, single-alert.
- Title `BinTier` or `BinTier · <network>`; body shows state and live rates.
- Action: “Disconnect” (断开), which sends `ACTION_STOP` directly to the service.

The service is declared with `foregroundServiceType="specialUse"` and the subtype “Mesh VPN for user-owned networks”.

## Screen-sharing service

- Channel: `bintier_screen_share`, importance low.
- ID `1002`, ongoing, no timestamp, single-alert.
- Body says either “Sharing screen (view only)” or “Sharing screen with remote control enabled”; the action sends `ACTION_STOP`.
- Declared with `foregroundServiceType="mediaProjection"` and requires system MediaProjection consent on every start. `START_NOT_STICKY` prevents a restarted process from resurrecting an old capture session.
- `RemoteControlAccessibilityService` is exported only with the system `BIND_ACCESSIBILITY_SERVICE` permission, declares `canRetrieveWindowContent="true"` solely to locate the focused input field for text input, and becomes usable only after the user enables it in system settings.

## Development hooks

Debug builds accept adb extras on `MainActivity` (useful for layout screenshots):

```text
-e tab home|networks|services|servers|settings
-e screen perapp|detail|new|update|edit|qr|remote|remotehost
-e remote "http://host:7444/t/ABC123"   # open the desktop viewer directly
-e action connect|disconnect|restart|recreate|back
-e theme system|light|dark
-e language zh|en
-e seed 1                # insert sample services/servers/members
-ez trusted true         # skip the external-invite confirmation (debug only)
```

Release builds ignore all of them.

## Design constraints

- **One ABI**: only `arm64-v8a` is shipped, keeping the APK near 46 MB. x86_64 emulators cannot run the kernel build as packaged.
- **In-process kernel**: the app process hosts both UI and kernel. Force-stopping the app kills the mesh, but the foreground service plus notification keeps it alive under normal use.
- **Hand-rolled TOML**: the parser is intentionally tolerant and partial; it reads what BinTier and desktop BinTier emit rather than implementing the full TOML grammar.
- **Config is the source of truth**: the service reloads the selected TOML from encrypted storage on every (re)connect, so edits apply after a restart/reconnect.
