package moe.nnka.nethunter.fragment

import android.content.Context
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalViewClient
import kotlinx.coroutines.launch
import moe.nnka.nethunter.databinding.FragmentTerminalBinding
import moe.nnka.nethunter.viewmodel.TerminalViewModel

/**
 * A Fragment that provides a terminal emulator user interface.
 *
 * This fragment manages a terminal view, providing users with a command-line interface.
 * It handles terminal session attachment, input through both the soft keyboard and
 * a set of specialized extra keys (such as Ctrl, Alt, Tab, and arrows), and
 * supports dynamic font resizing via pinch-to-zoom gestures.
 *
 * The fragment also manages immersive fullscreen transitions when it is in the
 * foreground to maximize terminal real estate.
 */
class TerminalFragment : Fragment() {

    private var _binding: FragmentTerminalBinding? = null
    private val binding get() = _binding!!

    private val terminalViewModel: TerminalViewModel by activityViewModels()

    private var ctrlActive = false
    private var altActive = false
    private var fontSize = 28

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        _binding = FragmentTerminalBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupTerminalView()
        setupExtraKeys()
        observeSession()

        terminalViewModel.startSession(requireContext())
    }

    private fun observeSession() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    terminalViewModel.session.collect { session ->
                        if (session != null) {
                            binding.terminalView.attachSession(session)
                        }
                    }
                }
                launch {
                    terminalViewModel.screenUpdates.collect {
                        binding.terminalView.onScreenUpdated()
                    }
                }
            }
        }
    }

    /**
     * Configures the [TerminalView] by setting its initial font size and attaching a [TerminalViewClient].
     *
     * The [TerminalViewClient] implementation handles:
     * - **Pinch-to-zoom**: Dynamically scales the font size between 16 and 60.
     * - **Keyboard Management**: Requests focus and opens the soft input method (IME) upon a single tap.
     * - **Modifier Keys**: Manages the state of "Ctrl" and "Alt" keys, resetting their UI state
     *   (opacity) once the terminal emulator consumes the modifier input.
     * - **Input Settings**: Enforces character-based input and manages back-button mapping behavior.
     */
    private fun setupTerminalView() {
        binding.terminalView.setTextSize(fontSize)
        binding.terminalView.setTerminalViewClient(object : TerminalViewClient {
            override fun onScale(scale: Float): Float {
                val next = (fontSize * scale).toInt().coerceIn(16, 60)
                if (next != fontSize) {
                    fontSize = next
                    binding.terminalView.setTextSize(fontSize)
                }
                return scale
            }

            override fun onSingleTapUp(e: MotionEvent?) {
                binding.terminalView.requestFocus()
                val imm = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(binding.terminalView, InputMethodManager.SHOW_IMPLICIT)
            }

            override fun shouldBackButtonBeMappedToEscape() = false
            override fun shouldEnforceCharBasedInput() = true
            override fun shouldUseCtrlSpaceWorkaround() = false
            override fun isTerminalViewSelected() = true
            override fun copyModeChanged(copyMode: Boolean) {}
            override fun onKeyDown(keyCode: Int, e: KeyEvent?, session: TerminalSession?) = false
            override fun onKeyUp(keyCode: Int, e: KeyEvent?) = false
            override fun onLongPress(event: MotionEvent?) = false
            override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession?) = false
            override fun onEmulatorSet() {}

            override fun readControlKey(): Boolean {
                val active = ctrlActive
                if (active) {
                    ctrlActive = false
                    _binding?.btnKeyCtrl?.alpha = 1.0f
                }
                return active
            }

            override fun readAltKey(): Boolean {
                val active = altActive
                if (active) {
                    altActive = false
                    _binding?.btnKeyAlt?.alpha = 1.0f
                }
                return active
            }

            override fun readShiftKey() = false
            override fun readFnKey() = false

            override fun logError(tag: String?, message: String?) {}
            override fun logWarn(tag: String?, message: String?) {}
            override fun logInfo(tag: String?, message: String?) {}
            override fun logDebug(tag: String?, message: String?) {}
            override fun logVerbose(tag: String?, message: String?) {}
            override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
            override fun logStackTrace(tag: String?, e: Exception?) {}
        })
    }

    private fun setupExtraKeys() {
        binding.btnKeyEsc.setOnClickListener { terminalViewModel.sendInput("\u001B") }
        binding.btnKeyTab.setOnClickListener { terminalViewModel.sendInput("\t") }
        binding.btnKeyDash.setOnClickListener { terminalViewModel.sendInput("-") }
        binding.btnKeySlash.setOnClickListener { terminalViewModel.sendInput("/") }
        binding.btnKeyUp.setOnClickListener { terminalViewModel.sendInput("\u001B[A") }
        binding.btnKeyDown.setOnClickListener { terminalViewModel.sendInput("\u001B[B") }
        binding.btnKeyRight.setOnClickListener { terminalViewModel.sendInput("\u001B[C") }
        binding.btnKeyLeft.setOnClickListener { terminalViewModel.sendInput("\u001B[D") }

        binding.btnKeyCtrl.setOnClickListener {
            ctrlActive = !ctrlActive
            binding.btnKeyCtrl.alpha = if (ctrlActive) 0.5f else 1.0f
        }

        binding.btnKeyAlt.setOnClickListener {
            altActive = !altActive
            binding.btnKeyAlt.alpha = if (altActive) 0.5f else 1.0f
        }
    }

    override fun onResume() {
        super.onResume()
        setFullscreen(true)
    }

    override fun onPause() {
        super.onPause()
        setFullscreen(false)
    }

    private fun setFullscreen(enable: Boolean) {
        val controller = WindowCompat.getInsetsController(requireActivity().window, requireView())
        if (enable) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
