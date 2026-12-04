package moe.nnka.nethunter.viewmodel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.ViewModel
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.nnka.nethunter.DynamicLoader
import moe.nnka.nethunter.NnkaConstant

/**
 * ViewModel responsible for managing the lifecycle and state of a terminal session.
 *
 * It handles the initialization of the terminal emulator environment, processes user input,
 * and exposes flows for session state and UI update triggers.
 */
class TerminalViewModel : ViewModel() {

    private val _session = MutableStateFlow<TerminalSession?>(null)
    val session: StateFlow<TerminalSession?> = _session.asStateFlow()

    private val _screenUpdates = MutableSharedFlow<Unit>(extraBufferCapacity = 64)
    val screenUpdates: SharedFlow<Unit> = _screenUpdates.asSharedFlow()

    fun startSession(context: Context) {
        if (_session.value != null) return

        val appCtx = context.applicationContext

        val loader = DynamicLoader()
        val nativePath = NnkaConstant.getPackageAppPath(appCtx)

        val args = loader.getRuntimeArgs(nativePath)
        val env = loader.getPruntimeEnv(nativePath)

        val newSession = TerminalSession(
            args[0],
            NnkaConstant.KALI_PATH,
            args,
            env,
            2000,
            createSessionClient(appCtx)
        )
        _session.value = newSession
        _session.value = newSession
    }

    fun sendInput(text: String) {
        _session.value?.write(text)
    }

    private fun createSessionClient(appCtx: Context) = object : TerminalSessionClient {
        override fun onTextChanged(changedSession: TerminalSession) {
            _screenUpdates.tryEmit(Unit)
        }

        override fun onSessionFinished(finishedSession: TerminalSession) {
            _session.value = null
        }

        override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {
            if (text.isNullOrEmpty()) return
            val cm = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("terminal", text))
        }

        override fun onPasteTextFromClipboard(session: TerminalSession?) {
            val cm = appCtx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(appCtx)?.toString()
            if (!clip.isNullOrEmpty()) session?.write(clip)
        }

        override fun onTitleChanged(changedSession: TerminalSession) {}
        override fun onBell(session: TerminalSession) {}
        override fun onColorsChanged(session: TerminalSession) {}
        override fun onTerminalCursorStateChange(state: Boolean) {}
        override fun getTerminalCursorStyle() = 0
        override fun logError(tag: String?, message: String?) {}
        override fun logWarn(tag: String?, message: String?) {}
        override fun logInfo(tag: String?, message: String?) {}
        override fun logDebug(tag: String?, message: String?) {}
        override fun logVerbose(tag: String?, message: String?) {}
        override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
        override fun logStackTrace(tag: String?, e: Exception?) {}
    }

    override fun onCleared() {
        super.onCleared()
        _session.value?.finishIfRunning()
        _session.value = null
    }
}