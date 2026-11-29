package com.stfxbla.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.stfxbla.app.data.AppSettings
import com.stfxbla.app.input.TouchControlSpec
import com.stfxbla.app.input.TouchOverlayView
import com.stfxbla.app.ui.Y2kBackdrop
import com.stfxbla.app.ui.applyImmersiveFullscreen

/**
 * Interactive touch controls layout editor launched from LauncherActivity Settings.
 * Hosts TouchOverlayView in editMode = true over the sampled launcher backdrop.
 */
class LayoutEditorActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val settings = AppSettings.load(this)

        setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                Y2kBackdrop(showLogoGlow = false, modifier = Modifier.fillMaxSize())
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        TouchOverlayView(ctx).apply {
                            nativeDispatchEnabled = false
                            applySettings(settings)
                            setEditMode(true)
                            overlayListener = object : TouchOverlayView.OverlayListener {
                                override fun onEditModeSaved(specs: List<TouchControlSpec>) {
                                    Toast.makeText(this@LayoutEditorActivity, "Touch layout saved.", Toast.LENGTH_SHORT).show()
                                    finish()
                                }

                                override fun onEditModeExited() {
                                    finish()
                                }
                            }
                        }
                    },
                )
            }
        }

        applyImmersiveFullscreen()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveFullscreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }
}
