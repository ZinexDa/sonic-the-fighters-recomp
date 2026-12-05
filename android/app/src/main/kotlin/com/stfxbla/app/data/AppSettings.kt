package com.stfxbla.app.data

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets

enum class TouchControlMode(val key: String, val label: String) {
    AUTO("auto", "AUTO"),
    ALWAYS_ON("show", "ALWAYS ON"),
    HIDDEN("hide", "HIDDEN");

    companion object {
        fun fromKey(key: String?): TouchControlMode =
            entries.firstOrNull { it.key == key } ?: AUTO
    }
}

enum class RenderResolution(val key: String, val label: String, val subtitle: String) {
    PERF_720P("720p", "720p SURFACE", "1280×720 (Default)"),
    NATIVE("native", "NATIVE SURFACE", "Full display resolution");

    companion object {
        fun fromKey(key: String?): RenderResolution =
            entries.firstOrNull { it.key == key } ?: PERF_720P
    }
}

enum class GuestResolution(
    val key: String,
    val label: String,
    val subtitle: String,
    val width: Int,
    val height: Int,
) {
    RES_480P("480p", "480p FAST", "800×480 (1–2 Bands)", 800, 480),
    RES_720P("720p", "720p BALANCED", "1280×720 (1–3 Bands)", 1280, 720),
    RES_1080P("1080p", "1080p ULTRA", "1920×1080 (2–7 Bands)", 1920, 1080);

    companion object {
        fun fromKey(key: String?): GuestResolution? = when (key) {
            "480p", "0.66", "0.6667", "0.5" -> RES_480P
            "720p", "1.0" -> RES_720P
            "1080p" -> RES_1080P
            else -> entries.firstOrNull { it.key == key }
        }
    }
}

enum class MsaaMode(
    val key: String,
    val label: String,
    val subtitle: String,
    val force1x: Boolean,
) {
    GAME_DEFAULT("game", "EXPERIMENTAL (2x/4x MSAA)", "May freeze textures or fail on low-end GPUs", false),
    OFF_1X("1x", "1x OFF (FAST)", "Recommended for animated stages", true);

    companion object {
        fun fromKey(key: String?): MsaaMode? =
            entries.firstOrNull { it.key == key }
    }
}

enum class ScreenMode(
    val key: String,
    val label: String,
    val subtitle: String,
) {
    ORIGINAL("original", "4:3 ORIGINAL", "Original 4:3 + borders"),
    WIDE_16_9("wide16_9", "16:9 FIT", "16:9 widescreen, no stretch"),
    FULLSCREEN("fullscreen", "FULLSCREEN STRETCH", "Fill display edge-to-edge");

    companion object {
        fun fromKey(key: String?): ScreenMode? =
            entries.firstOrNull { it.key == key }
    }
}

/**
 * Cross-process persistent settings for LauncherActivity and :game StfXblaActivity,
 * stored as JSON in `<filesDir>/stf_settings.json`.
 */
data class AppSettings(
    val touchMode: TouchControlMode = TouchControlMode.AUTO,
    val globalOpacity: Float = DEFAULT_OPACITY,
    val globalScale: Float = DEFAULT_SCALE,
    val renderResolution: RenderResolution = RenderResolution.PERF_720P,
    val guestResolution: GuestResolution = GuestResolution.RES_720P,
    val msaaMode: MsaaMode = MsaaMode.GAME_DEFAULT,
    val screenMode: ScreenMode = ScreenMode.WIDE_16_9,
    val offscreenRtHalfRes: Boolean = false,
    val frameSkip30Fps: Boolean = false,
    val safeTextureResolve: Boolean = false,
    val skipIntroLogos: Boolean = true,
) {
    fun save(context: Context) {
        val sanitized = copy(
            globalOpacity = globalOpacity.coerceIn(MIN_OPACITY, MAX_OPACITY),
            globalScale = globalScale.coerceIn(MIN_SCALE, MAX_SCALE),
        )
        val file = File(context.filesDir, SETTINGS_FILENAME)
        runCatching {
            val json = JSONObject().apply {
                put("settingsVersion", CURRENT_SETTINGS_VERSION)
                put("touchMode", sanitized.touchMode.key)
                put("globalOpacity", sanitized.globalOpacity.toDouble())
                put("globalScale", sanitized.globalScale.toDouble())
                put("renderResolution", sanitized.renderResolution.key)
                put("guestResolution", sanitized.guestResolution.key)
                put("msaaMode", sanitized.msaaMode.key)
                put("screenMode", sanitized.screenMode.key)
                put("offscreenRtHalfRes", sanitized.offscreenRtHalfRes)
                put("frameSkip30Fps", sanitized.frameSkip30Fps)
                put("safeTextureResolve", sanitized.safeTextureResolve)
                put("skipIntroLogos", sanitized.skipIntroLogos)
            }
            file.writeText(json.toString(2), StandardCharsets.UTF_8)
        }
    }

    companion object {
        private const val LOG_TAG = "stf_xbla"

        const val MIN_OPACITY = 0.20f
        const val MAX_OPACITY = 1.00f
        const val DEFAULT_OPACITY = 0.82f

        const val MIN_SCALE = 0.65f
        const val MAX_SCALE = 1.45f
        const val DEFAULT_SCALE = 1.00f

        private const val SETTINGS_FILENAME = "stf_settings.json"
        private const val CURRENT_SETTINGS_VERSION = 4

        enum class GpuTier {
            LOW_TIER,
            MID_TIER,
            HIGH_TIER,
        }

        @Volatile
        private var cachedGpuRenderer: String? = null

        @Volatile
        private var cachedGpuTier: GpuTier? = null

        private fun queryEglRendererString(): String {
            cachedGpuRenderer?.let { return it }
            val detected = runCatching {
                val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
                if (display == EGL14.EGL_NO_DISPLAY) return@runCatching ""
                val version = IntArray(2)
                if (!EGL14.eglInitialize(display, version, 0, version, 1)) return@runCatching ""
                try {
                    val configAttrs = intArrayOf(
                        EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                        EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                        EGL14.EGL_NONE,
                    )
                    val configs = arrayOfNulls<EGLConfig>(1)
                    val numConfigs = IntArray(1)
                    if (!EGL14.eglChooseConfig(display, configAttrs, 0, configs, 0, 1, numConfigs, 0) ||
                        numConfigs[0] <= 0 || configs[0] == null
                    ) {
                        return@runCatching ""
                    }
                    val pbufferAttrs = intArrayOf(
                        EGL14.EGL_WIDTH, 1,
                        EGL14.EGL_HEIGHT, 1,
                        EGL14.EGL_NONE,
                    )
                    val surface = EGL14.eglCreatePbufferSurface(display, configs[0], pbufferAttrs, 0)
                    val ctxAttrs = intArrayOf(
                        EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                        EGL14.EGL_NONE,
                    )
                    val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, ctxAttrs, 0)
                    if (surface == EGL14.EGL_NO_SURFACE || context == EGL14.EGL_NO_CONTEXT) {
                        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
                        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                        return@runCatching ""
                    }
                    try {
                        val prevDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
                        val prevRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
                        val prevCtx = EGL14.eglGetCurrentContext()
                        if (EGL14.eglMakeCurrent(display, surface, surface, context)) {
                            val renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
                            EGL14.eglMakeCurrent(display, prevDraw, prevRead, prevCtx)
                            renderer
                        } else {
                            ""
                        }
                    } finally {
                        EGL14.eglDestroyContext(display, context)
                        EGL14.eglDestroySurface(display, surface)
                    }
                } finally {
                    EGL14.eglTerminate(display)
                }
            }.getOrDefault("")
            cachedGpuRenderer = detected
            return detected
        }

        fun detectGpuRenderer(): String = queryEglRendererString()

        fun detectGpuTier(): GpuTier {
            cachedGpuTier?.let { return it }
            val renderer = queryEglRendererString().lowercase()
            val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Build.SOC_MODEL.orEmpty().lowercase()
            } else {
                ""
            }
            val board = Build.BOARD.orEmpty().lowercase()

            val isExplicitHighTier =
                renderer.contains("mali-g615") ||
                    renderer.contains("mali-g710") ||
                    renderer.contains("mali-g715") ||
                    renderer.contains("mali-g720") ||
                    renderer.contains("immortalis") ||
                    renderer.contains("xclipse")

            val isMidTier =
                !isExplicitHighTier && (
                    renderer.contains("mali-g68") ||
                        renderer.contains("mali-g77") ||
                        renderer.contains("mali-g78")
                    )

            val isLowTier =
                !isExplicitHighTier && !isMidTier && (
                    renderer.contains("adreno (tm) 610") ||
                        renderer.contains("adreno 610") ||
                        renderer.contains("adreno (tm) 612") ||
                        renderer.contains("adreno 612") ||
                        renderer.contains("adreno (tm) 50") ||
                        renderer.contains("adreno 50") ||
                        renderer.contains("mali-g52") ||
                        renderer.contains("mali-g57") ||
                        renderer.contains("mali-g71") ||
                        renderer.contains("powervr") ||
                        socModel.contains("sm6225") ||
                        socModel.contains("sm6115") ||
                        socModel.contains("sm4250") ||
                        socModel.contains("sm4350") ||
                        board.contains("bengal") ||
                        board.contains("khaje")
                    )

            val tier = when {
                isLowTier -> GpuTier.LOW_TIER
                isMidTier -> GpuTier.MID_TIER
                else -> GpuTier.HIGH_TIER
            }

            cachedGpuTier = tier
            Log.i(
                LOG_TAG,
                "GPU auto-detect: renderer='$renderer', soc='$socModel', board='$board' -> " +
                    when (tier) {
                        GpuTier.LOW_TIER ->
                            "LOW_TIER (Guest 480p + 1x MSAA + Half-Res RTT 0.5x [UI 1.0x] + 30 FPS Frame Skip + Skip Intro)"
                        GpuTier.MID_TIER ->
                            "MID_TIER (Guest 480p + 1x MSAA + Half-Res RTT 0.5x [UI 1.0x] + 30 FPS Frame Skip + Skip Intro)"
                        GpuTier.HIGH_TIER ->
                            "HIGH_TIER (Guest 720p + Game Default MSAA + Full-Res RTT + Native 60 FPS + Skip Intro)"
                    },
            )
            return tier
        }

        fun isLowTierMobileGpu(): Boolean = detectGpuTier() == GpuTier.LOW_TIER

        fun defaultForDevice(): AppSettings {
            val isPowerVr = detectGpuRenderer().contains("powervr", ignoreCase = true)
            return when (detectGpuTier()) {
                GpuTier.LOW_TIER -> AppSettings(
                    guestResolution = GuestResolution.RES_480P,
                    msaaMode = MsaaMode.OFF_1X,
                    offscreenRtHalfRes = true,
                    frameSkip30Fps = true,
                    safeTextureResolve = isPowerVr,
                    skipIntroLogos = true,
                )
                GpuTier.MID_TIER -> AppSettings(
                    guestResolution = GuestResolution.RES_480P,
                    msaaMode = MsaaMode.OFF_1X,
                    offscreenRtHalfRes = true,
                    frameSkip30Fps = true,
                    safeTextureResolve = false,
                    skipIntroLogos = true,
                )
                GpuTier.HIGH_TIER -> AppSettings(
                    guestResolution = GuestResolution.RES_720P,
                    msaaMode = MsaaMode.GAME_DEFAULT,
                    offscreenRtHalfRes = false,
                    frameSkip30Fps = false,
                    safeTextureResolve = false,
                    skipIntroLogos = true,
                )
            }
        }

        fun load(context: Context): AppSettings {
            val defaults = defaultForDevice()
            val file = File(context.filesDir, SETTINGS_FILENAME)
            if (!file.isFile) return defaults
            return runCatching {
                val obj = JSONObject(file.readText(StandardCharsets.UTF_8))
                val savedVersion = obj.optInt("settingsVersion", 1)
                val touchMode = TouchControlMode.fromKey(obj.optString("touchMode", defaults.touchMode.key))
                val globalOpacity = obj.optDouble("globalOpacity", DEFAULT_OPACITY.toDouble())
                    .toFloat()
                    .takeIf { !it.isNaN() }
                    ?.coerceIn(MIN_OPACITY, MAX_OPACITY) ?: DEFAULT_OPACITY
                val globalScale = obj.optDouble("globalScale", DEFAULT_SCALE.toDouble())
                    .toFloat()
                    .takeIf { !it.isNaN() }
                    ?.coerceIn(MIN_SCALE, MAX_SCALE) ?: DEFAULT_SCALE
                val skipIntroLogos = obj.optBoolean("skipIntroLogos", defaults.skipIntroLogos)
                if (savedVersion < CURRENT_SETTINGS_VERSION) {
                    val migrated = defaults.copy(
                        touchMode = touchMode,
                        globalOpacity = globalOpacity,
                        globalScale = globalScale,
                        skipIntroLogos = skipIntroLogos,
                    )
                    Log.i(
                        LOG_TAG,
                        "Migrated stf_settings.json v$savedVersion -> v$CURRENT_SETTINGS_VERSION " +
                            "(video defaults refreshed for device, touch/intro preserved)",
                    )
                    migrated.save(context)
                    return@runCatching migrated
                }
                val rawResKey = when {
                    obj.has("guestResolution") -> obj.optString("guestResolution")
                    obj.has("internalRenderScale") -> obj.optString("internalRenderScale")
                    else -> null
                }
                AppSettings(
                    touchMode = touchMode,
                    globalOpacity = globalOpacity,
                    globalScale = globalScale,
                    renderResolution = RenderResolution.fromKey(
                        obj.optString("renderResolution", defaults.renderResolution.key),
                    ),
                    guestResolution = GuestResolution.fromKey(rawResKey) ?: defaults.guestResolution,
                    msaaMode = MsaaMode.fromKey(
                        if (obj.has("msaaMode")) obj.optString("msaaMode") else null,
                    ) ?: defaults.msaaMode,
                    screenMode = ScreenMode.fromKey(
                        if (obj.has("screenMode")) obj.optString("screenMode") else null,
                    ) ?: defaults.screenMode,
                    offscreenRtHalfRes = obj.optBoolean("offscreenRtHalfRes", defaults.offscreenRtHalfRes),
                    frameSkip30Fps = obj.optBoolean("frameSkip30Fps", defaults.frameSkip30Fps),
                    safeTextureResolve = obj.optBoolean("safeTextureResolve", defaults.safeTextureResolve),
                    skipIntroLogos = skipIntroLogos,
                )
            }.getOrDefault(defaults)
        }

        fun getUnpackedDir(context: Context): File {
            val base = context.getExternalFilesDir(null) ?: context.filesDir
            return File(base, "_unpacked")
        }

        fun getCacheDir(context: Context): File {
            val base = context.getExternalFilesDir(null) ?: context.filesDir
            return File(base, "cache")
        }

        fun getDefaultXexFile(context: Context): File =
            File(getUnpackedDir(context), "default.xex")

        fun hasValidGameData(context: Context): Boolean {
            val xex = getDefaultXexFile(context)
            return xex.isFile && xex.length() > 0L
        }

        fun getModsDir(context: Context): File {
            val base = context.getExternalFilesDir(null) ?: context.filesDir
            return File(base, "mods")
        }

        fun ensureModsDir(context: Context): File =
            getModsDir(context).apply {
                if (!exists()) mkdirs()
            }

        fun getLogFile(context: Context): File {
            val base = context.getExternalFilesDir(null) ?: context.filesDir
            return File(base, "stf_log.txt")
        }

        fun buildDebugLogReport(context: Context, settings: AppSettings): String {
            val renderer = detectGpuRenderer().ifBlank { "Unknown" }
            val tier = detectGpuTier().name
            val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Build.SOC_MODEL.orEmpty().ifBlank { Build.HARDWARE }
            } else {
                Build.HARDWARE
            }
            val sb = StringBuilder(2048)
            sb.appendLine("=== Sonic the Fighters Recompiled (Android v1.0.2) ===")
            sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SoC: $soc, Board: ${Build.BOARD})")
            sb.appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            sb.appendLine("GPU: $renderer (Tier: $tier)")
            sb.appendLine(
                "Settings: guest=${settings.guestResolution.key} (${settings.guestResolution.width}x${settings.guestResolution.height}), " +
                    "surface=${settings.renderResolution.key}, aspect=${settings.screenMode.key}, " +
                    "msaa=${settings.msaaMode.key} (force1x=${settings.msaaMode.force1x}), " +
                    "offscreenRtHalfRes=${settings.offscreenRtHalfRes}, frameSkip=${settings.frameSkip30Fps}, " +
                    "safeTextureResolve=${settings.safeTextureResolve}, skipIntro=${settings.skipIntroLogos}, " +
                    "touch=${settings.touchMode.key}",
            )
            sb.appendLine()
            val baseDir = context.getExternalFilesDir(null) ?: context.filesDir
            val primaryLog = getLogFile(context)
            val fallbackLogs = listOf(
                File(baseDir, "stf_xbla.log"),
                File(baseDir, "logs/stf_xbla.log"),
            )
            val activeLog = when {
                primaryLog.isFile && primaryLog.length() > 0L -> primaryLog
                else -> fallbackLogs.firstOrNull { it.isFile && it.length() > 0L } ?: primaryLog
            }
            if (!activeLog.isFile || activeLog.length() == 0L) {
                sb.appendLine("--- ${activeLog.name} (no session log captured yet; launch the game first) ---")
            } else {
                sb.appendLine("--- ${activeLog.name} (last ~100 lines) ---")
                val tail = runCatching {
                    val lines = activeLog.readLines(StandardCharsets.UTF_8)
                    val slice = if (lines.size > 100) lines.takeLast(100) else lines
                    slice.joinToString("\n")
                }.getOrDefault("(failed to read ${activeLog.name})")
                val maxChars = 7000
                if (tail.length > maxChars) {
                    sb.appendLine("...(truncated)...")
                    sb.appendLine(tail.takeLast(maxChars))
                } else {
                    sb.appendLine(tail)
                }
            }
            return sb.toString()
        }
    }
}
