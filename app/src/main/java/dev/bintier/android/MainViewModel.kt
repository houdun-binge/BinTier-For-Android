package dev.bintier.android

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * UI 状态与动作的唯一入口。
 *
 * 数据仍落在 [EtState]（VpnService 与服务同进程，必须共享同一份运行态），
 * 但页面不再直接读写它：这里把状态打包成两份 StateFlow，并集中处理持久化动作。
 */
internal class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext: Application get() = getApplication()
    private var probeJob: Job? = null

    // 先载入持久化数据，StateFlow 的初始快照就不会是一份空列表。
    init { refreshFromStores() }

    private fun appSnapshot(): AppUiState = AppUiState(
        tab = EtState.tab,
        themeMode = EtState.themeMode,
        language = EtState.language,
        networks = EtState.networks,
        selectedId = EtState.selectedId,
        networkName = EtState.networkName,
        services = EtState.services,
        servers = EtState.servers,
        members = EtState.members,
        perAppMode = EtState.perAppMode,
        allowedApps = EtState.allowedApps,
        logsExpanded = EtState.logsExpanded,
        serverStatus = EtState.serverStatus,
        serverProbing = EtState.serverProbing,
    )

    private fun connectionSnapshot(): ConnectionUiState = ConnectionUiState(
        state = EtState.state,
        detail = EtState.detail,
        nodes = EtState.nodes,
        events = EtState.events,
        rxRate = EtState.rxRate,
        txRate = EtState.txRate,
        rxHistory = EtState.rxHistory.toList(),
        txHistory = EtState.txHistory.toList(),
        serviceStatus = EtState.serviceStatus,
        logs = EtState.logs.toList(),
    )

    val appState: StateFlow<AppUiState> = snapshotFlow { appSnapshot() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, appSnapshot())

    val connection: StateFlow<ConnectionUiState> = snapshotFlow { connectionSnapshot() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, connectionSnapshot())

    /** 从加密存储重新载入业务数据；Activity 启动和写操作后调用。 */
    fun refreshFromStores() {
        EtState.language = AppStore.language(appContext)
        EtState.networks = ConfigStore.list(appContext)
        EtState.selectedId = ConfigStore.selectedId(appContext) ?: EtState.networks.firstOrNull()?.id
        EtState.networkName = ConfigStore.current(appContext)?.name ?: ""
        EtState.services = AppStore.services(appContext)
        EtState.servers = AppStore.servers(appContext)
        EtState.members = AppStore.members(appContext)
        EtState.perAppMode = AppStore.perAppMode(appContext)
        EtState.allowedApps = AppStore.allowedApps(appContext)
    }

    fun setTab(tab: Tab) {
        EtState.tab = tab
    }

    fun setTheme(mode: String) {
        EtState.themeMode = mode
        AppStore.setThemeMode(appContext, mode)
    }

    fun setLanguage(language: String) {
        EtState.language = AppLanguage.normalize(language)
        AppStore.setLanguage(appContext, EtState.language)
    }

    fun setLogsExpanded(expanded: Boolean) {
        EtState.logsExpanded = expanded
    }

    /** 返回导入的网络；失败时返回 null，由调用方提示。 */
    fun importInvite(raw: String): Net? {
        val toml = Invite.toToml(raw) ?: return null
        val net = ConfigStore.add(appContext, toml)
        refreshFromStores()
        EtState.tab = Tab.Home
        EtState.log("已导入 ${net.name}")
        EtState.notice(appContext.appString(R.string.app_imported_network, net.name))
        return net
    }

    /** 返回原先是否处于连接中，调用方据此决定是否让服务重启。 */
    fun selectNetwork(id: String): Boolean {
        if (id == EtState.selectedId) return false
        val wasActive = EtState.state == ConnState.Connected || EtState.state == ConnState.Connecting
        ConfigStore.select(appContext, id)
        refreshFromStores()
        EtState.log("已切换到 ${EtState.networkName}")
        EtState.notice(appContext.appString(R.string.app_switched_network, EtState.networkName))
        return wasActive
    }

    /** 返回是否需要在移除后断开：删掉的正是当前连接中的网络。 */
    fun removeNetwork(id: String): Boolean {
        val wasActive = EtState.state == ConnState.Connected || EtState.state == ConnState.Connecting
        val removingCurrent = id == EtState.selectedId
        ConfigStore.remove(appContext, id)
        refreshFromStores()
        EtState.log("已移除网络")
        EtState.notice(appContext.appString(R.string.app_network_removed))
        return wasActive && removingCurrent
    }

    fun addMember(name: String, role: String) {
        AppStore.addMember(appContext, name, role)
        EtState.members = AppStore.members(appContext)
    }

    fun removeMember(id: String) {
        AppStore.removeMember(appContext, id)
        EtState.members = AppStore.members(appContext)
    }

    fun addService(name: String, url: String, type: String) {
        AppStore.addService(appContext, name, url, "", type)
        EtState.services = AppStore.services(appContext)
    }

    fun removeService(id: String) {
        AppStore.removeService(appContext, id)
        EtState.services = AppStore.services(appContext)
    }

    fun addServer(uri: String, note: String) {
        AppStore.addServer(appContext, uri, note)
        EtState.servers = AppStore.servers(appContext)
        restartProbingIfActive()
    }

    fun removeServer(server: ServerItem) {
        val index = EtState.servers.indexOfFirst { it.id == server.id }.coerceAtLeast(0)
        val label = server.note.ifBlank { server.uri }
        AppStore.removeServer(appContext, server.id)
        EtState.servers = AppStore.servers(appContext)
        EtState.serverStatus = EtState.serverStatus - server.uri
        EtState.serverProbing = EtState.serverProbing - server.uri
        EtState.notice(
            appContext.appString(R.string.app_server_removed, label),
            appContext.appString(R.string.app_undo),
        ) {
            AppStore.restoreServer(appContext, server, index)
            EtState.servers = AppStore.servers(appContext)
            EtState.serverProbing = EtState.serverProbing - server.uri
            restartProbingIfActive()
        }
        restartProbingIfActive()
    }

    fun copyServer(uri: String) {
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(appContext.appString(R.string.app_clip_server_address), uri))
        EtState.log("已复制 $uri")
        EtState.notice(appContext.appString(R.string.app_server_copied, uri))
    }

    fun setPerApp(mode: String, allowed: Set<String>) {
        AppStore.setPerApp(appContext, mode, allowed)
        EtState.perAppMode = mode
        EtState.allowedApps = allowed
    }

    /** 服务器页可见时启动探测循环，离开页面时停止。 */
    fun startServerProbing() {
        if (probeJob?.isActive == true) return
        probeJob = viewModelScope.launch {
            while (true) {
                val list = EtState.servers
                val uris = list.map { it.uri }.toSet()
                EtState.serverStatus = EtState.serverStatus.filterKeys { it in uris }
                EtState.serverProbing = uris
                for (s in list) {
                    val result = withContext(Dispatchers.IO) { Probe.server(s.uri) }
                    if (EtState.servers.any { it.id == s.id }) {
                        EtState.serverStatus = EtState.serverStatus + (s.uri to result)
                    }
                    EtState.serverProbing = EtState.serverProbing - s.uri
                }
                delay(20_000)
            }
        }
    }

    fun stopServerProbing() {
        probeJob?.cancel()
        probeJob = null
        EtState.serverProbing = emptySet()
    }

    private fun restartProbingIfActive() {
        if (probeJob?.isActive == true) {
            probeJob?.cancel()
            probeJob = null
            startServerProbing()
        }
    }
}
