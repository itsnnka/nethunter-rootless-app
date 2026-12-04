package moe.nnka.nethunter

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.MenuItem
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import moe.nnka.nethunter.databinding.ActivityMainBinding
import moe.nnka.nethunter.fragment.HomeFragment
import moe.nnka.nethunter.fragment.TerminalFragment
import androidx.core.view.size
import androidx.core.view.get

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        setContentView(binding.root)

        setupInsets()
        setupDisabledNavColors()
        refreshNavState()

        val nav = binding.bottomNav
        nav.setOnItemSelectedListener { item: MenuItem ->
            if (item.itemId != R.id.nav_home && !NnkaConstant.isKaliExist()) {
                return@setOnItemSelectedListener false
            }

            val f: Fragment = if (item.itemId == R.id.nav_home) {
                HomeFragment()
            } else {
                TerminalFragment()
            }

            supportFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, f)
                .commit()
            true
        }

        if (savedInstanceState == null) {
            nav.selectedItemId = R.id.nav_home
        }
    }

    private fun setupInsets() {
        val navPaddingPx = (88 * resources.displayMetrics.density).toInt()

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val topBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())

            binding.navCard.isVisible = !imeVisible
            binding.toolbar.updatePadding(top = topBars.top)

            binding.fragmentContainer.updatePadding(
                bottom = if (imeVisible) 0 else navPaddingPx
            )

            v.updatePadding(
                top = 0,
                bottom = if (imeVisible) ime.bottom else topBars.bottom
            )

            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun setupDisabledNavColors() {
        val states = arrayOf(
            intArrayOf(-android.R.attr.state_enabled),
            intArrayOf(android.R.attr.state_checked),
            intArrayOf()
        )
        val colors = intArrayOf(
            0x4DFFFFFF,
            0xFF80D8FF.toInt(),
            0xFFA0A0A8.toInt()
        )
        val csl = ColorStateList(states, colors)
        binding.bottomNav.itemIconTintList = csl
        binding.bottomNav.itemTextColor = csl
    }

    fun refreshNavState() {
        val installed = NnkaConstant.isKaliExist()
        val menu = binding.bottomNav.menu
        for (i in 0 until menu.size) {
            val item = menu[i]
            if (item.itemId != R.id.nav_home) {
                item.isEnabled = installed
            }
        }
    }
}