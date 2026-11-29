package com.stfxbla.app.ui

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Safely configures edge-to-edge cutout rendering and hides system bars using
 * WindowInsetsControllerCompat. Must only be invoked AFTER setContent / setContentView
 * (or inside onWindowFocusChanged) so DecorView is fully initialized.
 */
fun Activity.applyImmersiveFullscreen() {
    val win = window ?: return
    WindowCompat.setDecorFitsSystemWindows(win, false)

    val lp = win.attributes
    lp.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    } else {
        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
    }
    win.attributes = lp

    val decor = win.decorView
    decor.post {
        if (isFinishing || isDestroyed) return@post
        val controller = WindowInsetsControllerCompat(win, decor)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
