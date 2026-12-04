package moe.nnka.nethunter.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.nnka.nethunter.DynamicLoader
import moe.nnka.nethunter.NnkaConstant
import moe.nnka.nethunter.runtime.SingletonKaliDownloader
import java.io.File
import java.io.IOException

/**
 * Represents the current state of the Kali NetHunter installation process.
 *
 * @property Idle The default state before any installation activity has started.
 * @property Downloading The rootfs image is currently being downloaded.
 * @property Extracting The downloaded archive is being unpacked and set up in the filesystem.
 * @property Done The installation process has finished successfully.
 * @property Error An issue occurred during the download or extraction phase.
 */
enum class InstallPhase { Idle, Downloading, Extracting, Done, Error }

data class InstallUiState(
    val phase: InstallPhase = InstallPhase.Idle,
    val progress: Float = 0f,
    val downloaded: Long = 0L,
    val total: Long = 0L,
    val resultFile: File? = null,
    val error: String? = null
) {
    val isRunning: Boolean
        get() = phase == InstallPhase.Downloading || phase == InstallPhase.Extracting
}

class HomeViewModel : ViewModel() {

    private val dynamicLoader: DynamicLoader by lazy { DynamicLoader() }

    private val _state = MutableStateFlow(InstallUiState())
    val state: StateFlow<InstallUiState> = _state.asStateFlow()

    private val logLines = ArrayDeque<String>(150)
    private val _terminalLog = MutableStateFlow("")
    val terminalLog: StateFlow<String> = _terminalLog.asStateFlow()

    private var lastEmitTime = 0L

    fun install(context: Context) {
        if (_state.value.isRunning) return

        if (NnkaConstant.isKaliExist()) return

        val appContext = context.applicationContext

        clearLogs()
        _state.value = InstallUiState(phase = InstallPhase.Downloading)

        viewModelScope.launch {
            try {
                val file = SingletonKaliDownloader.downloadRootfs { downloaded, total ->
                    val p = if (total > 0) downloaded.toFloat() / total else 0f
                    _state.update {
                        it.copy(
                            phase = InstallPhase.Downloading,
                            downloaded = downloaded,
                            total = total,
                            progress = p.coerceIn(0f, 1f)
                        )
                    }
                }

                _state.update {
                    it.copy(
                        phase = InstallPhase.Extracting,
                        progress = 1f,
                        resultFile = file
                    )
                }

                withContext(Dispatchers.IO) {
                    val nativePath = NnkaConstant.getPackageAppPath(appContext)
                    dynamicLoader.logListener = { line -> appendLog(line) }
                    try {
                        if (!dynamicLoader.setupXZ(nativePath)) {
                            throw IOException("Gagal setup xz")
                        }
                        if (!dynamicLoader.extractKali(nativePath)) {
                            throw IOException("Gagal extract rootfs")
                        }
                    } finally {
                        dynamicLoader.logListener = null
                        flushLogs()
                    }
                }

                _state.update { it.copy(phase = InstallPhase.Done) }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        phase = InstallPhase.Error,
                        error = e.message ?: "Instalasi gagal"
                    )
                }
            }
        }
    }

    private fun appendLog(line: String) {
        val snapshot: String? = synchronized(logLines) {
            if (logLines.size >= 150) {
                logLines.removeFirst()
            }
            logLines.addLast(line)

            val now = System.currentTimeMillis()
            if (now - lastEmitTime >= 100L) {
                lastEmitTime = now
                logLines.joinToString("\n")
            } else {
                null
            }
        }
        if (snapshot != null) {
            _terminalLog.value = snapshot
        }
    }

    private fun flushLogs() {
        _terminalLog.value = synchronized(logLines) {
            logLines.joinToString("\n")
        }
    }

    private fun clearLogs() {
        synchronized(logLines) {
            logLines.clear()
            lastEmitTime = 0L
            _terminalLog.value = ""
        }
    }

    fun consumeError() = _state.update {
        if (it.phase == InstallPhase.Error) it.copy(phase = InstallPhase.Idle, error = null) else it
    }

    fun reset() {
        if (!_state.value.isRunning) _state.value = InstallUiState()
    }

    fun uninstallKali(onResult: (Boolean) -> Unit) {
        if (_state.value.isRunning || !NnkaConstant.isKaliExist()) {
            onResult(false)
            return
        }

        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                dynamicLoader.uninstallKali()
            }
            onResult(ok)
        }
    }

    override fun onCleared() {
        super.onCleared()
        dynamicLoader.logListener = null
    }
}