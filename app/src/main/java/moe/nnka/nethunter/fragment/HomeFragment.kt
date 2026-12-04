package moe.nnka.nethunter.fragment

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.load
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.nnka.nethunter.DynamicLoader
import moe.nnka.nethunter.MainActivity
import moe.nnka.nethunter.NnkaConstant
import moe.nnka.nethunter.databinding.FragmentHomeBinding
import moe.nnka.nethunter.viewmodel.HomeViewModel
import moe.nnka.nethunter.viewmodel.InstallPhase
import moe.nnka.nethunter.viewmodel.InstallUiState

/**
 * The primary fragment serving as the home screen of the application.
 *
 * This fragment manages the user interface for the Kali NetHunter environment status and
 * provides controls for its lifecycle management, including:
 * - Detecting if the NetHunter rootfs is currently installed.
 * - Initiating the download and installation process.
 * - Performing uninstallation or reinstallation of the environment.
 * - Displaying real-time installation progress and terminal logs.
 *
 * It communicates with [HomeViewModel] to handle the underlying logic and uses
 * [DynamicLoader] to retrieve system-specific version information from the rootfs.
 */
class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val homeViewModel: HomeViewModel by activityViewModels()
    private lateinit var loader: DynamicLoader

    /**
     * Called to have the fragment instantiate its user interface view.
     * Initializes the [DynamicLoader] and inflates the [FragmentHomeBinding] layout.
     *
     * @param inflater The LayoutInflater object that can be used to inflate any views in the fragment.
     * @param container If non-null, this is the parent view that the fragment's UI should be attached to.
     * @param savedInstanceState If non-null, this fragment is being re-constructed from a previous saved state.
     * @return Return the View for the fragment's UI.
     */
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        loader = DynamicLoader()
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    /**
     * Called immediately after [onCreateView] has returned, but before any saved state
     * has been restored in to the view. This method initializes the UI components,
     * sets up lifecycle-aware observers for the installation state, and configures
     * click listeners for the install, reinstall, and uninstall actions.
     *
     * @param view The View returned by [onCreateView].
     * @param savedInstanceState If non-null, this fragment is being re-constructed from a previous saved state.
     */
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        refreshInstallState()
        observeInstallState()

        binding.appVersion.text = NnkaConstant.getAppVersion(requireContext())
        binding.developerImage.load("https://github.com/itsnnka.png") {
            crossfade(true)
            transformations(coil.transform.CircleCropTransformation())
        }

        binding.btnInstall.setOnClickListener {
            homeViewModel.install(requireContext())
        }

        binding.btnReinstall.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setMessage("Reinstall Nethunter will delete the existing rootfs and download it again. Continue?")
                .setNegativeButton("I think no..", null)
                .setPositiveButton("Reinstall") { _, _ ->
                    setActionButtonsEnabled(false)
                    binding.llProgress.isVisible = true
                    binding.progressKali.isIndeterminate = true
                    binding.tvProgressLabel.text = "Deleting old rootfs…"

                    homeViewModel.uninstallKali { success ->
                        if (!isAdded || _binding == null) return@uninstallKali
                        refreshInstallState()
                        (activity as? MainActivity)?.refreshNavState()

                        if (success) {
                            homeViewModel.install(requireContext())
                        } else {
                            binding.llProgress.isVisible = false
                            binding.progressKali.isIndeterminate = false
                            setActionButtonsEnabled(true)
                            Toast.makeText(requireContext(), "Uninstall failed!", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .show()
        }

        binding.btnUninstall.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setMessage("Uninstall Nethunter will be process permanently. Are you sure?")
                .setNegativeButton("I think no..", null)
                .setPositiveButton("Uninstall") { _, _ ->
                    setActionButtonsEnabled(false)
                    binding.llProgress.isVisible = true
                    binding.progressKali.isIndeterminate = true
                    binding.tvProgressLabel.text = "Deleting…"

                    homeViewModel.uninstallKali { success ->
                        if (!isAdded || _binding == null) return@uninstallKali

                        binding.llProgress.isVisible = false
                        binding.progressKali.isIndeterminate = false
                        setActionButtonsEnabled(true)

                        refreshInstallState()
                        (activity as? MainActivity)?.refreshNavState()

                        val msg = if (success) "Uninstall done!" else "Uninstall failed!"
                        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                    }
                }
                .show()
        }
    }

    /**
     * Enables or disables the action buttons (Install, Reinstall, and Uninstall) in the UI.
     * This is typically used to prevent concurrent operations during an ongoing installation or uninstallation process.
     *
     * @param enabled True to enable the buttons, false to disable them.
     */
    private fun setActionButtonsEnabled(enabled: Boolean) {
        binding.btnInstall.isEnabled = enabled
        binding.btnReinstall.isEnabled = enabled
        binding.btnUninstall.isEnabled = enabled
    }

    /**
     * Asynchronously fetches the developer's avatar from GitHub and updates the UI.
     *
     * This method launches a coroutine on the [Dispatchers.IO] thread to perform a network
     * request to the developer's GitHub profile image. It handles redirects, sets a connection
     * timeout of 5 seconds, and decodes the resulting input stream into a [android.graphics.Bitmap].
     *
     * If the download is successful and the fragment is still attached to its view, it
     * switches back to [Dispatchers.Main] to display the image in the developer avatar ImageView.
     * Any network or decoding exceptions are silently caught to ensure UI stability.
     */
    private fun loadDeveloperAvatar() {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val conn = java.net.URL("https://github.com/itsnnka.png")
                    .openConnection() as java.net.HttpURLConnection
                conn.instanceFollowRedirects = true
                conn.connectTimeout = 5000
                conn.readTimeout = 5000

                val bitmap = conn.inputStream.use {
                    android.graphics.BitmapFactory.decodeStream(it)
                }

                withContext(Dispatchers.Main) {
                    if (bitmap != null && _binding != null) {
                        binding.developerImage.setImageBitmap(bitmap)
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Updates the UI components of the Home fragment based on the current installation status of Kali NetHunter.
     *
     * This method checks for the existence of the Kali rootfs and dynamically adjusts:
     * - The theme colors (e.g., Blue for installed, Red for missing).
     * - The visibility of action buttons (Install vs. Reinstall/Uninstall).
     * - The visibility of status cards and informational badges.
     * - The text labels for versioning and system information retrieved from [DynamicLoader].
     */
    private fun refreshInstallState() {
        val exists = NnkaConstant.isKaliExist()

        val primaryColor = if (exists) 0xFF005C99.toInt() else 0xFF8E0000.toInt()
        val accentColor  = if (exists) 0xFF80D8FF.toInt() else 0xFFFFCDD2.toInt()
        val subColor     = if (exists) 0xFFB3E5FC.toInt() else 0xFFFFCDD2.toInt()

        binding.headerKali.setBackgroundColor(primaryColor)
        binding.ivIcon.setTextColor(primaryColor)
        binding.tvSubtitle.setTextColor(subColor)
        binding.tvBadge.isVisible = !exists

        binding.tvInfoLeftLabel.setTextColor(accentColor)
        binding.tvInfoRightLabel.setTextColor(accentColor)
        binding.tvInfoLeftLabel.text = if (exists) "INSTALLED" else "STATUS"
        binding.kaliVersion.text = if (exists) loader.getKaliVersion()[0] else "Not Ready"

        binding.cardPrettyName.text = if (exists) loader.getKaliVersion()[1] else "Not Ready"
        binding.cardKaliVersion.text = if (exists) loader.getKaliVersion()[2] else "Not Ready"

        binding.btnInstall.isVisible = !exists
        binding.llActionsInstalled.isVisible = exists
        binding.kaliStatusCard.isVisible = exists

        binding.tvProgressLabel.setTextColor(accentColor)
        binding.progressKali.setIndicatorColor(accentColor)
    }

    /**
     * Observes the installation state and terminal logs from [homeViewModel].
     *
     * This method sets up two concurrent collection flows within the [Lifecycle.State.STARTED]
     * window:
     * 1. **Install State**: Collects [InstallUiState] to update the UI components (progress bars,
     *    buttons, and visibility) via [renderInstallState].
     * 2. **Terminal Logs**: Collects real-time output strings, updating the terminal log
     *    TextView and automatically scrolling the ScrollView to the bottom to display the
     *    latest activity.
     */
    private fun observeInstallState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    homeViewModel.state.collect { state ->
                        renderInstallState(state)
                    }
                }
                launch {
                    homeViewModel.terminalLog.collect { logText ->
                        binding.tvTerminalLog.text = logText
                        binding.svTerminalLog.post {
                            _binding?.svTerminalLog?.fullScroll(View.FOCUS_DOWN)
                        }
                    }
                }
            }
        }
    }

    /**
     * Updates the User Interface to reflect the current installation stage.
     *
     * This function handles the visual transitions between different phases of the
     * Kali NetHunter installation process, including UI visibility, progress bar
     * updates, button states, and terminal log displays.
     *
     * @param state The current [InstallUiState] containing the phase, progress percentage,
     * bytes transferred, and any error messages.
     */
    private fun renderInstallState(state: InstallUiState) {
        when (state.phase) {
            InstallPhase.Idle -> {
                binding.llProgress.isVisible = false
                binding.terminalStatus.isVisible = false
                binding.progressKali.isIndeterminate = false
                setActionButtonsEnabled(true)
                refreshInstallState()
            }

            InstallPhase.Downloading -> {
                binding.btnInstall.isVisible = false
                binding.llActionsInstalled.isVisible = false
                binding.llProgress.isVisible = true
                binding.terminalStatus.isVisible = false
                binding.progressKali.isIndeterminate = false

                val pct = (state.progress * 100).toInt().coerceIn(0, 100)
                binding.progressKali.setProgressCompat(pct, true)

                binding.tvProgressLabel.text = if (state.total > 0L) {
                    "Installation… $pct%  (${formatBytes(state.downloaded)} / ${formatBytes(state.total)})"
                } else {
                    "Installation… $pct%"
                }
            }

            InstallPhase.Extracting -> {
                binding.btnInstall.isVisible = false
                binding.llActionsInstalled.isVisible = false
                binding.llProgress.isVisible = true
                binding.progressKali.isIndeterminate = true
                binding.terminalStatus.isVisible = true
                binding.tvProgressLabel.text = "Extract rootfs…"
            }

            InstallPhase.Done -> {
                binding.llProgress.isVisible = false
                binding.terminalStatus.isVisible = false
                binding.progressKali.isIndeterminate = false
                setActionButtonsEnabled(true)
                refreshInstallState()
                (activity as? MainActivity)?.refreshNavState()
                Toast.makeText(requireContext(), "Installation finish!", Toast.LENGTH_SHORT).show()
                homeViewModel.reset()
            }

            InstallPhase.Error -> {
                binding.llProgress.isVisible = false
                binding.terminalStatus.isVisible = false
                binding.progressKali.isIndeterminate = false
                setActionButtonsEnabled(true)
                refreshInstallState()
                Toast.makeText(
                    requireContext(),
                    state.error ?: "Installation failed!",
                    Toast.LENGTH_LONG
                ).show()
                homeViewModel.consumeError()
            }
        }
    }

    /**
     * Formats a size in bytes into a human-readable string with appropriate units (B, KB, MB, GB).
     *
     * @param bytes The size in bytes to be formatted.
     * @return A formatted string representing the size with one decimal place and its unit.
     */
    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        var v = bytes.toDouble()
        var i = 0
        while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
        return String.format("%.1f %s", v, units[i])
    }

    /**
     * Cleans up the view binding reference when the fragment's view is being destroyed.
     * This prevents memory leaks by ensuring the binding object, which holds references
     * to the view hierarchy, can be garbage collected.
     */
    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}