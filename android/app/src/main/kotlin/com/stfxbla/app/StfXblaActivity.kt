package com.stfxbla.app

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.GradientDrawable
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.system.Os
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.RelativeLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.stfxbla.app.data.AppSettings
import com.stfxbla.app.data.RenderResolution
import com.stfxbla.app.data.ScreenMode
import com.stfxbla.app.data.TouchControlMode
import com.stfxbla.app.input.NativeTouchGamepad
import com.stfxbla.app.input.TouchOverlayView
import com.stfxbla.app.ui.applyImmersiveFullscreen
import java.io.File
import org.libsdl.app.SDLActivity
import org.libsdl.app.SDLSurface

/**
 * Native SDL3 / Vulkan runtime Activity hosting `libstf_xbla.so` (`SDL_main`)
 * with the extensible fighting-game touch overlay layered above SDL's surface.
 */
class StfXblaActivity : SDLActivity() {

    private companion object {
        const val LOG_TAG = "stf_xbla"
        const val RENDER_WIDTH_720P = 1280
        const val RENDER_HEIGHT_720P = 720
        const val ATTACH_RETRY_INTERVAL_MS = 250L
        const val ATTACH_MAX_ATTEMPTS = 24
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var settings = AppSettings()
    private var touchOverlay: TouchOverlayView? = null
    private var inputManager: InputManager? = null
    private var attachAttempts = 0
    private var appliedRenderResolution: RenderResolution? = null
    private var exitConfirmDialog: AlertDialog? = null
    private var backInvokedCallback: OnBackInvokedCallback? = null

    private val layoutSizeListener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
        updateSurfaceLayoutParams(view.width, view.height)
    }

    private val deviceListener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refreshGamepadVisibility()
        override fun onInputDeviceRemoved(deviceId: Int) = refreshGamepadVisibility()
        override fun onInputDeviceChanged(deviceId: Int) = refreshGamepadVisibility()
    }

    private val attachPoller = object : Runnable {
        override fun run() {
            if (isFinishing || isDestroyed) return
            if (touchOverlay?.isOverlayShowingControls() == true && NativeTouchGamepad.safeEnsureAttached()) {
                refreshGamepadVisibility()
                return
            }
            attachAttempts++
            if (attachAttempts < ATTACH_MAX_ATTEMPTS) {
                mainHandler.postDelayed(this, ATTACH_RETRY_INTERVAL_MS)
            }
        }
    }

    override fun getLibraries(): Array<String> = arrayOf("SDL3", "stf_xbla")

    override fun setOrientationBis(w: Int, h: Int, resizable: Boolean, hint: String?) {
        super.setOrientationBis(w, h, resizable, "LandscapeLeft LandscapeRight")
    }

    override fun createSDLSurface(context: Context): SDLSurface {
        val surface = object : SDLSurface(context) {
            private val touchScaleMatrix = Matrix()

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                val vw = v.width
                val vh = v.height
                if (vw > 0 && vh > 0 && mWidth > 1f && mHeight > 1f &&
                    (vw != mWidth.toInt() || vh != mHeight.toInt())
                ) {
                    val scaled = MotionEvent.obtain(event)
                    touchScaleMatrix.setScale(mWidth / vw.toFloat(), mHeight / vh.toFloat())
                    scaled.transform(touchScaleMatrix)
                    return try {
                        super.onTouch(v, scaled)
                    } finally {
                        scaled.recycle()
                    }
                }
                return super.onTouch(v, event)
            }
        }
        if (settings.renderResolution == RenderResolution.PERF_720P) {
            surface.holder.setFixedSize(RENDER_WIDTH_720P, RENDER_HEIGHT_720P)
        }
        return surface
    }

    override fun getArguments(): Array<String> {
        val baseDir = getExternalFilesDir(null) ?: filesDir
        val appRootDir = baseDir.apply { if (!exists()) mkdirs() }
        val userRootDir = File(baseDir, "user").apply { if (!exists()) mkdirs() }
        val cacheRootDir = AppSettings.getCacheDir(this).apply { if (!exists()) mkdirs() }
        File(baseDir, "logs").apply { if (!exists()) mkdirs() }
        val logFile = AppSettings.getLogFile(this)
        runCatching {
            logFile.parentFile?.mkdirs()
            if (logFile.exists()) {
                logFile.writeText("")
            }
        }
        val unpackedPath = AppSettings.getUnpackedDir(this).absolutePath

        val offscreenRtScale = if (settings.offscreenRtHalfRes) "0.5" else "1.0"
        val presentLetterbox = settings.screenMode != ScreenMode.FULLSCREEN
        Log.i(
            LOG_TAG,
            "Launching stf_xbla (guest=${settings.guestResolution.width}x${settings.guestResolution.height} " +
                "[${settings.guestResolution.key}], surface=${settings.renderResolution.key}, " +
                "screen_mode=${settings.screenMode.key} [letterbox=$presentLetterbox], " +
                "msaa=${settings.msaaMode.key} [force_1x=${settings.msaaMode.force1x}], " +
                "offscreen_rt_scale=$offscreenRtScale, " +
                "frame_skip=${settings.frameSkip30Fps}, " +
                "direct_rt_copy=${!settings.safeTextureResolve}, " +
                "skip_intro_logos=${settings.skipIntroLogos}, " +
                "cache=${cacheRootDir.absolutePath}, log.level=warn)",
        )

        return arrayOf(
            "--title.game_root=$unpackedPath",
            "--app.root=${appRootDir.absolutePath}",
            "--app.user_root=${userRootDir.absolutePath}",
            "--app.cache_root=${cacheRootDir.absolutePath}",
            "--ui.video_mode_width=${settings.guestResolution.width}",
            "--ui.video_mode_height=${settings.guestResolution.height}",
            "--gpu.driver=vulkan",
            "--gpu.anisotropic_override=0",
            "--gpu.xenos.present_letterbox=$presentLetterbox",
            "--gpu.xenos.gamma_render_target_as_unorm16=false",
            "--gpu.xenos.readback_memexport=false",
            "--gpu.xenos.occlusion_query_enable=false",
            "--gpu.xenos.clear_memory_page_state=false",
            "--gpu.xenos.execute_unclipped_draw_vs_on_cpu=true",
            "--gpu.vulkan.log_debug_messages=false",
            "--gpu.vulkan.dynamic_rendering=false",
            "--gpu.vulkan.force_1x_msaa=${settings.msaaMode.force1x}",
            "--gpu.vulkan.host_draw_scale=1.0",
            "--gpu.vulkan.offscreen_rt_scale=$offscreenRtScale",
            "--gpu.vulkan.frame_skip=${settings.frameSkip30Fps}",
            "--gpu.vulkan.direct_rt_copy=${!settings.safeTextureResolve}",
            "--stf.screen_mode=${settings.screenMode.key}",
            "--stf.skip_intro_logos=${settings.skipIntroLogos}",
            "--log.file=true",
            "--log.file_name=${logFile.absolutePath}",
            "--log.flush_level=warn",
            "--log.level=warn",
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        settings = AppSettings.load(this)
        runCatching {
            Os.setenv("STF_GAME_ROOT", AppSettings.getUnpackedDir(this).absolutePath, true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        super.onCreate(savedInstanceState)
        if (mBrokenLibraries) return

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersiveFullscreen()

        mLayout?.setBackgroundColor(Color.BLACK)
        mLayout?.isMotionEventSplittingEnabled = false
        mLayout?.addOnLayoutChangeListener(layoutSizeListener)
        applySurfaceResolution()

        val overlay = TouchOverlayView(this).apply {
            nativeDispatchEnabled = true
            applySettings(settings)
        }
        touchOverlay = overlay

        mLayout?.addView(
            overlay,
            RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        inputManager = (getSystemService(Context.INPUT_SERVICE) as? InputManager)?.also { mgr ->
            mgr.registerInputDeviceListener(deviceListener, mainHandler)
        }

        refreshGamepadVisibility()
        mainHandler.postDelayed(attachPoller, ATTACH_RETRY_INTERVAL_MS)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val callback = OnBackInvokedCallback {
                showExitConfirmDialog()
            }
            backInvokedCallback = callback
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                callback,
            )
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && !mBrokenLibraries) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                return true
            }
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                showExitConfirmDialog()
                return true
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (mBrokenLibraries) {
            super.onBackPressed()
            return
        }
        showExitConfirmDialog()
    }

    private fun showExitConfirmDialog() {
        if (isFinishing || isDestroyed) return
        if (exitConfirmDialog?.isShowing == true) return

        touchOverlay?.clearGameplayInput()
        NativeTouchGamepad.safeResetState()

        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Return to Launcher?")
            .setMessage("Exit the current session and return to Sonic the Fighters Launcher?")
            .setCancelable(true)
            .setPositiveButton("EXIT") { _, _ ->
                exitToLauncher()
            }
            .setNegativeButton("RESUME") { d, _ ->
                d.dismiss()
            }
            .create()

        dialog.setOnDismissListener {
            exitConfirmDialog = null
            applyImmersiveFullscreen()
        }
        exitConfirmDialog = dialog
        dialog.show()

        dialog.window?.apply {
            setBackgroundDrawable(
                GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0xF50B1D4A.toInt(), 0xF5050E24.toInt()),
                ).apply {
                    cornerRadius = 24f
                    setStroke(3, 0xFF3CEBFF.toInt())
                },
            )
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(0xFFFF7A85.toInt())
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(0xFF7BEFFF.toInt())
    }

    private fun exitToLauncher() {
        exitConfirmDialog?.dismiss()
        exitConfirmDialog = null
        touchOverlay?.clearGameplayInput()
        NativeTouchGamepad.safeResetState()
        NativeTouchGamepad.safeDetach()
        finish()
        Process.killProcess(Process.myPid())
    }

    override fun onResume() {
        super.onResume()
        if (mBrokenLibraries) return
        applyImmersiveFullscreen()
        settings = AppSettings.load(this)
        applySurfaceResolution()
        touchOverlay?.let { overlay ->
            overlay.reloadLayout()
            overlay.applySettings(settings)
        }
        refreshGamepadVisibility()
    }

    override fun onPause() {
        touchOverlay?.clearGameplayInput()
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveFullscreen()
        }
    }

    override fun onDestroy() {
        exitConfirmDialog?.dismiss()
        exitConfirmDialog = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            backInvokedCallback?.let { cb ->
                runCatching { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb) }
            }
            backInvokedCallback = null
        }
        mLayout?.removeOnLayoutChangeListener(layoutSizeListener)
        mainHandler.removeCallbacks(attachPoller)
        inputManager?.unregisterInputDeviceListener(deviceListener)
        touchOverlay?.clearGameplayInput()
        NativeTouchGamepad.safeResetState()
        NativeTouchGamepad.safeDetach()
        super.onDestroy()
    }

    private fun applySurfaceResolution() {
        val surface = mSurface ?: return
        val mode = settings.renderResolution
        if (appliedRenderResolution != mode) {
            appliedRenderResolution = mode
            if (mode == RenderResolution.PERF_720P) {
                surface.holder.setFixedSize(RENDER_WIDTH_720P, RENDER_HEIGHT_720P)
            } else {
                surface.holder.setSizeFromLayout()
            }
        }
        val layout = mLayout ?: return
        updateSurfaceLayoutParams(layout.width, layout.height)
    }

    private fun updateSurfaceLayoutParams(parentWidth: Int, parentHeight: Int) {
        val surface = mSurface ?: return
        if (parentWidth <= 0 || parentHeight <= 0) return

        val (targetW, targetH) = if (
            settings.renderResolution == RenderResolution.PERF_720P &&
            settings.screenMode != ScreenMode.FULLSCREEN
        ) {
            val wFromHeight = (parentHeight * RENDER_WIDTH_720P) / RENDER_HEIGHT_720P
            if (wFromHeight <= parentWidth) {
                wFromHeight to parentHeight
            } else {
                parentWidth to ((parentWidth * RENDER_HEIGHT_720P) / RENDER_WIDTH_720P)
            }
        } else {
            ViewGroup.LayoutParams.MATCH_PARENT to ViewGroup.LayoutParams.MATCH_PARENT
        }

        val current = surface.layoutParams as? RelativeLayout.LayoutParams
        if (current != null && current.width == targetW && current.height == targetH) {
            return
        }
        surface.layoutParams = RelativeLayout.LayoutParams(targetW, targetH).apply {
            addRule(RelativeLayout.CENTER_IN_PARENT)
        }
    }

    private fun refreshGamepadVisibility() {
        val overlay = touchOverlay ?: return
        val hasHardwarePad = detectHardwareGamepad() || NativeTouchGamepad.safeHasHardwareGamepad()
        overlay.setHardwareGamepadConnected(hasHardwarePad, settings.touchMode)

        val shouldDisableVirtual =
            settings.touchMode == TouchControlMode.HIDDEN ||
                (settings.touchMode == TouchControlMode.AUTO && hasHardwarePad)

        if (shouldDisableVirtual) {
            NativeTouchGamepad.safeResetState()
            NativeTouchGamepad.safeDetach()
        } else {
            NativeTouchGamepad.safeEnsureAttached()
        }
    }

    private fun detectHardwareGamepad(): Boolean {
        val mgr = inputManager ?: return false
        return mgr.inputDeviceIds.any { id ->
            val dev = mgr.getInputDevice(id) ?: return@any false
            if (dev.isVirtual) return@any false
            val sources = dev.sources
            val isGamepad = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
            val isJoystick = (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
                dev.motionRanges.isNotEmpty()
            isGamepad || isJoystick
        }
    }
}
