package dev.bintier.android

import android.app.Application
import android.graphics.drawable.Drawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class AppEntry(val pkg: String, val label: String, val icon: ImageBitmap?)

/** 分应用列表：读取放到 ViewModel 的 IO 协程，页面重建（旋转/进出覆盖层）不用重读图标。 */
internal class PerAppViewModel(application: Application) : AndroidViewModel(application) {
    var apps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set

    private var loadJob: Job? = null
    private var loadStarted = false

    /** 页面首次进入时加载；旋转重建复用 ViewModel 已有列表，不重读图标也不闪加载态。 */
    fun ensureLoaded() {
        if (!loadStarted) reload()
    }

    fun reload() {
        loadStarted = true
        loadJob?.cancel()
        loading = true
        failed = false
        loadJob = viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val ctx = getApplication<Application>()
                    val pm = ctx.packageManager
                    pm.getInstalledApplications(0)
                        .asSequence()
                        .filter { it.packageName != ctx.packageName }
                        .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                        .map {
                            val icon = runCatching {
                                (pm.getApplicationIcon(it.packageName) as Drawable)
                                    .toBitmap(96, 96)
                                    .asImageBitmap()
                            }.getOrNull()
                            AppEntry(it.packageName, pm.getApplicationLabel(it).toString(), icon)
                        }
                        .sortedBy { it.label.lowercase() }
                        .toList()
                }.onFailure {
                    EtState.log("读取应用列表失败: ${it.message}")
                }.getOrNull()
            }
            if (loaded != null) {
                apps = loaded
            } else {
                // 保留上一次读到的列表；初次失败时页面会落到「读不到应用列表」提示。
                failed = true
            }
            loading = false
        }
    }
}