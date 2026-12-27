@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.bintier.android

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.fillMaxSize
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {

    private lateinit var vm: MainViewModel

    private var onboarded by mutableStateOf(false)

    /** 已处理邀请链接的 SHA-256；重建时系统会重放启动 Intent，靠它去重且不把带密钥的原文写进 Bundle。 */
    private var consumedKey: String? = null

    /** 连接流程（授权/通知权限/启动服务）是否正在进行，防止连点重复拉起。 */
    private var connectInFlight = false

    /** 调试意图待执行的导航目的地（仅 debug 包会写入）。 */
    private var pendingRoute by mutableStateOf<Any?>(null)

    /** 调试意图待直接打开的远程桌面；不进入任何持久化状态。 */
    private var pendingRemoteDesktop: RemoteDesktopTarget? = null

    /** 调试意图是否要求先退回壳层，避免旧覆盖层叠加。 */
    private var pendingReset by mutableStateOf(false)

    private val vpnConsent =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                askNotificationThenStart()
            } else {
                connectInFlight = false
                EtState.log("用户拒绝了 VPN 授权")
                EtState.set(ConnState.Failed, getString(R.string.app_vpn_permission_denied))
            }
        }

    // 只负责启动：不能在回调里再调 askNotificationThenStart，否则已授权时会自循环。
    private val notifPerm =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { startVpn() }

    /** 屏幕共享先申请通知权限，再拉起系统 MediaProjection 录屏授权。 */
    private val screenShareProjection =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == RESULT_OK && data != null) {
                vm.startScreenShare(result.resultCode, data)
            } else {
                vm.setScreenShareError(ScreenShareError.ProjectionDenied)
                EtState.log("用户拒绝了屏幕共享授权")
            }
        }

    private val screenShareNotifPerm =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            launchScreenShareConsent()
        }

    /** 扫码加入：识别到内容后走和粘贴链接完全相同的导入逻辑。 */
    private val scanLauncher =
        registerForActivityResult(ScanContract()) { result ->
            val text = result.contents
            if (text.isNullOrBlank()) {
                EtState.log("没有识别到二维码")
                return@registerForActivityResult
            }
            importText(text)
            vm.setTab(Tab.Networks)
        }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        onboarded = AppStore.onboardingDone(this)
        EtState.themeMode = AppStore.themeMode(this)
        EtState.language = AppStore.language(this)
        // 在主题与持久化数据就绪后创建：StateFlow 的初始快照不会拿到默认值。
        vm = ViewModelProvider(this)[MainViewModel::class.java]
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
        // 底部 tab 是壳层状态，需手动恢复；二级页面的返回栈由 NavHost 自动恢复。
        savedInstanceState?.getString(KEY_TAB)?.let { name ->
            Tab.entries.firstOrNull { it.name == name }?.let { vm.setTab(it) }
        }
        consumedKey = savedInstanceState?.getString(KEY_CONSUMED_LINK)
        handleIncoming(intent)
        // 调试参数只在首次启动时应用：否则每次旋转都会覆盖恢复的覆盖层并重放 connect 等动作。
        if (savedInstanceState == null) applyDebugIntent(intent)

        setContent {
            val app by vm.appState.collectAsStateWithLifecycle()
            val connection by vm.connection.collectAsStateWithLifecycle()
            // 远程桌面只在已连接 EasyTier 且拿到隧道地址后可用；范围同时作为查看端
            // 目标校验和被控端地址/对端过滤的唯一来源。
            val remoteLanScope = if (connection.state == ConnState.Connected) {
                RemoteDesktop.lanScope(connection.virtualCidr, connection.nodes)
            } else {
                null
            }
            val dark = when (app.themeMode) {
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
                val snackbarHostState = remember { SnackbarHostState() }
                // 每个 tab 各自保存滚动位置；holder 在 NavHost 之外，壳层离开组合时不丢状态。
                val tabStates = rememberSaveableStateHolder()
                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val atShell = backStackEntry?.destination?.hasRoute<ShellRoute>() ?: true
                LaunchedEffect(Unit) {
                    // 串行消费：新提示只入队，不会取消正在展示的撤销 Snackbar。
                    while (true) {
                        val item = snapshotFlow { EtState.notices.firstOrNull() }
                            .filterNotNull()
                            .first()
                        EtState.notices.remove(item)
                        val result = snackbarHostState.showSnackbar(
                            message = item.message,
                            actionLabel = item.actionLabel,
                            duration = if (item.actionLabel == null) {
                                SnackbarDuration.Short
                            } else {
                                SnackbarDuration.Long
                            },
                        )
                        if (result == SnackbarResult.ActionPerformed) item.action?.invoke()
                    }
                }
                EtState.pendingImport?.let { raw ->
                    ImportInviteDialog(
                        raw = raw,
                        networks = app.networks,
                        onConfirm = {
                            consumedKey = linkKey(raw)
                            EtState.pendingImport = null
                            importText(raw)
                            // 确认导入即视为完成引导。
                            AppStore.markOnboarded(this)
                            onboarded = true
                        },
                        onDismiss = {
                            // 取消也记为已处理：旋转重建不会把已关掉的弹窗重放出来；
                            // 用户再次点击同一条链接会走 onNewIntent，那里会清空去重键。
                            consumedKey = linkKey(raw)
                            EtState.pendingImport = null
                            EtState.log("已取消导入邀请")
                        },
                    )
                }
                if (!onboarded) {
                    BackHandler {
                        AppStore.markOnboarded(this)
                        onboarded = true
                    }
                    Onboarding {
                        AppStore.markOnboarded(this)
                        onboarded = true
                    }
                } else {
                    // 调试意图只在 NavHost 已创建后执行，避免引导页阶段 navigate 到空图。
                    LaunchedEffect(pendingReset, pendingRoute) {
                        if (pendingReset) {
                            pendingReset = false
                            vm.closeRemoteDesktop()
                            navController.popBackStack(ShellRoute, inclusive = false)
                        }
                        pendingRemoteDesktop?.let { target ->
                            pendingRemoteDesktop = null
                            if (vm.openRemoteDesktop(target)) {
                                navController.navigatePage(RemoteDesktopViewerRoute)
                            } else {
                                navController.navigatePage(RemoteDesktopRoute)
                            }
                            return@LaunchedEffect
                        }
                        pendingRoute?.let { route ->
                            pendingRoute = null
                            navController.navigatePage(route)
                        }
                    }
                    BoxWithConstraints(androidx.compose.ui.Modifier.fillMaxSize()) {
                        val expanded = maxWidth >= WindowLayout.expandedMinWidth
                        Scaffold(
                            containerColor = MaterialTheme.colorScheme.background,
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            bottomBar = {
                                // 所有宽度都用底部导航；大屏只限制内容宽度，不换成侧栏。
                                if (atShell) BottomBar(tab = app.tab, onSelect = vm::setTab)
                            },
                        ) { padding ->
                            // 把 Scaffold 的 inset 同时标记为已消费，页面内的 imePadding/系统栏 padding 不会再叠加一层。
                            val contentModifier = androidx.compose.ui.Modifier
                                .padding(padding)
                                .consumeWindowInsets(padding)
                            CompositionLocalProvider(
                                LocalNavController provides navController,
                                LocalPageHorizontalPadding provides if (expanded) 32.dp else 20.dp,
                            ) {
                                SharedTransitionLayout(modifier = contentModifier.fillMaxSize()) {
                                    val sharedScope = this
                                    NavHost(
                                    navController = navController,
                                    startDestination = ShellRoute,
                                    modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                                    enterTransition = {
                                        fadeIn(
                                            animationSpec = tween(Motion.OverlayEnterMs, easing = Motion.Enter),
                                        ) + slideInHorizontally(
                                            animationSpec = tween(Motion.OverlayEnterMs, easing = Motion.Enter),
                                            initialOffsetX = { it / 12 },
                                        )
                                    },
                                    exitTransition = {
                                        fadeOut(
                                            animationSpec = tween(Motion.OverlayExitMs, easing = Motion.Exit),
                                        ) + slideOutHorizontally(
                                            animationSpec = tween(Motion.OverlayExitMs, easing = Motion.Exit),
                                            targetOffsetX = { -it / 16 },
                                        )
                                    },
                                    popEnterTransition = {
                                        fadeIn(
                                            animationSpec = tween(Motion.OverlayEnterMs, easing = Motion.Enter),
                                        ) + slideInHorizontally(
                                            animationSpec = tween(Motion.OverlayEnterMs, easing = Motion.Enter),
                                            initialOffsetX = { -it / 16 },
                                        )
                                    },
                                    popExitTransition = {
                                        fadeOut(
                                            animationSpec = tween(Motion.OverlayExitMs, easing = Motion.Exit),
                                        ) + slideOutHorizontally(
                                            animationSpec = tween(Motion.OverlayExitMs, easing = Motion.Exit),
                                            targetOffsetX = { it / 12 },
                                        )
                                    },
                                ) {
                                    composable<ShellRoute> {
                                        val animatedScope = this
                                        Box(
                                            androidx.compose.ui.Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.TopCenter,
                                        ) {
                                            Box(
                                                androidx.compose.ui.Modifier
                                                    .widthIn(max = WindowLayout.contentMaxWidth)
                                                    .fillMaxSize(),
                                            ) {
                                                Shell(
                                                    modifier = androidx.compose.ui.Modifier
                                                        .fillMaxSize(),
                                                    tab = app.tab,
                                                    tabStates = tabStates,
                                                    app = app,
                                                    connection = connection,
                                                    vm = vm,
                                                    sharedScope = sharedScope,
                                                    animatedScope = animatedScope,
                                                    onExit = { finish() },
                                                    onConnect = ::connectClicked,
                                                    onDisconnect = ::disconnectClicked,
                                                    onImport = ::importText,
                                                    onSelect = ::selectNetwork,
                                                    onShare = ::shareInvite,
                                                    onOpenService = ::openService,
                                                    onOpenRemoteDesktop = {
                                                        navController.navigatePage(RemoteDesktopRoute)
                                                    },
                                                    onRemoveNetwork = ::removeNetwork,
                                                    onScan = ::startScan,
                                                    onLanguage = ::setLanguage,
                                                    onOpenLogs = {
                                                        vm.setTab(Tab.Settings)
                                                        vm.setLogsExpanded(true)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    composable<DetailRoute> {
                                        DetailScreen(
                                            androidx.compose.ui.Modifier.fillMaxSize(),
                                            networkName = app.networkName,
                                            connection = connection,
                                            sharedScope = sharedScope,
                                            animatedScope = this,
                                        )
                                    }
                                    composable<PerAppRoute> {
                                        PerAppScreen(
                                            androidx.compose.ui.Modifier.fillMaxSize(),
                                            initialMode = app.perAppMode,
                                            initialAllowed = app.allowedApps,
                                            onPersist = vm::setPerApp,
                                        )
                                    }
                                    composable<NewNetworkRoute> {
                                        NewNetworkScreen(
                                            androidx.compose.ui.Modifier.fillMaxSize(),
                                            servers = app.servers,
                                        ) { toml ->
                                            importText(toml)
                                            vm.setTab(Tab.Networks)
                                            navController.popBackStack()
                                        }
                                    }
                                    composable<EditRoute> { entry ->
                                        val route = entry.toRoute<EditRoute>()
                                        val net = vm.appState.value.networks.firstOrNull { it.id == route.id }
                                        if (net != null) {
                                            EditScreen(
                                                androidx.compose.ui.Modifier.fillMaxSize(),
                                                net.toml,
                                                servers = app.servers,
                                                serverStatus = app.serverStatus,
                                            ) { edited ->
                                                val wasActive = net.id == vm.appState.value.selectedId &&
                                                    (EtState.state == ConnState.Connected || EtState.state == ConnState.Connecting)
                                                ConfigStore.update(this@MainActivity, net.id, edited)
                                                refreshConfig()
                                                val savedName = Invite.networkNameOf(edited).orEmpty()
                                                EtState.log("已保存 $savedName")
                                                EtState.notice(getString(R.string.app_saved_network, savedName))
                                                if (wasActive) {
                                                    // 当前连接中的配置变了：重启内核让新配置生效。
                                                    startService(
                                                        Intent(this@MainActivity, EasyTierVpnService::class.java)
                                                            .setAction(EasyTierVpnService.ACTION_RESTART),
                                                    )
                                                }
                                            }
                                        } else {
                                            // 网络已被删除：目的页失去目标，直接退回壳层。
                                            LaunchedEffect(route.id) { navController.popBackStack() }
                                        }
                                    }
                                    composable<ShareQrRoute> { entry ->
                                        ShareQrScreen(
                                            androidx.compose.ui.Modifier.fillMaxSize(),
                                            entry.toRoute<ShareQrRoute>().netId,
                                        )
                                    }
                                    composable<RemoteDesktopRoute> {
                                        RemoteDesktopScreen(
                                            modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                                            prefs = app.remoteDesktopPrefs,
                                            onPrefsChange = vm::setRemoteDesktopPrefs,
                                            onConnect = { target ->
                                                if (vm.openRemoteDesktop(target)) {
                                                    navController.navigatePage(RemoteDesktopViewerRoute)
                                                }
                                            },
                                            onOpenHost = {
                                                navController.navigatePage(RemoteDesktopHostRoute)
                                            },
                                            lanScope = remoteLanScope,
                                        )
                                    }
                                    composable<RemoteDesktopViewerRoute> {
                                        // 跳转前 EtState 已同步写入；直接取当前会话，避免 StateFlow
                                        // 首帧仍为 null 时被误判为进程恢复并立刻退栈。
                                        val session = vm.currentRemoteDesktopSession()
                                        if (session == null || remoteLanScope == null) {
                                            LaunchedEffect(Unit) {
                                                if (session != null) vm.closeRemoteDesktop()
                                                val entry = navController.currentBackStackEntry
                                                if (entry?.destination?.hasRoute<RemoteDesktopViewerRoute>() == true) {
                                                    navController.popBackStack()
                                                }
                                            }
                                        } else {
                                            RemoteDesktopViewerScreen(
                                                modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                                                target = session.target,
                                                prefs = session.prefs,
                                                onDisconnect = {
                                                    vm.closeRemoteDesktop()
                                                    navController.popBackStack()
                                                },
                                            )
                                        }
                                    }
                                    composable<RemoteDesktopHostRoute> {
                                        RemoteDesktopHostScreen(
                                            modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                                            state = app.screenShare,
                                            lanScope = remoteLanScope,
                                            onStart = ::requestScreenShare,
                                            onStop = vm::stopScreenShare,
                                            onSetControl = vm::setScreenShareControl,
                                            onOpenAccessibility = ::openAccessibilitySettings,
                                            onRefresh = vm::refreshScreenShareState,
                                            onCopyLink = vm::copyScreenShareLink,
                                        )
                                    }
                                    composable<UpdateRoute> {
                                        UpdateScreen(androidx.compose.ui.Modifier.fillMaxSize())
                                    }
                                }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::vm.isInitialized) vm.refreshScreenShareState()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // 更新 getIntent()：否则 Activity 重建时会拿最早的启动 Intent 重放，覆盖刚处理的链接。
        setIntent(intent)
        // 实时送达的深链是新的用户动作，不是重建重放：清掉去重哈希，允许再次导入同一条邀请。
        if (intent.data != null) consumedKey = null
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
        val language = intent?.getStringExtra("language")
        val remoteAddress = intent?.getStringExtra("remote")
        if (!hasTab && !hasScreen && action == null && theme == null && language == null && remoteAddress == null) return
        // 调试机上 adb input 常被系统收走，这里留一个口子直接走连接/断开逻辑。
        when (action) {
            // 验收状态恢复：等价于旋转/配置变更，重建后走 restoreUiState。
            "recreate" -> {
                recreate()
                return
            }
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
            // 验收返回栈：走真实的 OnBackPressedDispatcher，等价于按返回键。
            "back" -> {
                onBackPressedDispatcher.onBackPressed()
                return
            }
        }
        // --es theme system|light|dark：截图和手测外观用，也会持久化。
        if (theme != null) {
            val mode = when (theme) {
                "light", "dark" -> theme
                else -> "system"
            }
            vm.setTheme(mode)
            if (!hasTab && !hasScreen && language == null && remoteAddress == null) return
        }
        // 先把二级页面退回壳层，避免上一次调试留下的状态叠在上面
        pendingReset = true
        intent?.getStringExtra("tab")?.let { name ->
            Tab.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { vm.setTab(it) }
        }
        // --es language zh|en：走设置页同一条切换路径；切换后需要重建 Activity 应用新资源。
        if (language != null) {
            val normalized = AppLanguage.normalize(language)
            if (normalized != AppStore.language(this)) {
                setLanguage(normalized)
                return
            }
        }
        pendingRoute = if (remoteAddress != null) {
            when (
                val parsed = RemoteDesktop.parseTarget(
                    input = remoteAddress,
                    token = intent.getStringExtra("remoteToken").orEmpty(),
                )
            ) {
                is RemoteDesktopParseResult.Success -> {
                    pendingRemoteDesktop = parsed.target
                    null
                }
                is RemoteDesktopParseResult.Failure -> RemoteDesktopRoute
            }
        } else {
            when (intent?.getStringExtra("screen")) {
                "perapp" -> PerAppRoute
                "detail" -> DetailRoute
                "new" -> NewNetworkRoute
                "update" -> UpdateRoute
                "edit" -> vm.appState.value.networks.firstOrNull()?.let { EditRoute(it.id) }
                "qr" -> vm.appState.value.networks.firstOrNull()?.let { ShareQrRoute(it.id) }
                "remote" -> RemoteDesktopRoute
                "remotehost" -> RemoteDesktopHostRoute
                else -> null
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
        outState.putString(KEY_CONSUMED_LINK, consumedKey)
        outState.putString(KEY_TAB, EtState.tab.name)
        // 二级页面的返回栈由 NavHost 自己保存；路由只含 id，不含 TOML/密钥。
    }

    /**
     * 外部（浏览器/其他应用）传来的邀请链接：只认邀请 scheme，且必须经用户确认后才导入。
     * 不能直接落盘——任意应用都能启动本 Activity 并发一条含 peer/secret 的 TOML 进来。
     */
    private fun handleIncoming(intent: Intent?) {
        val uri = intent?.data ?: return
        // 只接受带 // 的邀请链接；bin:<任意文本> 这类不透明 URI 会把裸 TOML 当邀请放进来。
        val lower = uri.toString().lowercase()
        // 应用内深链与邀请 scheme 分开，避免把页面地址当邀请解析。
        if (lower.startsWith("bintier://")) {
            val uriKey = linkKey(uri.toString())
            // 同一次启动/旋转重建重放同一 Intent 时不再重复导航；onNewIntent 会清空去重键。
            if (uriKey == consumedKey) return
            when (uri.host?.lowercase()) {
                "detail" -> {
                    consumedKey = uriKey
                    pendingReset = true
                    pendingRoute = DetailRoute
                }
                "settings" -> {
                    consumedKey = uriKey
                    pendingReset = true
                    // 清掉此前排队的目的页，避免引导结束后详情页盖过设置页。
                    pendingRoute = null
                    vm.setTab(Tab.Settings)
                }
            }
            return
        }
        val raw = when {
            lower.startsWith("bineasytier://") -> "bineasytier://" + uri.toString().substring(14)
            lower.startsWith("bin://") -> "bin://" + uri.toString().substring(6)
            else -> return
        }
        // 已确认导入过的链接不再重复处理（Activity 重建会重放启动 Intent）。
        if (linkKey(raw) == consumedKey) return
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("trusted", false) == true) {
            // 调试机 adb 无法点确认弹窗：带 --ez trusted true 时按已确认处理（仅 debug 包）。
            consumedKey = linkKey(raw)
            importText(raw)
            AppStore.markOnboarded(this)
            onboarded = true
            return
        }
        EtState.pendingImport = raw
    }

    /** 邀请链接只以哈希形式参与去重，避免带密钥的原文进入系统 Bundle。 */
    private fun linkKey(raw: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }

    private fun refreshConfig() {
        vm.refreshFromStores()
    }

    private fun importText(text: String) {
        val wasActive = EtState.state == ConnState.Connected || EtState.state == ConnState.Connecting
        if (vm.importInvite(text) == null) {
            EtState.log("导入失败：不是有效的邀请链接或 TOML")
            EtState.notice(getString(R.string.app_import_failed))
        } else if (wasActive) {
            // 新导入的网络会成为当前网络：让服务停旧启新，避免界面显示新网络、内核仍是旧配置。
            startService(
                Intent(this, EasyTierVpnService::class.java).setAction(EasyTierVpnService.ACTION_RESTART),
            )
        }
    }

    private fun selectNetwork(id: String) {
        // 连接中切换：交给服务串行做「停旧→起新」，不再用 UI 层定时器抢跑。
        if (vm.selectNetwork(id)) {
            startService(
                Intent(this, EasyTierVpnService::class.java)
                    .setAction(EasyTierVpnService.ACTION_RESTART),
            )
        }
    }

    private fun removeNetwork(id: String) {
        // 删掉的正是正在连的网络：旧配置已不在，内核不能继续按它跑，先断开。
        if (vm.removeNetwork(id)) {
            disconnectClicked()
        }
    }

    private fun shareInvite(id: String) {
        val net = ConfigStore.list(this).firstOrNull { it.id == id } ?: run {
            EtState.log("网络已不存在")
            return
        }
        if (Invite.toLink(net.toml) == null) {
            EtState.log("这条配置无法生成邀请链接")
            return
        }
        pendingRoute = ShareQrRoute(net.id)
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
                cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_clip_service_address), url))
                EtState.log("没有能打开 $url 的应用，地址已复制")
                EtState.notice(getString(R.string.app_no_app_to_open))
            }
    }

    private fun startScan() {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt(getString(R.string.app_scan_prompt))
            setBeepEnabled(false)
            setOrientationLocked(true)
        }
        runCatching { scanLauncher.launch(options) }
            .onFailure { EtState.log("打不开扫码界面：${it.message}") }
    }

    private fun connectClicked() {
        // 连点/重复触发不会再走一遍授权与启动流程。
        if (connectInFlight || EtState.state == ConnState.Connecting) return
        if (vm.appState.value.networks.isEmpty()) {
            vm.setTab(Tab.Networks)
            EtState.log("还没有网络，先导入一个")
            EtState.notice(getString(R.string.app_no_networks))
            return
        }
        connectInFlight = true
        // 代理型实例不需要 VPN 授权。
        val cfg = ConfigStore.current(this)?.toml
        if (cfg != null && Invite.socks5Port(cfg) != null) {
            startVpn()
            return
        }
        val prepare = VpnService.prepare(this)
        if (prepare != null) {
            runCatching { vpnConsent.launch(prepare) }
                .onFailure {
                    connectInFlight = false
                    EtState.log("打不开 VPN 授权界面：${it.message}")
                    EtState.set(ConnState.Failed, getString(R.string.app_vpn_launch_failed))
                }
            return
        }
        askNotificationThenStart()
    }

    private fun askNotificationThenStart() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            // 通知权限只是常驻提示，请求失败不该挡住连接，直接降级继续。
            runCatching { notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) }
                .onFailure { startVpn() }
            return
        }
        startVpn()
    }

    private fun startVpn() {
        // 无论成功与否都结束本次流程，失败由上方的状态与日志体现。
        connectInFlight = false
        runCatching {
            startForegroundService(
                Intent(this, EasyTierVpnService::class.java).setAction(EasyTierVpnService.ACTION_START),
            )
        }.onFailure {
            EtState.log("启动 VPN 服务失败：${it.message}")
            EtState.set(ConnState.Failed, getString(R.string.app_vpn_service_start_failed))
        }
    }

    private fun disconnectClicked() {
        // 连点/连按不会重复下发 STOP：服务端虽有兜底，但这能省掉一次无意义的启停。
        if (EtState.state == ConnState.Idle) return
        startService(Intent(this, EasyTierVpnService::class.java).setAction(EasyTierVpnService.ACTION_STOP))
    }

    private fun requestScreenShare() {
        if (EtState.lanScope == null) {
            EtState.notice(getString(R.string.screen_share_requires_lan))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            screenShareNotifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            launchScreenShareConsent()
        }
    }

    private fun launchScreenShareConsent() {
        val manager = getSystemService(MediaProjectionManager::class.java)
        runCatching {
            screenShareProjection.launch(manager.createScreenCaptureIntent())
        }.onFailure {
            EtState.log("无法打开录屏授权：${it.message}")
            vm.setScreenShareError(ScreenShareError.CaptureFailed)
        }
    }

    private fun openAccessibilitySettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }.onFailure {
            EtState.log("无法打开无障碍设置：${it.message}")
            EtState.notice(getString(R.string.screen_share_control_unavailable))
        }
    }

    private fun setLanguage(language: String) {
        val normalized = AppLanguage.normalize(language)
        if (normalized == AppStore.language(this)) return
        vm.setLanguage(normalized)
        if (EtState.state != ConnState.Idle) {
            runCatching {
                startService(
                    Intent(this, EasyTierVpnService::class.java)
                        .setAction(EasyTierVpnService.ACTION_REFRESH_NOTIFICATION),
                )
            }
        }
        ScreenShareService.refreshNotification(this)
        recreate()
    }

    private companion object {
        const val KEY_CONSUMED_LINK = "consumed_link"
        const val KEY_TAB = "ui_tab"
    }
}

/** 外部邀请链接的确认弹窗：展示网络名与规模，同名网络会被覆盖时给出警告。 */
@Composable
private fun ImportInviteDialog(
    raw: String,
    networks: List<Net>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val toml = remember(raw) { Invite.toToml(raw) }
    val parsedName = remember(toml) { toml?.let { Invite.networkNameOf(it) } }
    val name = parsedName ?: stringResource(R.string.app_unknown_network)
    val peerCount = remember(toml) { toml?.let { Regex("""(?m)^\[\[peer]]""").findAll(it).count() } ?: 0 }
    val proxyCount = remember(toml) { toml?.let { Regex("""(?m)^\[\[proxy_network]]""").findAll(it).count() } ?: 0 }
    val overwrite = remember(parsedName, networks) { parsedName != null && networks.any { it.name == parsedName } }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.app_import_dialog_title), style = MaterialTheme.typography.titleLarge) },
        text = {
            if (toml == null) {
                Text(stringResource(R.string.app_import_invalid), color = TextSecondary)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.app_import_network_name, name),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary,
                    )
                    Text(
                        stringResource(
                            R.string.app_import_node_summary,
                            pluralStringResource(R.plurals.app_import_node_count, peerCount, peerCount),
                            pluralStringResource(R.plurals.app_import_subnet_count, proxyCount, proxyCount),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    if (overwrite) {
                        Text(
                            stringResource(R.string.app_import_overwrite_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = Danger,
                        )
                    }
                    Text(
                        stringResource(R.string.app_import_source_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }
        },
        confirmButton = {
            val validName = parsedName != null
            TextButton(onClick = onConfirm, enabled = toml != null && validName) {
                Text(stringResource(R.string.app_import_confirm), color = Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.app_cancel), color = TextSecondary)
            }
        },
    )
}

@Composable
private fun BottomBar(tab: Tab, onSelect: (Tab) -> Unit) {
    Column {
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 0.dp,
        ) {
            Tab.entries.forEach { item ->
                NavigationBarItem(
                    selected = tab == item,
                    onClick = { onSelect(item) },
                    modifier = androidx.compose.ui.Modifier.testTag("tab_${item.name}"),
                    icon = {
                        Icon(item.icon, contentDescription = stringResource(item.label))
                    },
                    label = {
                        Text(stringResource(item.label), style = MaterialTheme.typography.bodySmall)
                    },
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
}

enum class Tab(@StringRes val label: Int, val icon: ImageVector) {
    Home(R.string.app_tab_home, Icons.Outlined.Home),
    Networks(R.string.app_tab_networks, Icons.Outlined.Lan),
    Services(R.string.app_tab_services, Icons.Outlined.Apps),
    Servers(R.string.app_tab_servers, Icons.Outlined.Dns),
    Settings(R.string.app_tab_settings, Icons.Outlined.Settings),
}

@Composable
private fun Shell(
    modifier: androidx.compose.ui.Modifier,
    tab: Tab,
    tabStates: androidx.compose.runtime.saveable.SaveableStateHolder,
    app: AppUiState,
    connection: ConnectionUiState,
    vm: MainViewModel,
    sharedScope: SharedTransitionScope?,
    animatedScope: AnimatedVisibilityScope?,
    onExit: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onImport: (String) -> Unit,
    onSelect: (String) -> Unit,
    onShare: (String) -> Unit,
    onOpenService: (ServiceItem) -> Unit,
    onOpenRemoteDesktop: () -> Unit,
    onRemoveNetwork: (String) -> Unit,
    onScan: () -> Unit,
    onLanguage: (String) -> Unit,
    onOpenLogs: () -> Unit,
) {
    // 壳层内的返回：先回首页 tab，已经在首页才退出。
    // 只在壳层真正处于 RESUMED 时启用：覆盖层入场动画期间旧壳层仍在组合，不能抢走返回事件。
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    BackHandler(enabled = lifecycleState == Lifecycle.State.RESUMED) {
        if (tab != Tab.Home) vm.setTab(Tab.Home) else onExit()
    }
    // 每个 tab 各自一个 SaveableStateProvider，Crossfade 才能同时组合新旧页面做淡入淡出。
    Crossfade(
        targetState = tab,
        animationSpec = tween(Motion.FeedbackMs, easing = Motion.Standard),
        label = "tab",
    ) { current ->
        tabStates.SaveableStateProvider(current.name) {
            when (current) {
                Tab.Home -> HomeScreen(
                    modifier = modifier,
                    connection = connection,
                    hasConfig = app.hasConfig,
                    networkName = app.networkName,
                    onConnect = onConnect,
                    onDisconnect = onDisconnect,
                    onOpenLogs = onOpenLogs,
                    onGoNetworks = { vm.setTab(Tab.Networks) },
                    sharedScope = sharedScope,
                    animatedScope = animatedScope,
                )
                Tab.Networks -> NetworksScreen(
                    modifier = modifier,
                    networks = app.networks,
                    selectedId = app.selectedId,
                    members = app.members,
                    onImport = onImport,
                    onSelect = onSelect,
                    onShare = onShare,
                    onRemove = onRemoveNetwork,
                    onScan = onScan,
                    onAddMember = vm::addMember,
                    onRemoveMember = vm::removeMember,
                )
                Tab.Services -> ServicesScreen(
                    modifier = modifier,
                    services = app.services,
                    serviceStatus = connection.serviceStatus,
                    onOpenRemoteDesktop = onOpenRemoteDesktop,
                    onOpenService = onOpenService,
                    onAddService = vm::addService,
                    onRemoveService = vm::removeService,
                )
                Tab.Servers -> ServersScreen(
                    modifier = modifier,
                    servers = app.servers,
                    serverStatus = app.serverStatus,
                    serverProbing = app.serverProbing,
                    onStartProbe = vm::startServerProbing,
                    onStopProbe = vm::stopServerProbing,
                    onAddServer = vm::addServer,
                    onRemoveServer = vm::removeServer,
                    onCopyServer = vm::copyServer,
                )
                Tab.Settings -> SettingsScreen(
                    modifier = modifier,
                    themeMode = app.themeMode,
                    language = app.language,
                    perAppMode = app.perAppMode,
                    allowedCount = app.allowedApps.size,
                    logsExpanded = app.logsExpanded,
                    logs = connection.logs,
                    onTheme = vm::setTheme,
                    onLanguage = onLanguage,
                    onToggleLogs = { vm.setLogsExpanded(!app.logsExpanded) },
                )
            }
        }
    }
}
