package dev.bintier.android

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {

    private var onboarded by mutableStateOf(false)

    /** 已处理过的外部邀请链接；Activity 重建时系统会重放启动 Intent，靠它避免重复弹确认。 */
    private var consumedLink: String? = null

    private val vpnConsent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) askNotificationThenStart() else EtState.log("用户拒绝了 VPN 授权")
        }

    // 只负责启动：不能在回调里再调 askNotificationThenStart，否则已授权时会自循环。
    private val notifPerm =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { startVpn() }

    /** 扫码加入：识别到内容后走和粘贴链接完全相同的导入逻辑。 */
    private val scanLauncher =
        registerForActivityResult(ScanContract()) { result ->
            val text = result.contents
            if (text.isNullOrBlank()) {
                EtState.log("没有识别到二维码")
                return@registerForActivityResult
            }
            importText(text)
            EtState.tab = Tab.Networks
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        onboarded = AppStore.onboardingDone(this)
        EtState.themeMode = AppStore.themeMode(this)
        // 深色下启动瞬间先用深底铺窗，避免第一帧闪白。
        val nightMask = android.content.res.Configuration.UI_MODE_NIGHT_MASK
        val nightYes = android.content.res.Configuration.UI_MODE_NIGHT_YES
        val sysDark = (resources.configuration.uiMode and nightMask) == nightYes
        val startDark = when (EtState.themeMode) {
            "light" -> false
            "dark" -> true
            else -> sysDark
        }
        window.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(
                if (startDark) 0xFF121316.toInt() else 0xFFF7F8FA.toInt(),
            ),
        )
        refreshConfig()
        consumedLink = savedInstanceState?.getString(KEY_CONSUMED_LINK)
        handleIncoming(intent)
        applyDebugIntent(intent)

        setContent {
            val dark = when (EtState.themeMode) {
                "light" -> false
                "dark" -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            androidx.compose.runtime.SideEffect {
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            BinTierTheme(darkTheme = dark) {
                // 返回手势/返回键：先关覆盖层，再回首页 tab，最后才退出。
                BackHandler {
                    when {
                        !onboarded -> {
                            AppStore.markOnboarded(this)
                            onboarded = true
                        }
                        EtState.showDetail -> EtState.showDetail = false
                        EtState.showPerApp -> EtState.showPerApp = false
                        EtState.showNewNetwork -> EtState.showNewNetwork = false
                        EtState.showEdit -> EtState.showEdit = false
                        EtState.showShareQr -> EtState.showShareQr = false
                        EtState.showUpdate -> EtState.showUpdate = false
                        EtState.tab != Tab.Home -> EtState.tab = Tab.Home
                        else -> finish()
                    }
                }
                EtState.pendingImport?.let { raw ->
                    ImportInviteDialog(
                        raw = raw,
                        onConfirm = {
                            consumedLink = raw
                            EtState.pendingImport = null
                            importText(raw)
                            // 确认导入即视为完成引导。
                            AppStore.markOnboarded(this)
                            onboarded = true
                        },
                        onDismiss = {
                            // 用户取消：不记为已处理，下次再点同一条链接仍会弹确认。
                            EtState.pendingImport = null
                            EtState.log("已取消导入邀请")
                        },
                    )
                }
                if (!onboarded) {
                    Onboarding {
                        AppStore.markOnboarded(this)
                        onboarded = true
                    }
                } else {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        bottomBar = {
                            if (!EtState.showPerApp && !EtState.showDetail && !EtState.showNewNetwork &&
                                !EtState.showEdit && !EtState.showShareQr && !EtState.showUpdate
                            ) BottomBar()
                        },
                    ) { padding ->
                        if (EtState.showDetail) {
                            DetailScreen(androidx.compose.ui.Modifier.padding(padding))
                        } else if (EtState.showPerApp) {
                            PerAppScreen(androidx.compose.ui.Modifier.padding(padding))
                        } else if (EtState.showNewNetwork) {
                            NewNetworkScreen(androidx.compose.ui.Modifier.padding(padding)) { toml ->
                                importText(toml)
                                EtState.tab = Tab.Networks
                            }
                        } else if (EtState.showEdit) {
                            val net = EtState.networks.firstOrNull { it.id == EtState.editId }
                            if (net != null) {
                                EditScreen(androidx.compose.ui.Modifier.padding(padding), net.toml) { edited ->
                                    ConfigStore.update(this, net.id, edited)
                                    refreshConfig()
                                    EtState.log("已保存 ${Invite.networkNameOf(edited)}")
                                }
                            }
                        } else if (EtState.showShareQr) {
                            ShareQrScreen(androidx.compose.ui.Modifier.padding(padding))
                        } else if (EtState.showUpdate) {
                            UpdateScreen(androidx.compose.ui.Modifier.padding(padding))
                        } else {
                            Shell(
                                modifier = androidx.compose.ui.Modifier.padding(padding),
                                onConnect = ::connectClicked,
                                onDisconnect = ::disconnectClicked,
                                onImport = ::importText,
                                onSelect = ::selectNetwork,
                                onShare = ::shareInvite,
                                onOpenService = ::openService,
                                onRemoveNetwork = ::removeNetwork,
                                onScan = ::startScan,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // 更新 getIntent()：否则 Activity 重建时会拿最早的启动 Intent 重放，覆盖刚处理的链接。
        setIntent(intent)
        handleIncoming(intent)
        refreshConfig()
        applyDebugIntent(intent)
    }

    /** 仅 debug 包：adb 可以直接落到某个页面看布局。必须在 refreshConfig 之后调用。 */
    private fun applyDebugIntent(intent: Intent?) {
        if (!BuildConfig.DEBUG) return
        val hasTab = intent?.getStringExtra("tab") != null
        val hasScreen = intent?.getStringExtra("screen") != null
        val action = intent?.getStringExtra("action")
        val theme = intent?.getStringExtra("theme")
        if (!hasTab && !hasScreen && action == null && theme == null) return
        // 调试机上 adb input 常被系统收走，这里留一个口子直接走连接/断开逻辑。
        when (action) {
            "connect" -> {
                connectClicked()
                return
            }
            "disconnect" -> {
                disconnectClicked()
                return
            }
            "restart" -> {
                startService(
                    Intent(this, EasyTierVpnService::class.java)
                        .setAction(EasyTierVpnService.ACTION_RESTART),
                )
                return
            }
        }
        // --es theme system|light|dark：截图和手测外观用，也会持久化。
        if (theme != null) {
            val mode = when (theme) {
                "light", "dark" -> theme
                else -> "system"
            }
            EtState.themeMode = mode
            AppStore.setThemeMode(this, mode)
            if (!hasTab && !hasScreen) return
        }
        // 先把所有覆盖层清掉，避免上一次调试留下的状态叠在上面
        EtState.showDetail = false
        EtState.showPerApp = false
        EtState.showNewNetwork = false
        EtState.showEdit = false
        EtState.showShareQr = false
        intent?.getStringExtra("tab")?.let { name ->
            Tab.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { EtState.tab = it }
        }
        when (intent?.getStringExtra("screen")) {
            "perapp" -> EtState.showPerApp = true
            "detail" -> EtState.showDetail = true
            "new" -> EtState.showNewNetwork = true
            "update" -> EtState.showUpdate = true
            "edit" -> {
                EtState.editId = EtState.networks.firstOrNull()?.id
                EtState.showEdit = EtState.editId != null
            }
            "qr" -> {
                EtState.networks.firstOrNull()?.let {
                    EtState.shareLink = Invite.toLink(it.toml).orEmpty()
                    EtState.shareNetwork = it.name
                    EtState.showShareQr = true
                }
            }
        }

        // 文档截图用：塞一批假数据，方便拍有内容的界面
        if (intent?.getStringExtra("seed") == "1") {
            if (AppStore.services(this).isEmpty()) {
                AppStore.addService(this, "路由器管理", "http://10.0.0.1", "", "http")
                AppStore.addService(this, "开发机 SSH", "10.0.0.5:22", "", "ssh")
            }
            if (AppStore.servers(this).isEmpty()) {
                AppStore.addServer(this, "tcp://example.com:80", "示例中继")
                AppStore.addServer(this, "udp://example.com:11010", "示例 UDP 中继")
            }
            if (AppStore.members(this).isEmpty()) {
                AppStore.addMember(this, "张三", "家人")
                AppStore.addMember(this, "李四", "同事")
            }
            refreshConfig()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_CONSUMED_LINK, consumedLink)
    }

    /**
     * 外部（浏览器/其他应用）传来的邀请链接：只认邀请 scheme，且必须经用户确认后才导入。
     * 不能直接落盘——任意应用都能启动本 Activity 并发一条含 peer/secret 的 TOML 进来。
     */
    private fun handleIncoming(intent: Intent?) {
        val uri = intent?.data ?: return
        // 只接受带 // 的邀请链接；bin:<任意文本> 这类不透明 URI 会把裸 TOML 当邀请放进来。
        val lower = uri.toString().lowercase()
        val raw = when {
            lower.startsWith("bineasytier://") -> "bineasytier://" + uri.toString().substring(14)
            lower.startsWith("bin://") -> "bin://" + uri.toString().substring(6)
            else -> return
        }
        // 已确认导入过的链接不再重复处理（Activity 重建会重放启动 Intent）。
        if (raw == consumedLink) return
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("trusted", false) == true) {
            // 调试机 adb 无法点确认弹窗：带 --ez trusted true 时按已确认处理（仅 debug 包）。
            consumedLink = raw
            importText(raw)
            AppStore.markOnboarded(this)
            onboarded = true
            return
        }
        EtState.pendingImport = raw
    }

    private fun refreshConfig() {
        EtState.networks = ConfigStore.list(this)
        EtState.selectedId = ConfigStore.selectedId(this) ?: EtState.networks.firstOrNull()?.id
        EtState.hasConfig = EtState.networks.isNotEmpty()
        EtState.networkName = ConfigStore.current(this)?.name ?: ""
        EtState.services = AppStore.services(this)
        EtState.servers = AppStore.servers(this)
        EtState.members = AppStore.members(this)
        EtState.perAppMode = AppStore.perAppMode(this)
        EtState.allowedApps = AppStore.allowedApps(this)
        EtState.tab = EtState.tab
    }

    private fun importText(text: String) {
        val toml = Invite.toToml(text)
        if (toml == null) {
            EtState.log("导入失败：不是有效的邀请链接或 TOML")
            return
        }
        val net = ConfigStore.add(this, toml)
        refreshConfig()
        EtState.tab = Tab.Home
        EtState.log("已导入 ${net.name}")
    }

    private fun selectNetwork(id: String) {
        if (id == EtState.selectedId) return
        val wasActive = EtState.state == ConnState.Connected || EtState.state == ConnState.Connecting
        ConfigStore.select(this, id)
        refreshConfig()
        EtState.log("已切换到 ${EtState.networkName}")
        // 连接中切换：交给服务串行做「停旧→起新」，不再用 UI 层定时器抢跑。
        if (wasActive) {
            startService(
                Intent(this, EasyTierVpnService::class.java)
                    .setAction(EasyTierVpnService.ACTION_RESTART),
            )
        }
    }

    private fun removeNetwork(id: String) {
        val wasActive = EtState.state == ConnState.Connected || EtState.state == ConnState.Connecting
        val removingCurrent = id == EtState.selectedId
        ConfigStore.remove(this, id)
        refreshConfig()
        EtState.log("已移除网络")
        // 删掉的正是正在连的网络：旧配置已不在，内核不能继续按它跑，先断开。
        if (wasActive && removingCurrent) {
            disconnectClicked()
        }
    }

    private fun shareInvite(id: String) {
        val net = ConfigStore.list(this).firstOrNull { it.id == id } ?: run {
            EtState.log("网络已不存在")
            return
        }
        val link = Invite.toLink(net.toml) ?: run {
            EtState.log("这条配置无法生成邀请链接")
            return
        }
        EtState.shareLink = link
        EtState.shareNetwork = net.name
        EtState.showShareQr = true
    }

    /** 按类型拼出能交给系统打开的地址；没有对应客户端就把地址复制走。 */
    private fun openService(s: ServiceItem) {
        val raw = s.url.trim()
        val scheme = when (s.type) {
            "rdp" -> "rdp"
            "ssh" -> "ssh"
            "smb" -> "smb"
            "http" -> "http"
            "https" -> "https"
            else -> null
        }
        val url = when {
            raw.contains("://") -> raw
            scheme != null -> "$scheme://$raw"
            else -> "http://$raw"
        }
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("服务地址", url))
                EtState.log("没有能打开 $url 的应用，地址已复制")
            }
    }

    private fun startScan() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("把邀请二维码放进框内")
            setBeepEnabled(false)
            setOrientationLocked(true)
        }
        runCatching { scanLauncher.launch(options) }
            .onFailure { EtState.log("打不开扫码界面：${it.message}") }
    }

    private fun connectClicked() {
        if (EtState.networks.isEmpty()) {
            EtState.tab = Tab.Networks
            EtState.log("还没有网络，先导入一个")
            return
        }
        // 代理型实例不需要 VPN 授权。
        val cfg = ConfigStore.current(this)?.toml
        if (cfg != null && Invite.socks5Port(cfg) != null) {
            startVpn()
            return
        }
        val prepare = VpnService.prepare(this)
        if (prepare != null) {
            vpnConsent.launch(prepare)
            return
        }
        askNotificationThenStart()
    }

    private fun askNotificationThenStart() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        startVpn()
    }

    private fun startVpn() {
        startForegroundService(Intent(this, EasyTierVpnService::class.java).setAction(EasyTierVpnService.ACTION_START))
    }

    private fun disconnectClicked() {
        // 连点/连按不会重复下发 STOP：服务端虽有兜底，但这能省掉一次无意义的启停。
        if (EtState.state == ConnState.Idle) return
        startService(Intent(this, EasyTierVpnService::class.java).setAction(EasyTierVpnService.ACTION_STOP))
    }

    private companion object {
        const val KEY_CONSUMED_LINK = "consumed_link"
    }
}

/** 外部邀请链接的确认弹窗：展示网络名与规模，同名网络会被覆盖时给出警告。 */
@Composable
private fun ImportInviteDialog(raw: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val toml = remember(raw) { Invite.toToml(raw) }
    val name = remember(toml) { toml?.let { Invite.networkNameOf(it) }.orEmpty() }
    val peerCount = remember(toml) { toml?.let { Regex("""(?m)^\[\[peer]]""").findAll(it).count() } ?: 0 }
    val proxyCount = remember(toml) { toml?.let { Regex("""(?m)^\[\[proxy_network]]""").findAll(it).count() } ?: 0 }
    val overwrite = remember(name) { name.isNotBlank() && EtState.networks.any { it.name == name } }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("导入网络邀请", style = MaterialTheme.typography.titleLarge) },
        text = {
            if (toml == null) {
                Text("这个链接不是有效的邀请，无法导入。", color = TextSecondary)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("网络「$name」", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                    Text(
                        "$peerCount 个服务器节点，$proxyCount 个代理网段",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    if (overwrite) {
                        Text(
                            "本机已存在同名网络，导入会覆盖它的全部配置。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Danger,
                        )
                    }
                    Text(
                        "邀请由其他应用打开，确认来源可信后再导入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        },
        confirmButton = {
            val validName = name.isNotBlank() && name != "未知网络"
            TextButton(onClick = onConfirm, enabled = toml != null && validName) { Text("导入", color = Accent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消", color = TextSecondary) } },
    )
}

@Composable
private fun BottomBar() {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = EtState.tab == tab,
                onClick = { EtState.tab = tab },
                icon = { Icon(tab.icon, contentDescription = tab.label) },
                label = { Text(tab.label, style = MaterialTheme.typography.bodySmall) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Accent,
                    selectedTextColor = Accent,
                    indicatorColor = AccentSoft,
                    unselectedIconColor = TextSecondary,
                    unselectedTextColor = TextSecondary,
                ),
            )
        }
    }
}

enum class Tab(val label: String, val icon: ImageVector) {
    Home("首页", Icons.Outlined.Home),
    Networks("网络", Icons.Outlined.Lan),
    Services("服务", Icons.Outlined.Apps),
    Servers("服务器", Icons.Outlined.Dns),
    Settings("设置", Icons.Outlined.Settings),
}

@Composable
private fun Shell(
    modifier: androidx.compose.ui.Modifier,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onImport: (String) -> Unit,
    onSelect: (String) -> Unit,
    onShare: (String) -> Unit,
    onOpenService: (ServiceItem) -> Unit,
    onRemoveNetwork: (String) -> Unit,
    onScan: () -> Unit,
) {
    when (EtState.tab) {
        Tab.Home -> HomeScreen(modifier, onConnect, onDisconnect)
        Tab.Networks -> NetworksScreen(modifier, onImport, onSelect, onShare, onRemoveNetwork, onScan)
        Tab.Services -> ServicesScreen(modifier, onOpenService)
        Tab.Servers -> ServersScreen(modifier)
        Tab.Settings -> SettingsScreen(modifier)
    }
}
