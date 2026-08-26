package com.simpleeet2.app

import android.content.res.Configuration
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.simpleeet2.app.ui.AppTab
import com.simpleeet2.app.ui.MainAppScreen
import com.simpleeet2.app.ui.MainViewModel
import com.simpleeet2.app.ui.theme.SimpleEET2Theme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Check if running in Samsung DeX desktop mode
        checkDeXMode(resources.configuration)

        setContent {
            SimpleEET2Theme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainAppScreen(viewModel = viewModel)
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Seamless dynamic transition to DeX mode without state loss (TC-06)
        checkDeXMode(newConfig)
    }

    private fun checkDeXMode(config: Configuration) {
        // Detect desktop / DeX mode
        val isDesktop = try {
            val semDesktopModeEnabled = config.javaClass.getField("SEM_DESKTOP_MODE_ENABLED").getInt(null)
            val semDesktopMode = config.javaClass.getField("semDesktopModeEnabled").getInt(config)
            semDesktopMode == semDesktopModeEnabled
        } catch (e: Exception) {
            config.screenWidthDp >= 600
        }
        viewModel.setDeXMode(isDesktop)
    }

    // Hardware Keyboard shortcuts (DeX Mode: Ctrl+N, Ctrl+I, Ctrl+Enter, Esc)
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (event != null && event.isCtrlPressed) {
            when (keyCode) {
                KeyEvent.KEYCODE_N -> {
                    viewModel.setTab(AppTab.SCANNER)
                    return true
                }
                KeyEvent.KEYCODE_I -> {
                    viewModel.setTab(AppTab.DEX_BATCH)
                    viewModel.loadMockBatch(100, 5)
                    return true
                }
                KeyEvent.KEYCODE_ENTER -> {
                    viewModel.submitAllValidBatchItems {}
                    return true
                }
            }
        }
        if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
            viewModel.cancelCountdown()
            return true
        }

        // S-Pen Button / Stylus Air Action click (TC-07)
        if (keyCode == 284 || keyCode == KeyEvent.KEYCODE_BUTTON_1 || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
            viewModel.submitCurrentReceipt()
            return true
        }

        return super.onKeyDown(keyCode, event)
    }

    // S-Pen Hover View & Stylus Motion Event Handling
    override fun onGenericMotionEvent(event: MotionEvent?): Boolean {
        if (event != null && event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS) {
            if (event.action == MotionEvent.ACTION_HOVER_MOVE) {
                viewModel.setHoveringMagnifier(true, "SPen-Hover")
                return true
            } else if (event.action == MotionEvent.ACTION_HOVER_EXIT) {
                viewModel.setHoveringMagnifier(false, null)
                return true
            }
        }
        return super.onGenericMotionEvent(event)
    }
}
