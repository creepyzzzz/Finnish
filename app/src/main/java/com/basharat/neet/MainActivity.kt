package com.basharat.neet

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.lifecycleScope
import com.basharat.neet.ui.NeetApp
import com.basharat.neet.widget.MidnightWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ui.feice.mochi.icons.MochiLucide
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

class MainActivity : ComponentActivity() {

    /** Bumped each time the widget's + (or any quick-add intent) arrives; Today reacts to each new value. */
    private val quickAddRequests = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge() // must run before super.onCreate
        super.onCreate(savedInstanceState)
        requestHighestRefreshRate() // before setContent, so MochiTheme records it as the window's original mode
        lifecycleScope.launch(Dispatchers.IO) { MochiLucide.preload(applicationContext) }
        MidnightWorker.schedule(applicationContext)
        if (savedInstanceState == null) handleIntent(intent)
        setContent { NeetApp(quickAddRequests = quickAddRequests.intValue) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_QUICK_ADD, false) == true) {
            intent.removeExtra(EXTRA_QUICK_ADD)
            quickAddRequests.intValue++
        }
    }

    /** OPPO / ColorOS can default apps to 60 Hz. Ask for the fastest mode at the current resolution. */
    @Suppress("DEPRECATION")
    private fun requestHighestRefreshRate() {
        val display = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else null)
            ?: windowManager.defaultDisplay ?: return
        val current = display.mode
        display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate }
            ?.let { best -> window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId } }
    }

    companion object {
        const val EXTRA_QUICK_ADD = "quickAdd"
    }
}
