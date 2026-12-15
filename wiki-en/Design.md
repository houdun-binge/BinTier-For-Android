# Design

The goal is not “many features”; it is “open it and you know what to do”.

## Visual language

The app uses a Material You-inspired system: a gray background so white cards have depth, large rounded cards, soft colored icon bubbles and pill-shaped primary buttons. Since 1.0.1 the same system has a dark-gray counterpart — not pure black.

| Element | Light | Dark | Why |
| --- | --- | --- | --- |
| Background | `#F7F8FA` | `#121316` | White cards need a tinted backdrop; a pure-white background flattens the hierarchy |
| Card surface | `#FFFFFF` | `#1E1F24` | Cards are the primary grouping device |
| Primary text | `#1F1F1F` | `#E8EAED` | High contrast without pure black/white |
| Secondary text | `#5F6368` | `#9AA0A6` | One secondary level is enough |
| Divider | `#E8EAED` | `#3C4043` | Quiet separation |
| Accent | `#1A73E8` | `#8AB4F8` | Only for primary actions and current state |
| Accent soft | `#D3E3FD` | `#1E3050` | Selected pills, icon bubbles |
| Success | `#1E8E3E` | `#81C995` | Connected, online |
| Danger | `#B3261E` | `#F28B82` | Failed, offline, destructive actions |
| Warning | `#B26A2A` | `#F5B26B` | Secret-in-link warning |
| Track | `#F1F3F4` | `#2A2B30` | Metric backgrounds, log panel |

Icon tints come in four soft palettes — blue, green, purple and orange — selected by hashing the item's name. The same network or service therefore always gets the same color.

## Shape and type

| Token | Value |
| --- | --- |
| Card corner radius | 28 dp |
| Dialog corner radius | 28 dp (16 dp text fields) |
| Pill radius | 50% |
| Shapes | 8 / 12 / 20 / 28 / 32 dp |
| Headline | 26 sp regular |
| Title large / medium | 20 sp / 16 sp medium |
| Body large / medium / small | 15 / 14 / 12 sp |
| Button label | 15 sp medium |
| Rates, addresses, logs | Monospace |

Two text colors are used for hierarchy; a third gray is only used for disabled or muted states.

## How status is expressed

Status is conveyed by color and shape first, text second:

- **Connected** — green chip “Connected” (已连接); green dot for online services.
- **Connecting / downloading** — blue, with a determinate progress bar; no blinking.
- **Failed** — red chip, one line of cause, and a retry button.
- **Not probed / not connected** — neutral gray, deliberately calm.

Reachability dots follow the same rule: green = reachable, red = unreachable, gray = not tested or not testable.

## Empty states

An empty state is not “no data”; it is “what to do next”:

- No network → “No network yet. Import the desktop invite first.” (还没有网络) plus a “Go import” button.
- No services → explain what service cards are, then offer “Add service” (添加服务).
- No members → explain what the member book is for.
- No devices in the detail screen → suggest sending an invite or starting a desktop peer.

## Interaction feedback

- Every action leaves a trace: copied, imported, switched networks — all written to the runtime log.
- Destructive actions ask twice: removing a network warns that its configuration and key will be deleted.
- Buttons that cannot work yet are disabled (for example, importing an invite with no valid network name) instead of reporting an error after the tap.
- Back navigation peels layers: overlay → home tab → exit, instead of dropping straight to the launcher.
- Taps are idempotent where it matters: disconnect ignores repeated taps while idle.

## Theming

- Three modes: follow system, light, dark.
- The choice is persisted and applied on the next launch.
- Before Compose draws its first frame, the window background is set to the resolved theme color, so dark mode does not flash white on startup.
- Status-bar and navigation-bar icon contrast follows the theme.
- The QR card is always white with fixed dark text; it must remain scannable regardless of theme.

## Performance

- Kernel information is merged and refreshed every 2 seconds; only affected Compose state is updated.
- The traffic chart keeps 90 points (3 minutes at 2 s).
- Disconnecting stops all polling; no worker or probe thread stays resident.
- Service probing runs only while connected; address-book probing runs only while the Servers tab is visible (the coroutine is cancelled when the screen leaves composition).
- Icon bitmaps are decoded once on `Dispatchers.IO` and cached in Compose state.
- Long lists (per-app selection) use `LazyColumn`.

## Accessibility and ergonomics

- Primary buttons are 50–52 dp tall; list rows and toggles are comfortably tappable.
- Text does not drop below 11 sp (logs) or 12 sp (metadata), and most body text is 14–15 sp.
- Color is never the only signal: status chips carry text labels, and probe states pair a dot with a word.
- The UI ships in Simplified Chinese and English, defaults to Simplified Chinese regardless of the system language, and can be switched to English in Settings → Language; this wiki uses the English labels and quotes the Chinese labels where useful.
