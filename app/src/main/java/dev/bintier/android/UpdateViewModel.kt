package dev.bintier.android

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** 全局下载闸门：旧下载在阻塞读上收尾前，禁止再开第二个下载写同一个缓存包。 */
private val downloadInFlight = AtomicBoolean(false)

internal sealed interface UpdateState {
    data object Checking : UpdateState
    data class UpToDate(val version: String) : UpdateState
    data class Available(val latest: UpdateChecker.Latest) : UpdateState
    data class Downloading(val percent: Int) : UpdateState
    data class Ready(val file: File, val version: String) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/** 检查更新与下载：状态放在 ViewModel 里，旋转/重建后下载进度与结果都不丢。 */
internal class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Checking)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var checkJob: Job? = null

    init {
        check()
    }

    fun check() {
        checkJob?.cancel()
        _state.value = UpdateState.Checking
        checkJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { UpdateChecker.best(AppLanguage.wrap(getApplication())) }
            }
            _state.value = result.fold(
                onSuccess = { list ->
                    val newest = list.first()
                    if (UpdateChecker.newer(newest.version, UpdateChecker.currentVersion())) {
                        UpdateState.Available(newest)
                    } else {
                        UpdateState.UpToDate(UpdateChecker.currentVersion())
                    }
                },
                onFailure = { UpdateState.Failed(it.message ?: getApplication<Application>().appString(R.string.update_error_network)) },
            )
        }
    }

    fun download(asset: UpdateChecker.Asset, version: String) {
        if (!downloadInFlight.compareAndSet(false, true)) {
            EtState.notice(getApplication<Application>().appString(R.string.update_download_in_progress))
            return
        }
        _state.value = UpdateState.Downloading(0)
        viewModelScope.launch {
            val job = coroutineContext[Job]
            try {
                // 只在下载时取 Application，不把 Context 存成长期字段。
                val app = getApplication<Application>()
                val file = withContext(Dispatchers.IO) {
                    UpdateChecker.download(
                        ctx = AppLanguage.wrap(app),
                        asset = asset,
                        onProgress = { p -> _state.value = UpdateState.Downloading(p) },
                        isActive = { job?.isActive == true },
                    )
                }
                _state.value = UpdateState.Ready(file, version)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                // 页面已关闭导致的取消不写失败态。
                if (job?.isActive != false) {
                    _state.value = UpdateState.Failed(e.message ?: getApplication<Application>().appString(R.string.update_error_download))
                }
            } finally {
                downloadInFlight.set(false)
            }
        }
    }
}
