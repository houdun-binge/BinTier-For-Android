# BinTier Android UI/UX 审查与优化方案

- **日期**：2026-12-14
- **审查范围**：`app/src/main/java/dev/bintier/android/` 下的 Compose 界面、`Theme.kt`、`AndroidManifest.xml`
- **依据**：[ui-ux-pro-max-skill](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill) v2.15.0
  - `references/quick-reference.md`：10 类共 141 条 UX 规则
  - `references/pro-rules.md`：移动端专业 UI 规则与交付前清单
  - `data/stacks/jetpack-compose.csv`：52 条 Compose 规则
  - `data/app-interface.csv`：32 条 iOS / Android / RN 界面规则
  - `data/products.csv`、`styles.csv`、`colors.csv`、`typography.csv`
- **说明**：本机 Python 运行时不可用（Microsoft Store 别名无法执行），未运行 `search.py`；改为直接读取 skill 的 canonical CSV 与参考文档，按同一套规则逐条核对。对比度按 WCAG 2.x 公式实测。

---

## 0. 结论摘要

当前 UI 的整体方向是**正确的**：五个标签页、单一主操作、克制的配色、深色主题、清楚的空状态和确认弹窗，都符合 skill 中 Productivity Tool / Remote Work 类产品的推荐风格（Flat Design + Minimalism/Soft UI Evolution，冷静蓝 + 中性灰，状态指示优先）。

但距离「专业交付」还有几处硬伤，主要集中在：

1. **浅色主题对比度不达标**：绿色状态、灰色「未探测」、警告文字、部分蓝色文字低于 4.5:1；这是可访问性问题，不是审美问题。
2. **卡片与背景几乎融为一体**：浅色卡片/背景对比度仅 1.06，深色仅 1.13，且没有边框或阴影。
3. **异步操作缺少完整的反馈闭环**：连接中没有 loading/禁用，失败原因只写日志；导入/编辑校验失败会直接关窗或静默丢弃；复制、导入、保存成功也没有可见反馈。
4. **图标体系不统一**：返回、箭头、服务类型、场景选择大量使用 `←`、`›`、`◫`、`>_` 等文字字形，不是一致的矢量图标。
5. **响应式与表单细节不足**：没有平板/横屏适配、没有 IME 处理、固定高度按钮在 200% 字体下可能裁切、长表单没有吸底保存栏。

建议按 P0（1–2 天）→ P1（2–3 天）→ P2（3–5 天）推进；P0 完成后即可显著提升可访问性与「专业感」，不需要整体换风格。

---

## 1. 产品与风格定位

| 维度 | skill 推荐 | 当前项目 | 结论 |
| --- | --- | --- | --- |
| 产品类型 | Productivity Tool（#16）、Remote Work/Collaboration Tool（#21） | 组网工具，介于效率工具与远程协作之间 | 匹配 |
| 主风格 | Flat Design + Micro-interactions；Minimalism & Swiss；Soft UI Evolution | 浅灰底、白卡片、蓝色主色、28dp 大圆角、柔和图标圆 | 方向匹配，细节需收紧 |
| 配色 | 冷静蓝 + 中性灰 + 功能性状态色；深色模式用深底 + 状态色 | 浅色 `#F7F8FA`/白/`#1A73E8`；深色 `#121316`/`#1E1F24`/`#8AB4F8` | 保留品牌色，修正浅色对比度 |
| 字体 | Minimal Swiss（Inter）或 Developer Mono（JetBrains Mono + IBM Plex Sans） | Android 系统字体 + 数字/日志用 Monospace | 保持系统字体；中文不引入大体积字体包 |
| 反模式 | 复杂 onboarding、慢性能、颜色单独表意、emoji/文字字形当结构图标 | onboarding 简洁；状态有文字；但仍有文字字形图标 | 需修图标与颜色对比 |

**建议**：不要整体改成玻璃拟态、赛博朋克或纯黑 OLED 风格；当前「友好、克制、可信」的方向与产品匹配。优化重点是可访问性、层级、反馈和一致性。

---

## 2. 按 skill 优先级的审查结论

| 优先级 | 类别 | 结论 | 主要问题 |
| --- | --- | --- | --- |
| 1 | Accessibility | ⚠️ 需修 | 浅色对比度、选中/点击语义、状态 live region、图表文字替代 |
| 2 | Touch & Interaction | ✅ 基本通过 | Material 按钮/导航触控区达标；连接按钮缺 loading/禁用 |
| 3 | Performance | ✅ 基本通过 | 列表较小、无重动画；增长后需 LazyColumn；UpdateScreen 用裸线程 |
| 4 | Style Selection | ⚠️ 需修 | 文字字形图标、卡片分离不足、主操作层级不清 |
| 5 | Layout & Responsive | ⚠️ 需修 | 平板/横屏未适配、insets 可能重复、IME 未处理 |
| 6 | Typography & Color | ⚠️ 需修 | 浅色多处 <4.5:1；关键状态 12sp 偏小；行高未显式定义 |
| 7 | Animation | ⚠️ 偏弱 | 状态切换、展开/收起、页面覆盖层全部瞬切；无动效 token |
| 8 | Forms & Feedback | ❌ 需重点修 | 导入/编辑校验、错误保持、成功反馈、撤销、未保存保护 |
| 9 | Navigation Patterns | ✅ 基本通过 | 5 个底部标签 + 图标文字、返回逐级；缺状态保持与自适应导航 |
| 10 | Charts & Data | ⚠️ 需补 | 流量图无图例/轴标签/点击读数/屏幕阅读器摘要 |

---

## 3. P0：先修可访问性与关键反馈（1–2 天）

### P0-1 浅色主题文字对比度

实测（WCAG 2.x，正常文字要求 ≥ 4.5:1）：

| 场景 | 当前配色 | 对比度 | 结果 |
| --- | --- | --- | --- |
| 幽灵按钮文字（导入/扫码/新建） | `#1A73E8` on `#F7F8FA` | **4.24** | ❌ |
| 「已连接」状态 chip | `#1E8E3E` on `#DDF3E4` | **3.61** | ❌ |
| 「当前网络」「在线」绿色文字 | `#1E8E3E` on `#FFFFFF` | **4.21** | ❌ |
| 「未探测」「—」灰色文字 | `#B0B6BE` on `#FFFFFF` | **2.04** | ❌ |
| 二维码页警告文字 | `#B26A2A` on `#FFFFFF` | **4.21** | ❌ |
| 蓝色/绿色/橙色图标圆文字 | 各自 tint 前景 on tint 背景 | **3.43–3.61** | ❌（18–19sp 中等字重，未达大字号豁免） |
| 分隔线 / 卡片边界 | `#E8EAED` on `#FFFFFF`；`#FFFFFF` on `#F7F8FA` | 1.21 / 1.06 | 边界过弱 |
| 深色主题全部文字组合 | — | 5.35–13.65 | ✅ |

**修复建议（只改浅色 token，深色保持不变）**：

| Token | 当前 | 建议 | 实测对比度 |
| --- | --- | --- | --- |
| `accent` | `#1A73E8` | `#1967D2` | on 白 5.37；on bg 5.05 |
| `onAccent` | `#FFFFFF` | 保持 | on `#1967D2` 5.37 |
| `okGreen` | `#1E8E3E` | `#137333` | on `#DDF3E4` 5.11；on 白 5.95 |
| `warn` | `#B26A2A` | `#8A4F1D` | on 白 6.53；on bg 6.14 |
| `muted` | `#B0B6BE` | 仅作装饰；有意义的「未探测」改用 `textSecondary` | 6.05 on 白 |
| `tintBlue.second` | `#1A73E8` | `#1558C0` | on `#D7E6FF` 5.22 |
| `tintGreen.second` | `#1E8E3E` | `#137333` | on `#DDF3E4` 5.11 |
| `tintOrange.second` | `#B26A2A` | `#8A4F1D` | on `#FDE3D1` 5.31 |
| `divider` | `#E8EAED` | `#DADCE0`（或 `#D0D4D9`） | 1.37 / 1.49 on 白 |

> `accent #1967D2` 在 `accentSoft #D3E3FD` 上只有 4.13；该组合目前只用于图标（非文字，3:1 已够）。若未来在 soft 背景上放正常文字，请改用 `onAccentSoft #0B57D0`（4.92）。

**验收**：浅色/深色下所有正常文字 ≥4.5:1，非文字控件/图标 ≥3:1；用真实设备在户外亮度下看一遍。

### P0-2 连接过程与失败反馈

**问题**（`Screens.kt:126-200`、`EasyTierVpnService.kt`）：

- `ConnState.Connecting` 时，主按钮仍显示「连接」且可点击；没有 spinner，用户会重复点。
- `ConnState.Failed` 时，首页副标题固定显示「连接失败」，真正原因在 `EtState.detail` / 日志里，首页看不到；没有明确的「重试」按钮。
- 用户拒绝 VPN 授权时，只写一条日志，首页仍然是 Idle，没有任何可见提示。
- 状态变化没有 `liveRegion`，TalkBack 用户听不到「正在连接 / 已连接 / 失败」。

**修复**：

- 新增连接态按钮：`Idle` →「连接」；`Connecting` →「连接中…」+ `CircularProgressIndicator`，禁用主按钮，另给一个「取消」文字按钮；`Connected` →「断开连接」；`Failed` →「重试」。
- 失败时在状态卡里显示 `EtState.detail`（原因）+「查看日志」；日志入口可从首页跳到设置并展开。
- VPN 授权拒绝设置 `Failed` 或显示可关闭的首页 banner：「未获得 VPN 授权，无法建立连接」+「重试」。
- 给状态文本/状态 chip 加 `Modifier.semantics { liveRegion = LiveRegionMode.Polite }`；不要频繁播报速率。

### P0-3 导入与编辑校验

**问题**：

- `ImportDialog`（`Screens.kt:391-420`）的「导入」按钮始终可用；无效链接会关闭弹窗，只在后台日志写「导入失败」，用户输入也被清空。
- `EditScreen`（`EditScreen.kt:233-246`）的「保存修改」始终可用；端口输入 `toIntOrNull()` 失败会静默变成 `null`，没有错误提示；没有未保存修改保护。
- `NewNetworkScreen`（`NewNetworkScreen.kt:240-273`）的「创建」在无效时置灰，但没有说明缺什么。

**修复**：

- 导入弹窗：实时解析 `Invite.toToml`；无效时在输入框下方显示具体原因并保持弹窗/输入；有效时预览「网络名 + peer 数 + 是否覆盖同名网络」；增加「从剪贴板粘贴」按钮。
- 编辑表单：`network_name` 必填、端口 1–65535 或留空、IPv4 格式、MTU 576–1500；错误显示在对应字段下方；保存时定位到第一个错误字段；保留所有已输入值。
- 未保存保护：有改动时返回/取消弹确认「放弃修改？」；无改动不打扰。
- 成功反馈：导入、保存、复制、切换网络后用 Snackbar 给一句可见回执，而不是只写日志。
- 遵循 skill 的 `submit-not-pre-disabled`：不要只在无效时静默置灰；要么实时说明原因，要么点击后指出错误。

### P0-4 可访问性语义

**问题**（全项目仅 3 处 `contentDescription`，无 `Role`/`selected`/`onClickLabel`）：

- 网络、服务、服务器卡片用 `Modifier.clickable`，TalkBack 不会把它们识别为按钮，也不会播报点击动作。
- 主题、分应用模式、角色、组网模式等 Pills 没有 selected/toggleable 语义。
- `›`、`←`、`◫`、`>_` 等文字字形会被 TalkBack 读成符号或忽略；装饰性 chevron/箭头可能被读出。
- `IconBubble` 的首字母在名称旁边是重复信息，却没有从无障碍树隐藏。
- 流量图是纯 Canvas，没有文字摘要。

**修复**：

- 卡片：`Modifier.clickable(onClickLabel = "切换到该网络", role = Role.Button)`，或改用 `Surface(onClick = …)`。
- Pills：`Modifier.selectable(selected = …, role = Role.RadioButton)`，或直接用 Material `FilterChip` / `SegmentedButton`。
- 返回：`IconButton` + `Icons.AutoMirrored.Filled.ArrowBack` + `contentDescription = "返回"`；chevron 用 `Icon`，装饰时 `contentDescription = null`。
- `IconBubble`：`Modifier.clearAndSetSemantics {}`（名称已经可读）。
- 图表：`Modifier.semantics { contentDescription = "最近 3 分钟流量曲线，当前下行 X，上行 Y" }`，并在图下方提供同样的文字摘要。
- 所有异步状态变化加 polite live region；错误提示用可聚焦的文本/`role = alert` 等价语义。

---

## 4. P1：视觉层级与一致性（2–3 天）

### P1-1 卡片与背景分离

**问题**：`CardSurface`（`Screens.kt:85-92`）没有 `shadowElevation`、没有边框；浅色卡片/背景对比度 1.06，深色 1.13，在低质量屏幕、户外或深色模式下容易「糊成一片」。skill 的 `surface readability`、`border and divider visibility` 都要求可辨识。

**修复**：

- 浅色：卡片保留白色，增加 1dp `#DADCE0`/`#D0D4D9` 边框 + 1–2dp 阴影；或把背景改为 `#F1F3F4` 增强层次（二选一，不要同时过度）。
- 深色：卡片提升到 `#232429`，加 1dp `#4A4D52` 边框；分隔线用 `#3C4043`。
- 底部导航栏加一条顶部细分隔线，避免和内容粘连。
- 用 Material 3 的 surface container 层级表达 elevation，不在各页面写死。

### P1-2 图标体系

**问题**：结构性图标大量使用 Unicode 文字字形：

- 返回 `←`：`DetailScreen.kt:56`、`EditScreen.kt:92`、`NewNetworkScreen.kt:76`、`PerAppScreen.kt:109`、`QrScreen.kt:69`、`UpdateScreen.kt:84`
- chevron `›`：`Screens.kt:262/467/843/911`
- 服务类型 `▣ / >_ / ⛁ / ◫`：`Screens.kt:524-529`
- 场景 `↘ / ＋ / ◉ / ⇄`：`NewNetworkScreen.kt:46-51`
- 幽灵按钮统一 `+`：`Screens.kt:949-964`，连「扫码加入」也是加号，语义不对

**修复**：

- 统一使用 Material Icons Extended（项目已依赖）：
  - 返回 `ArrowBack`；chevron `ChevronRight`；复制 `ContentCopy`；删除 `DeleteOutline`
  - 服务：网页 `Language`，远程桌面 `DesktopWindows`，SSH `Terminal`，共享目录 `FolderShared`
  - 场景：加入 `Download`/`Login`，创建 `AddCircleOutline`，服务器 `Dns`，代理 `SwapHoriz`
  - 操作：导入 `FileDownload`/`ContentPaste`，扫码 `QrCodeScanner`，新建 `Add`
- 统一尺寸 token：16 / 20 / 24 / 28dp；同一层级的 stroke 风格保持一致（Outlined 或 Filled 二选一）。
- 图标控件 48dp 触控区；装饰图标 `contentDescription = null`；有意义的图标给文字替代。
- 保留 `IconBubble` 的首字母作为品牌化元素，但不要再用它承载功能语义。

### P1-3 主操作层级

**问题**：

- 网络页三个幽灵按钮「导入网络 / 扫码加入 / 新建网络」完全同权重，违反 `primary-action`「每屏一个主 CTA」。
- 当前网络只用绿色文字标记，没有 check/radio 等非颜色指示。
- 设置页「自动重连」看起来像可点击项，但既没有开关也没有 chevron，状态不清。
- 首页状态卡在未连接时也可点，但点了没反应。

**修复**：

- 网络页：把「导入网络」做成主按钮（filled）；「扫码加入」「新建网络」降为 outlined/text，或合并为一个「添加网络」主按钮 + Bottom Sheet 三选一。
- 当前网络：加 check 图标或 radio 指示，颜色只是辅助。
- 「自动重连」：显示为状态行「已开启」+ check，或真的提供开关（需产品确认是否允许关闭）。
- 首页卡片：仅在 `Connected` 时显示 chevron/可点击暗示；其他状态去掉点击反馈。

### P1-4 表单布局与键盘

**问题**：

- 编辑页很长，保存/取消在表单最底部；长表单需要滚到底才能保存。
- 没有 `imePadding()`，键盘可能遮住底部字段（需实机确认）。
- 多处按钮固定 `height(50/52.dp)`，200% 字体下可能裁切。
- 高级设置展开/收起是瞬切，没有 expanded 语义。

**修复**：

- 编辑页加吸底操作栏（保存/取消），随键盘上移；内容底部预留操作栏高度。
- 表单页加 `Modifier.imePadding()`，滚动容器使用 `imeNestedScroll` 或确保焦点字段可见。
- 按钮用 `heightIn(min = 48.dp)` 替代固定高度；文本行高显式设置，测试 200% 字体。
- 高级设置用 `AnimatedVisibility` + `Modifier.semantics { expanded = … }`。
- 字段：必填标记、helper text、错误文本；端口/MTU 用数字键盘，IPv4 用 `KeyboardType.Uri`/`Ascii`。

### P1-5 流量图可读性

**问题**（`DetailScreen.kt:76-89`、`210-245`）：

- 图里只有两条颜色线，没有图例说明哪条是下载/上传；颜色是唯一映射。
- 没有 y 轴刻度/单位，也没有峰值标注；只有「最近 3 分钟，每 2 秒采样」。
- 不能点击查看某个时间点的数值。
- Canvas 无屏幕阅读器摘要。

**修复**：

- 图例：绿色「下载」、蓝色「上传」，带当前值；与顶部箭头一致。
- 顶部或左上角显示峰值（自动单位）；底部标「3 分钟前 / 现在」。
- 点击/拖动显示该点数值（可选，移动端用触点）。
- 加 `contentDescription` 和文字摘要；数据线对比度已 ≥3:1（绿 4.21/白、蓝 4.51/白；深色更高）。
- 保持网格线低对比，避免和数据线竞争。

### P1-6 反馈、撤销与加载

**问题**：

- 服务器页「移除」直接删除，没有确认或撤销（`Screens.kt:746-749`）。
- 复制服务器地址、复制邀请链接、打开服务失败后复制，只写日志（`Screens.kt:713-717`、`QrScreen.kt:128-132`、`MainActivity.kt:383-397`）。
- 地址簿探测期间没有「检测中」状态，进入页面看到一片「—」。
- 分应用列表加载只有一行「正在读取应用列表…」，没有 spinner/skeleton；权限失败只有文字，没有跳转设置按钮。
- 服务/成员移除有确认，但网络移除的文案很好；保持。

**修复**：

- 全应用放一个 `SnackbarHost`，统一反馈「已复制 / 已导入 / 已保存 / 已删除」，删除类带「撤销」。
- 服务器移除改为确认弹窗或 Snackbar + 撤销；`AppStore` 需要支持重新添加。
- 地址簿每行探测中显示小 spinner/「检测中」，无结果时明确「不可达 / 不可探测」。
- 分应用加载用 `CircularProgressIndicator` 或 skeleton；权限失败给「打开应用设置」按钮（`Settings.ACTION_APPLICATION_DETAILS_SETTINGS`）。
- 连接/导入/更新等异步按钮统一 loading + disabled，避免重复提交。

### P1-7 成员簿与设置语义

**问题**：

- 「成员」与「管理员 / 家人 / 同事 / 访客」角色看起来像访问控制，但实际只是本地备忘（`Secure.kt:54-55`、`Screens.kt:288-351`）；用户可能误以为这些角色会限制入网。
- 设置页的「内核版本」「运行模式」「数据存储」是信息行，与可点击项混在一起；可以加分组说明或 `Info` 图标。

**修复**：

- 成员区加一行小字：「仅记录在本机，不控制入网权限；真正入网由网络名与密钥决定。」
- 角色改为「家人 / 同事 / 访客」等标签，去掉「管理员」这种暗示权限的词，或改名为「备注」。
- 成员区从网络页折叠/移到二级页，避免主列表过长；或给「网络 / 成员」分段控件。
- 信息行使用统一的 `InfoRow` 样式，不与可点击 `SettingRow` 混用。

---

## 5. P2：体验与架构（3–5 天）

### P2-1 导航与状态保持

- 当前用 `EtState.tab` + 一组 `showXxx` 布尔值和 `BackHandler`（`MainActivity.kt:108-133`、`EtState.kt:34-62`）。短流程可用，但：
  - 没有 Navigation Compose，无法使用 typed routes、深层链接、状态恢复、预测性返回动画。
  - 切换标签时页面离开组合，`rememberScrollState` 丢失，返回标签会回到顶部（`Screens.kt` 各页）。
- 建议：迁移到 Navigation Compose（typed routes），或至少把覆盖层改成 sealed `Screen` 状态；给每个标签保存 `LazyListState`/滚动位置；启用 `android:enableOnBackInvokedCallback="true"` 并测试预测性返回。
- 保留现有 `bin://` 深链；可考虑为设置/详情加可选深链，方便通知和分享。

### P2-2 动效系统

- 当前几乎所有状态切换都是瞬切：连接状态、展开高级设置、展开日志、覆盖层进出。
- 建议 token：
  - 状态/按压反馈 80–150ms；展开/收起 200–250ms；覆盖层进出 250ms；退出比进入快 60–70%。
  - 使用 `AnimatedContent` 做状态 chip/文字切换；`AnimatedVisibility` 做高级设置/日志；`AnimatedContent` 或 `SharedTransitionLayout` 做覆盖层；按压缩放 0.98（不改变布局边界）。
- 只动 1–2 个关键元素，不做装饰性无限动画；尊重系统 reduced motion / animator duration scale。
- Ripple 需要裁剪到卡片圆角：用 `Surface(onClick=…)` 或 `clip(shape).clickable`。

### P2-3 自适应布局

- 目前没有 `WindowSizeClass`、没有 NavigationRail/sidebar、没有最大内容宽度；平板/折叠屏会得到「放大的手机界面」。
- 建议：
  - `<600dp`：底部导航（现状）。
  - `>=600dp`：NavigationRail 或侧栏；内容最大宽度 560–640dp；边距从 20dp 增到 32dp。
  - 详情页在 expanded 宽度下可两栏（流量图 + 设备列表）。
  - 横屏测试编辑页、键盘、图表高度。
- 验收尺寸：375dp 小屏、768dp 平板、1024dp 大屏，横竖屏各一次。

### P2-4 Compose 结构

- 当前 `EtState` 是全局单例，Screens 直接读写；这违反 skill 的「Stateless by default / 单向数据流 / 单一状态源」：
  - 建议按屏幕引入 `UiState` + ViewModel/状态持有者；至少把状态和回调作为参数传入，便于 Preview 和测试。
  - `UpdateScreen` 用裸 `Thread` 下载并写 Compose 状态，改为协程/`LaunchedEffect`。
  - 网络/服务/服务器列表目前是 `Column + verticalScroll`；数据增长到 50+ 时改 `LazyColumn` 并加稳定 key。
  - `Screens.kt` 已超过 1000 行，按 Home/Networks/Services/Servers/Settings 拆分文件与共享组件。
  - 增加 `@Preview`（light/dark、大字体）和 `Modifier.testTag`，为后续 UI 测试留接口。
- 这些是架构投资，不必和 P0/P1 一起做；可在视觉稳定后单独排期。

### P2-5 国际化与动态字体

- 界面字符串仍是硬编码中文；GitHub 英文文档已成为默认入口，若未来要英文 UI，先把字符串抽到 `strings.xml`，再提供 `values-en`。
- 所有文字使用 `sp` 已支持系统缩放；但固定高度、单行布局需要 200% 字体测试；中文正文行高建议 1.5–1.6。
- 不引入 Noto Sans SC 等大字体包（APK 已经 46MB）；系统字体对中文覆盖最好，数字/地址/日志继续用 Monospace。

---

## 6. 设计 Token 建议

### 6.1 颜色

| Token | Light 现状 → 建议 | Dark 现状（保持） |
| --- | --- | --- |
| background | `#F7F8FA` → 保持 | `#121316` |
| surface | `#FFFFFF` → 保持 + 边框/阴影 | `#1E1F24` → `#232429` + 边框 |
| outline/divider | `#E8EAED` → `#DADCE0` | `#3C4043` → 边框 `#4A4D52` |
| textPrimary | `#1F1F1F` | `#E8EAED` |
| textSecondary | `#5F6368` | `#9AA0A6` |
| accent | `#1A73E8` → `#1967D2` | `#8AB4F8` |
| onAccent | `#FFFFFF` | `#062E6F` |
| accentSoft / on | `#D3E3FD` / `#0B57D0` | `#1E3050` / `#A8C7FA` |
| success | `#1E8E3E` → `#137333` | `#81C995` |
| successSoft | `#DDF3E4` | `#23372A` |
| danger | `#B3261E` | `#F28B82` |
| dangerSoft | `#FCE8E6` | `#3B2324` |
| warning | `#B26A2A` → `#8A4F1D` | `#F5B26B` |
| warningSoft | `#FDE3D1` | `#3E2F22` |
| muted | 仅装饰；文字用 `textSecondary` | `#9AA0A6` |
| tint blue fg | `#1A73E8` → `#1558C0` | `#A8C7FA` |
| tint green fg | `#1E8E3E` → `#137333` | `#81C995` |
| tint purple fg | `#6750A4`（5.00） | `#D0BCFF` |
| tint orange fg | `#B26A2A` → `#8A4F1D` | `#F5B26B` |

### 6.2 间距与圆角

| 项目 | 现状 | 建议 |
| --- | --- | --- |
| 页面水平边距 | 20dp | 20dp（compact）/ 32dp（expanded） |
| 卡片内边距 | 18dp | 16dp |
| 列表项间距 | 10dp | 8 / 12dp |
| 分组间距 | 24dp | 24 / 32dp |
| 圆角 | 28（卡片）/ 24 / 20 / 16 / 14 | 28（hero/onboarding）/ 24（列表卡片）/ 16（输入）/ 50%（pill） |
| 间距节奏 | 10/14/18 等非 4/8 值 | 4/8 体系：4/8/12/16/20/24/32/40 |

### 6.3 字体

| 角色 | 当前 | 建议 |
| --- | --- | --- |
| 页面标题 | 26sp / Normal | 26sp / 500，line-height 32 |
| 卡片标题 | 20 / 16sp Medium | 20 / 16sp Medium，line-height 26 / 22 |
| 正文 | 15 / 14sp | 15 / 14sp，line-height 22 / 20（中文 1.5–1.6） |
| 辅助文字 | 12sp | 12–13sp；关键状态用 13sp |
| 字段标签 | 13sp | 13–14sp |
| 日志 | 11sp Mono | 12sp Mono |
| 数字/地址 | Monospace | 保持，增加 tabular 数字 |

### 6.4 图标与动效

| 项目 | 建议 |
| --- | --- |
| 图标尺寸 | 16 / 20 / 24 / 28dp；同层 stroke 一致 |
| 触控区 | ≥48×48dp，相邻 ≥8dp |
| 动效 | 80–150ms 反馈；200–250ms 展开；250ms 覆盖层；exit 60–70% |
| 曲线 | press 用 spring；展开用 decelerate；退出 accelerate |
| 无障碍 | 尊重 reduced motion；装饰图标隐藏；有意义图标有文字替代 |

---

## 7. 实施路线

### Phase 1：P0（1–2 天）

1. 更新浅色 token（accent/success/warn/tint/divider），跑对比度表。
2. 连接按钮 loading/disabled；失败原因 + 重试；VPN 拒绝提示；live region。
3. 导入/编辑/新建表单校验、错误保持、成功 Snackbar；未保存保护。
4. 卡片/Pills 的 role、selected、onClickLabel；返回/chevron 语义。
5. 验收：TalkBack 走通「导入 → 连接 → 断开 → 编辑 → 保存」；浅色/深色对比度全过。

### Phase 2：P1（2–3 天）

1. 卡片边框/阴影、底部导航分隔线、暗色 surface。
2. 替换文字字形图标；统一尺寸与语义。
3. 网络页主操作层级；当前网络 check；自动重连 affordance。
4. 编辑页吸底保存栏、`imePadding`、`heightIn`、expanded 语义。
5. 流量图图例/峰值/时间轴/文字摘要。
6. 服务器删除确认/撤销；复制/导入/保存 Snackbar；地址簿/分应用 loading。
7. 成员簿说明与层级调整。
8. 验收：一屏一个主操作；所有异步操作有反馈；键盘不遮字段；375dp 与横屏无溢出。

### Phase 3：P2（3–5 天）

1. Navigation Compose / sealed Screen；状态保持；预测性返回；可选深链。
2. 动效 token 与 AnimatedContent/Visibility；reduced motion。
3. WindowSizeClass + NavigationRail + 最大内容宽度。
4. 状态提升/ViewModel；LazyColumn；拆 Screens.kt；Preview/testTag。
5. 字符串资源化与英文 UI（如产品确认）。
6. 验收：旋转/进程重建后滚动与输入保持；平板两栏；200% 字体无裁切。

---

## 8. 交付前检查清单（按 skill 的 pre-delivery checklist 裁剪）

### 可访问性
- [ ] 浅色/深色正常文字 ≥4.5:1；非文字图标/控件 ≥3:1
- [ ] 所有可点元素有 role / onClickLabel / selected 语义
- [ ] 装饰图标不进无障碍树；图标按钮有 contentDescription
- [ ] 状态变化有 polite live region；错误可用屏幕阅读器读到
- [ ] 图表有文字摘要与图例
- [ ] TalkBack 走通：导入 → 连接 → 失败重试 → 编辑保存 → 删除撤销

### 触控与反馈
- [ ] 触控目标 ≥48×48dp，间距 ≥8dp
- [ ] 所有异步按钮 loading + disabled，防重复提交
- [ ] 成功/失败/复制/删除都有可见反馈；危险操作有确认或撤销

### 布局与字体
- [ ] 375dp 小屏、768dp 平板、1024dp 大屏；横竖屏
- [ ] 200% 字体无裁切；按钮用 heightIn 不用固定 height
- [ ] 键盘不遮挡输入；吸底栏随 IME 上移
- [ ] 卡片/背景/分隔线在两种主题下可辨识
- [ ] 4/8dp 间距节奏；圆角/图标尺寸统一

### 导航与状态
- [ ] 底部导航 ≤5 项，图标 + 文字，当前项高亮
- [ ] 返回逐级、可预测；覆盖层有明确关闭
- [ ] 切换标签/返回后保留滚动与表单状态
- [ ] 平板使用 NavigationRail/sidebar；内容有最大宽度

### 动效
- [ ] 状态切换/展开有过渡；时长按 token；退出快于进入
- [ ] 无装饰性无限动画；reduced motion 下简化
- [ ] 按压反馈不改变布局边界；ripple 裁剪在圆角内

---

## 9. 快速收益（半天内可完成）

1. 浅色 token 改为 `#1967D2 / #137333 / #8A4F1D`，`muted` 不用于状态文字。
2. 连接中按钮加 spinner/禁用；失败显示原因和「重试」。
3. 导入弹窗加解析校验，错误时不关窗。
4. 服务器删除加确认或撤销；复制后 Snackbar。
5. 返回 `←`、chevron `›`、服务类型字形换成 Material 图标。
6. 卡片加 1dp 边框/轻阴影；底部导航加分隔线。
7. 状态 chip/角色 chip 字号从 12 提到 13。

---

## 附录：本次实测的对比度数据（当前 token）

| 组合 | 对比度 | 结论 |
| --- | --- | --- |
| Light accent / bg | 4.24 | ❌ |
| Light accent / white | 4.51 | 边缘通过 |
| Light accent / accentSoft | 3.47 | 仅图标可 |
| Light okGreen / okSoft | 3.61 | ❌ |
| Light okGreen / white | 4.21 | ❌ |
| Light danger / dangerSoft | 5.55 | ✅ |
| Light warn / white | 4.21 | ❌ |
| Light muted / white | 2.04 | ❌ |
| Light tint blue / blueSoft | 3.57 | ❌ |
| Light tint green / greenSoft | 3.61 | ❌ |
| Light tint orange / orangeSoft | 3.43 | ❌ |
| Light divider / white | 1.21 | 边界弱 |
| Light surface / bg | 1.06 | 边界弱 |
| Dark textPrimary / surface | 13.65 | ✅ |
| Dark textSecondary / surface | 6.23 | ✅ |
| Dark accent / surface | 7.81 | ✅ |
| Dark okGreen / okSoft | 6.49 | ✅ |
| Dark danger / dangerSoft | 6.05 | ✅ |
| Dark warn / surface | 8.98 | ✅ |
| Dark divider / surface | 1.57 | 边界弱 |
| Dark surface / bg | 1.13 | 边界弱 |

> 结论：深色主题的文字对比度整体优于浅色；优先修浅色 token，再补两种主题的边界层级。