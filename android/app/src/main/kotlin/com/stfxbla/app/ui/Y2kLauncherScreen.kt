package com.stfxbla.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stfxbla.app.R
import com.stfxbla.app.data.AppSettings
import com.stfxbla.app.data.ImportProgress
import com.stfxbla.app.data.GuestResolution
import com.stfxbla.app.data.MsaaMode
import com.stfxbla.app.data.RenderResolution
import com.stfxbla.app.data.ScreenMode
import com.stfxbla.app.data.TouchControlMode
import kotlin.math.roundToInt

private val NavyDeep = Color(0xFF050E24)
private val CyanGlow = Color(0xFF3CEBFF)
private val SegaBlueTop = Color(0xFF287AF0)
private val SegaBlueMid = Color(0xFF144CB8)
private val SegaBlueBot = Color(0xFF0A266A)
private val GoldTop = Color(0xFFFFD44F)
private val GoldMid = Color(0xFFFF9B14)
private val GoldBot = Color(0xFFD94F00)
private val SilverTop = Color(0xFFF5F9FF)
private val SilverMid = Color(0xFFBDD0EA)
private val SilverBot = Color(0xFF7B93B8)

private val GoldGradientColors = listOf(GoldTop, GoldMid, GoldBot)
private val SilverGradientColors = listOf(SilverTop, SilverMid, SilverBot)
private val SegaBlueGradientColors = listOf(SegaBlueTop, SegaBlueMid, SegaBlueBot)
private val GlossHighlightColors = listOf(Color(0x9CFFFFFF), Color(0x12FFFFFF))
private val HighlightBorderColors = listOf(Color.White, CyanGlow, Color(0xFFE0F7FF))
private val IdleBorderColors = listOf(Color(0xFFF2F7FF), Color(0xFF8FB4E6), Color(0xFFD0E3FC))
private val SheenGradientColors = listOf(Color.Transparent, Color(0x6EFFFFFF), Color.Transparent)
private val ScrimGradientColors = listOf(Color(0x6A051028), Color(0x9906122E), Color(0xD2040D24))
private val VignetteGradientColors = listOf(Color.Transparent, Color(0x55020714), Color(0xBD010510))
private val LogoGlowColors = listOf(Color(0x802AD8FF), Color(0x421464E8), Color(0x00071840))
private val OffscreenRtOptions = listOf(
    false to ("FULL RES (1.0x)" to "Original offscreen RTTs"),
    true to ("HALF RES (FAST)" to "4x faster 2D/offscreen GPU"),
)
private val FrameSkipOptions = listOf(
    false to ("OFF (60 FPS)" to "Render every frame"),
    true to ("ON (30 FPS)" to "Full speed, RTT-safe skip"),
)
private val SkipIntroOptions = listOf(
    true to ("ON (FAST BOOT)" to "Skip SEGA / CRI logos"),
    false to ("OFF (ORIGINAL)" to "Show boot splash logos"),
)

private val ChipShape = RoundedCornerShape(8.dp)
private val TabShape = RoundedCornerShape(8.dp)
private val ChipSelectedBg = Color(0xFF1966E0)
private val ChipUnselectedBg = Color(0x660B1E4A)
private val ChipSelectedText = Color.White
private val ChipUnselectedText = Color(0xFFB0C8EA)
private val ChipSelectedSubText = Color(0xFFD6F5FF)
private val ChipUnselectedSubText = Color(0xFF85A5CE)
private val ChipSelectedBorder = CyanGlow
private val ChipUnselectedBorder = Color(0x777EA6DA)

data class UpdateUiState(
    val currentVersion: String = "1.0",
    val latestVersion: String = "",
    val updateAvailable: Boolean = false,
    val releaseName: String = "",
    val releaseNotes: String = "",
    val assetName: String = "",
    val downloadUrl: String = "",
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val downloadProgress: Int = 0,
    val statusMessage: String = "Tap Check for Updates",
    val errorMessage: String? = null,
)

private enum class SettingsTab(val label: String) {
    VIDEO("VIDEO"),
    CONTROLS("CONTROLS"),
    GENERAL("GENERAL"),
}

enum class ArcadeButtonVariant {
    PRIMARY_GOLD,
    SEGA_BLUE,
    SILVER_UTILITY,
}

sealed interface LauncherModal {
    data object None : LauncherModal
    data object DataRequired : LauncherModal
    data class Importing(val progress: ImportProgress) : LauncherModal
    data class ImportError(val message: String) : LauncherModal
    data object Settings : LauncherModal
    data object Multiplayer : LauncherModal
    data class Mods(val modsPath: String, val entries: List<Pair<String, Boolean>>) : LauncherModal
}

/**
 * Shared Y2K backdrop composable used by both LauncherActivity and LayoutEditorActivity.
 * Decodes `R.drawable.launcher_bg` off the main thread with bounded sampling.
 */
@Composable
fun Y2kBackdrop(
    showLogoGlow: Boolean,
    pauseAnimations: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var bgBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(Unit) {
        bgBitmap = loadSampledImageBitmap(context, R.drawable.launcher_bg, 1920, 1080)
    }

    val bgAlphaState = animateFloatAsState(
        targetValue = if (bgBitmap != null) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "bgFade",
    )

    val haloPhaseState = if (showLogoGlow && !pauseAnimations) {
        val infiniteTransition = rememberInfiniteTransition(label = "backdropGlow")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4200, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "haloPhase",
        )
    } else {
        null
    }

    Box(modifier = modifier.background(NavyDeep)) {
        bgBitmap?.let { bmp ->
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = bgAlphaState.value },
            )
        }

        // Static scrim, edge vignette, and scanlines cached per surface size
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val scrimBrush = Brush.linearGradient(
                        colors = ScrimGradientColors,
                        start = Offset.Zero,
                        end = Offset(w, h * 0.25f),
                    )
                    val vignetteBrush = Brush.radialGradient(
                        colors = VignetteGradientColors,
                        center = Offset(w * 0.5f, h * 0.48f),
                        radius = maxOf(w, h) * 0.72f,
                    )
                    val stepPx = maxOf(5f, h / 110f)
                    onDrawBehind {
                        if (w <= 0f || h <= 0f) return@onDrawBehind
                        drawRect(brush = scrimBrush)
                        drawRect(brush = vignetteBrush)
                        var y = 0f
                        while (y < h) {
                            drawLine(
                                color = Color(0x16000000),
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = 2f,
                            )
                            y += stepPx
                        }
                    }
                },
        )

        // Pulsing cyan/blue energy aura behind left-middle logo (GPU layer alpha/scale only)
        if (showLogoGlow && haloPhaseState != null) {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val phase = haloPhaseState.value
                        alpha = 0.72f + 0.28f * phase
                        val s = 0.96f + 0.08f * phase
                        scaleX = s
                        scaleY = s
                    }
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val logoCenter = Offset(w * 0.27f, h * 0.45f)
                        val haloR = (h * 0.45f).coerceAtLeast(1f)
                        val glowBrush = Brush.radialGradient(
                            colors = LogoGlowColors,
                            center = logoCenter,
                            radius = haloR,
                        )
                        onDrawBehind {
                            if (w <= 0f || h <= 0f) return@onDrawBehind
                            drawCircle(
                                brush = glowBrush,
                                radius = haloR,
                                center = logoCenter,
                            )
                        }
                    },
            )
        }
    }
}

@Composable
fun Y2kLauncherScreen(
    dataReady: Boolean,
    settings: AppSettings,
    activeModal: LauncherModal,
    updateUiState: UpdateUiState = UpdateUiState(),
    onPlayClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMultiplayer: () -> Unit,
    onOpenMods: () -> Unit,
    onDataImportClick: () -> Unit,
    onSelectGameFolderForPlay: () -> Unit,
    onCancelImport: () -> Unit,
    onSettingsChanged: (AppSettings) -> Unit,
    onEditControlsLayout: () -> Unit,
    onResetSettingsAndLayout: () -> Unit,
    onCheckForUpdates: () -> Unit = {},
    onDownloadAndInstallUpdate: () -> Unit = {},
    onDismissModal: () -> Unit,
) {
    val context = LocalContext.current
    var logoBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(Unit) {
        logoBitmap = loadSampledImageBitmap(context, R.drawable.launcher_logo, 1024, 1024)
    }

    val playFocusRequester = remember { FocusRequester() }
    val settingsFocusRequester = remember { FocusRequester() }
    val multiFocusRequester = remember { FocusRequester() }
    val modsFocusRequester = remember { FocusRequester() }
    val dataFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        playFocusRequester.requestFocus()
    }

    LaunchedEffect(activeModal) {
        if (activeModal == LauncherModal.None) {
            playFocusRequester.requestFocus()
        }
    }

    val modalOpen = activeModal != LauncherModal.None
    val logoInfinite = if (!modalOpen) rememberInfiniteTransition(label = "logoAnim") else null
    val floatYState = logoInfinite?.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "logoFloatY",
    )
    val breatheScaleState = logoInfinite?.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.02f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "logoScale",
    )
    val unpackedPath = remember(context) { AppSettings.getUnpackedDir(context).absolutePath }

    MaterialTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        (keyEvent.key == Key.Back || keyEvent.key == Key.ButtonB) &&
                        activeModal != LauncherModal.None
                    ) {
                        if (activeModal is LauncherModal.Importing) {
                            onCancelImport()
                        } else {
                            onDismissModal()
                        }
                        true
                    } else {
                        false
                    }
                },
        ) {
            Y2kBackdrop(showLogoGlow = true, pauseAnimations = modalOpen, modifier = Modifier.fillMaxSize())

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(start = 26.dp, top = 16.dp, end = 26.dp, bottom = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left-middle column: floating animated logo
                Box(
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight()
                        .padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    logoBitmap?.let { logo ->
                        Image(
                            bitmap = logo,
                            contentDescription = "Sonic the Fighters XBLA Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    translationY = (floatYState?.value ?: 0f).dp.toPx()
                                    val s = breatheScaleState?.value ?: 1f
                                    scaleX = s
                                    scaleY = s
                                },
                        )
                    }
                }

                // Right column: 5 glossy Y2K buttons
                Column(
                    modifier = Modifier
                        .weight(0.46f)
                        .fillMaxHeight()
                        .padding(start = 14.dp, end = 6.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Y2kArcadeButton(
                        variant = ArcadeButtonVariant.PRIMARY_GOLD,
                        title = "PLAY",
                        badgeText = if (dataReady) "READY TO FIGHT" else "INSTALL DATA",
                        pauseAnimations = modalOpen,
                        modifier = Modifier
                            .weight(1.24f)
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .focusRequester(playFocusRequester),
                        onClick = onPlayClick,
                    )
                    Y2kArcadeButton(
                        variant = ArcadeButtonVariant.SEGA_BLUE,
                        title = "SETTINGS",
                        badgeText = if (updateUiState.updateAvailable) "UPDATE READY" else "VIDEO & TOUCH",
                        modifier = Modifier
                            .weight(1.0f)
                            .fillMaxWidth()
                            .padding(bottom = 5.dp)
                            .focusRequester(settingsFocusRequester),
                        onClick = onOpenSettings,
                    )
                    Y2kArcadeButton(
                        variant = ArcadeButtonVariant.SEGA_BLUE,
                        title = "MULTIPLAYER",
                        badgeText = "XNET STUB",
                        modifier = Modifier
                            .weight(1.0f)
                            .fillMaxWidth()
                            .padding(bottom = 5.dp)
                            .focusRequester(multiFocusRequester),
                        onClick = onOpenMultiplayer,
                    )
                    Y2kArcadeButton(
                        variant = ArcadeButtonVariant.SEGA_BLUE,
                        title = "MODS",
                        badgeText = "ADD-ONS",
                        modifier = Modifier
                            .weight(1.0f)
                            .fillMaxWidth()
                            .padding(bottom = 7.dp)
                            .focusRequester(modsFocusRequester),
                        onClick = onOpenMods,
                    )
                    Y2kArcadeButton(
                        variant = ArcadeButtonVariant.SILVER_UTILITY,
                        title = "DATA",
                        badgeText = if (dataReady) "RE-IMPORT _unpacked/" else "SETUP REQUIRED",
                        modifier = Modifier
                            .weight(0.78f)
                            .fillMaxWidth()
                            .focusRequester(dataFocusRequester),
                        onClick = onDataImportClick,
                    )
                }
            }

            // Clean floating version label centered at the bottom edge (no box/border)
            Text(
                text = "v1.0 • Sonic the Fighters",
                style = TextStyle(
                    color = Color(0xFFD6E6FA),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    shadow = Shadow(
                        color = Color(0xCC000000),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 4f,
                    ),
                ),
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp),
            )

            // Lightweight single-pass modal layer (no full-screen blur or offscreen alpha fade layer)
            if (activeModal != LauncherModal.None) {
                val canDismiss = activeModal !is LauncherModal.Importing
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ModalScrimColor)
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            if (canDismiss) onDismissModal()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    LauncherModalContent(
                        modal = activeModal,
                        settings = settings,
                        updateUiState = updateUiState,
                        unpackedPath = unpackedPath,
                        onSelectGameFolderForPlay = onSelectGameFolderForPlay,
                        onCancelImport = onCancelImport,
                        onSettingsChanged = onSettingsChanged,
                        onEditControlsLayout = onEditControlsLayout,
                        onResetSettingsAndLayout = onResetSettingsAndLayout,
                        onCheckForUpdates = onCheckForUpdates,
                        onDownloadAndInstallUpdate = onDownloadAndInstallUpdate,
                        onDismissModal = onDismissModal,
                    )
                }
            }
        }
    }
}

@Composable
private fun Y2kArcadeButton(
    variant: ArcadeButtonVariant,
    title: String,
    badgeText: String,
    pauseAnimations: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isTouchPressed by interactionSource.collectIsPressedAsState()
    var isFocused by remember { mutableStateOf(false) }
    var isKeyPressed by remember { mutableStateOf(false) }

    val targetScale = when {
        isTouchPressed || isKeyPressed -> 0.955f
        isFocused -> 1.025f
        else -> 1.0f
    }
    val animScaleState = animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "btnScale",
    )

    val sheenState = if (variant == ArcadeButtonVariant.PRIMARY_GOLD && !pauseAnimations) {
        val sheenInfinite = rememberInfiniteTransition(label = "sheen")
        sheenInfinite.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.45f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "sheenProgress",
        )
    } else {
        null
    }

    val highlighted = isFocused || isTouchPressed || isKeyPressed

    Box(
        modifier = modifier
            .graphicsLayer {
                val s = animScaleState.value
                scaleX = s
                scaleY = s
            }
            .onFocusChanged { focusState ->
                isFocused = focusState.isFocused
            }
            .focusable(interactionSource = interactionSource)
            .onPreviewKeyEvent { ev ->
                when (ev.key) {
                    Key.DirectionCenter, Key.Enter, Key.ButtonA -> {
                        if (ev.type == KeyEventType.KeyDown) {
                            isKeyPressed = true
                            true
                        } else if (ev.type == KeyEventType.KeyUp) {
                            isKeyPressed = false
                            onClick()
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Cached static button body, gloss highlight, and chrome bevel frame
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val pad = 4.dp.toPx()
                    val cw = (size.width - pad * 2f).coerceAtLeast(1f)
                    val ch = (size.height - pad * 2f).coerceAtLeast(1f)
                    val radius = ch * 0.22f
                    val corner = CornerRadius(radius, radius)
                    val topLeft = Offset(pad, pad)
                    val rectSize = Size(cw, ch)

                    val gradientColors = when (variant) {
                        ArcadeButtonVariant.PRIMARY_GOLD -> GoldGradientColors
                        ArcadeButtonVariant.SILVER_UTILITY -> SilverGradientColors
                        ArcadeButtonVariant.SEGA_BLUE -> SegaBlueGradientColors
                    }
                    val fillBrush = Brush.verticalGradient(
                        colors = gradientColors,
                        startY = pad,
                        endY = pad + ch,
                    )
                    val glossInsetX = 3.dp.toPx()
                    val glossInsetTop = 2.dp.toPx()
                    val glossBrush = Brush.verticalGradient(
                        colors = GlossHighlightColors,
                        startY = pad + glossInsetTop,
                        endY = pad + ch * 0.52f,
                    )
                    val glossTopLeft = Offset(pad + glossInsetX, pad + glossInsetTop)
                    val glossSize = Size((cw - glossInsetX * 2f).coerceAtLeast(1f), ch * 0.50f)
                    val glossCorner = CornerRadius(radius * 0.7f, radius * 0.7f)

                    val borderBrush = Brush.verticalGradient(
                        colors = if (highlighted) HighlightBorderColors else IdleBorderColors,
                        startY = pad,
                        endY = pad + ch,
                    )
                    val haloColor = if (variant == ArcadeButtonVariant.PRIMARY_GOLD) {
                        Color(0xAAFFE46B)
                    } else {
                        Color(0xAA3CEBFF)
                    }
                    val haloStroke = Stroke(width = 4.5.dp.toPx())
                    val borderStroke = Stroke(width = (if (highlighted) 2.4.dp else 1.8.dp).toPx())
                    val shadowTopLeft = Offset(pad, pad + 2.5.dp.toPx())

                    onDrawBehind {
                        if (highlighted) {
                            drawRoundRect(
                                color = haloColor,
                                topLeft = topLeft,
                                size = rectSize,
                                cornerRadius = corner,
                                style = haloStroke,
                            )
                        }
                        drawRoundRect(
                            color = Color(0x70000000),
                            topLeft = shadowTopLeft,
                            size = rectSize,
                            cornerRadius = corner,
                        )
                        drawRoundRect(
                            brush = fillBrush,
                            topLeft = topLeft,
                            size = rectSize,
                            cornerRadius = corner,
                        )
                        drawRoundRect(
                            brush = glossBrush,
                            topLeft = glossTopLeft,
                            size = glossSize,
                            cornerRadius = glossCorner,
                        )
                        drawRoundRect(
                            brush = borderBrush,
                            topLeft = topLeft,
                            size = rectSize,
                            cornerRadius = corner,
                            style = borderStroke,
                        )
                    }
                },
        )

        // Animated diagonal light sweep on PRIMARY_GOLD only
        if (sheenState != null) {
            val sheenPath = remember { Path() }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sheenProgress = sheenState.value
                if (sheenProgress !in -0.25f..1.25f) return@Canvas
                val pad = 4.dp.toPx()
                val cw = (size.width - pad * 2f).coerceAtLeast(1f)
                val ch = (size.height - pad * 2f).coerceAtLeast(1f)
                val sweepCenter = pad + cw * sheenProgress
                val bandW = cw * 0.18f
                val slant = ch * 0.45f
                sheenPath.reset()
                sheenPath.moveTo((sweepCenter - bandW).coerceIn(pad, pad + cw), pad)
                sheenPath.lineTo(sweepCenter.coerceIn(pad, pad + cw), pad)
                sheenPath.lineTo((sweepCenter - slant).coerceIn(pad, pad + cw), pad + ch)
                sheenPath.lineTo((sweepCenter - bandW - slant).coerceIn(pad, pad + cw), pad + ch)
                sheenPath.close()
                drawPath(
                    path = sheenPath,
                    brush = Brush.horizontalGradient(
                        colors = SheenGradientColors,
                        startX = sweepCenter - bandW - slant,
                        endX = sweepCenter,
                    ),
                )
            }
        }

        val isUtility = variant == ArcadeButtonVariant.SILVER_UTILITY
        val titleColor = if (isUtility) Color(0xFF0A1B42) else Color.White
        val badgeColor = if (isUtility) Color(0xFF173D8C) else Color(0xFFE6F4FF)
        val titleSize = when (variant) {
            ArcadeButtonVariant.PRIMARY_GOLD -> 21.sp
            ArcadeButtonVariant.SEGA_BLUE -> 16.sp
            ArcadeButtonVariant.SILVER_UTILITY -> 14.sp
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = TextStyle(
                    color = titleColor,
                    fontSize = titleSize,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    shadow = Shadow(
                        color = if (isUtility) Color(0x80FFFFFF) else Color(0xB8000000),
                        offset = Offset(0f, 2f),
                        blurRadius = if (isUtility) 2f else 5f,
                    ),
                ),
                maxLines = 1,
            )
            Text(
                text = badgeText,
                style = TextStyle(
                    color = badgeColor,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LauncherModalContent(
    modal: LauncherModal,
    settings: AppSettings,
    updateUiState: UpdateUiState,
    unpackedPath: String,
    onSelectGameFolderForPlay: () -> Unit,
    onCancelImport: () -> Unit,
    onSettingsChanged: (AppSettings) -> Unit,
    onEditControlsLayout: () -> Unit,
    onResetSettingsAndLayout: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit,
    onDismissModal: () -> Unit,
) {
    when (modal) {
        LauncherModal.None -> Unit

        LauncherModal.DataRequired -> Y2kGlassModalCard(
            title = "GAME DATA REQUIRED",
            subtitle = "First-time setup • Sonic the Fighters",
            dismissible = true,
            onDismiss = onDismissModal,
        ) {
            Text(
                text = "No unpacked Xbox 360 game files were found at:\n$unpackedPath\n\nTap SELECT _unpacked FOLDER to import your legally extracted game directory containing default.xex.",
                color = Color(0xFFE6F1FF),
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Y2kActionChipButton("LATER", Color(0xFF172F66), Color(0xFF7FA6D6), onDismissModal)
                Spacer(modifier = Modifier.width(10.dp))
                Y2kActionChipButton(
                    "SELECT _unpacked FOLDER",
                    Color(0xFFE67800),
                    Color(0xFFFFD86B),
                    onSelectGameFolderForPlay,
                )
            }
        }

        is LauncherModal.Importing -> Y2kGlassModalCard(
            title = "IMPORTING GAME DATA",
            subtitle = "Copying unpacked Xbox 360 assets into Android storage",
            dismissible = false,
            onDismiss = {},
        ) {
            Text(
                text = modal.progress.phase,
                color = Color(0xFFE6F1FF),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { (modal.progress.percent / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp)),
                color = CyanGlow,
                trackColor = Color(0x55132B66),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = modal.progress.currentFile.ifEmpty { "Waiting..." },
                color = Color(0xFF9DDFFF),
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Y2kActionChipButton("CANCEL IMPORT", Color(0xFF8C1D24), Color(0xFFFF9EA6), onCancelImport)
            }
        }

        is LauncherModal.ImportError -> Y2kGlassModalCard(
            title = "IMPORT ERROR",
            subtitle = "Validation check failed",
            dismissible = true,
            onDismiss = onDismissModal,
        ) {
            Text(
                text = modal.message,
                color = Color(0xFFE6F1FF),
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Y2kActionChipButton("OK", Color(0xFF1A4AA8), CyanGlow, onDismissModal)
            }
        }

        LauncherModal.Settings -> SettingsModalCard(
            settings = settings,
            updateUiState = updateUiState,
            onSettingsChanged = onSettingsChanged,
            onEditControlsLayout = onEditControlsLayout,
            onResetSettingsAndLayout = onResetSettingsAndLayout,
            onCheckForUpdates = onCheckForUpdates,
            onDownloadAndInstallUpdate = onDownloadAndInstallUpdate,
            onDismiss = onDismissModal,
        )

        LauncherModal.Multiplayer -> Y2kGlassModalCard(
            title = "MULTIPLAYER",
            subtitle = "XNet Session Lobby • Architecture Ready",
            dismissible = true,
            onDismiss = onDismissModal,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x55124CB8), ChipShape)
                    .border(1.5.dp, CyanGlow, ChipShape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "COMING SOON — P2P NETPLAY UNDER DEVELOPMENT",
                    color = Color(0xFF7CEBFF),
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LobbyStubCard(
                    title = "HOST MATCH",
                    body = "Create rollback / lockstep XNet room\nStatus: Hook Pending",
                    modifier = Modifier.weight(1f),
                )
                LobbyStubCard(
                    title = "JOIN MATCH",
                    body = "Connect by room code or LAN peer IP\nStatus: Hook Pending",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        is LauncherModal.Mods -> Y2kGlassModalCard(
            title = "MODS",
            subtitle = "Folder: ${modal.modsPath}",
            dismissible = true,
            onDismiss = onDismissModal,
        ) {
            if (modal.entries.isEmpty()) {
                Text(
                    text = "No mods installed — place mods in Android/data/com.stfxbla.app/files/mods\n\nThis directory is scanned automatically for future texture overrides, audio packs, and XEX patches.",
                    color = Color(0xFFE6F1FF),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            } else {
                Text(
                    text = "Detected ${modal.entries.size} entry(s) in mods/:",
                    color = Color(0xFF8FE9FF),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(8.dp))
                modal.entries.forEach { (name, isDir) ->
                    Text(
                        text = "• $name${if (isDir) "/" else ""}",
                        color = Color(0xFFE6F1FF),
                        fontSize = 13.5.sp,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Note: Mod-loader hooks are ready for future runtime integration.",
                    color = Color(0xFF9CB8DC),
                    fontSize = 12.5.sp,
                )
            }
        }
    }
}

@Composable
private fun SettingsModalCard(
    settings: AppSettings,
    updateUiState: UpdateUiState,
    onSettingsChanged: (AppSettings) -> Unit,
    onEditControlsLayout: () -> Unit,
    onResetSettingsAndLayout: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstallUpdate: () -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedTab by remember { mutableStateOf(SettingsTab.VIDEO) }

    Y2kGlassModalCard(
        title = "SETTINGS",
        subtitle = "Video, Touch Controls & General Preferences",
        dismissible = true,
        scrollable = false,
        fixedModalHeight = true,
        onDismiss = onDismiss,
    ) {
        // Lightweight 3-tab selector bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingsTab.entries.forEach { tab ->
                val selected = selectedTab == tab
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(if (selected) ChipSelectedBg else ChipUnselectedBg, TabShape)
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) ChipSelectedBorder else ChipUnselectedBorder,
                            shape = TabShape,
                        )
                        .clickable { selectedTab = tab }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.label,
                        color = if (selected) ChipSelectedText else ChipUnselectedText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Only compose the active tab's 2-5 rows inside a keyed LazyColumn
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (selectedTab) {
                SettingsTab.VIDEO -> {
                    item(key = "screen_mode") {
                        SettingsSectionHeader("ASPECT RATIO")
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ScreenMode.entries.forEach { mode ->
                                SettingsOptionChip(
                                    label = mode.label,
                                    subtitle = mode.subtitle,
                                    selected = settings.screenMode == mode,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSettingsChanged(settings.copy(screenMode = mode)) },
                                )
                            }
                        }
                    }

                    item(key = "guest_resolution") {
                        SettingsSectionHeader("GUEST GAME RESOLUTION")
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GuestResolution.entries.forEach { res ->
                                SettingsOptionChip(
                                    label = res.label,
                                    subtitle = res.subtitle,
                                    selected = settings.guestResolution == res,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSettingsChanged(settings.copy(guestResolution = res)) },
                                )
                            }
                        }
                    }

                    item(key = "display_surface") {
                        SettingsSectionHeader("DISPLAY SURFACE")
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RenderResolution.entries.forEach { res ->
                                SettingsOptionChip(
                                    label = res.label,
                                    subtitle = res.subtitle,
                                    selected = settings.renderResolution == res,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSettingsChanged(settings.copy(renderResolution = res)) },
                                )
                            }
                        }
                    }

                    item(key = "msaa") {
                        SettingsSectionHeader("ANTI-ALIASING (MSAA)")
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MsaaMode.entries.forEach { mode ->
                                SettingsOptionChip(
                                    label = mode.label,
                                    subtitle = mode.subtitle,
                                    selected = settings.msaaMode == mode,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSettingsChanged(settings.copy(msaaMode = mode)) },
                                )
                            }
                        }
                    }

                    item(key = "offscreen_rt") {
                        SettingsSectionHeader("OFFSCREEN EFFECTS (RTT)")
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OffscreenRtOptions.forEach { (halfRes, labels) ->
                                SettingsOptionChip(
                                    label = labels.first,
                                    subtitle = labels.second,
                                    selected = settings.offscreenRtHalfRes == halfRes,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSettingsChanged(settings.copy(offscreenRtHalfRes = halfRes)) },
                                )
                            }
                        }
                    }

                    item(key = "frame_skip") {
                        SettingsSectionHeader("FRAME SKIP (30 FPS FULL SPEED)")
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FrameSkipOptions.forEach { (enabled, labels) ->
                                SettingsOptionChip(
                                    label = labels.first,
                                    subtitle = labels.second,
                                    selected = settings.frameSkip30Fps == enabled,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSettingsChanged(settings.copy(frameSkip30Fps = enabled)) },
                                )
                            }
                        }
                    }
                }

                SettingsTab.CONTROLS -> {
                    item(key = "touch_mode") {
                        SettingsSectionHeader("TOUCH CONTROLS MODE")
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TouchControlMode.entries.forEach { mode ->
                                SettingsOptionChip(
                                    label = mode.label,
                                    subtitle = "",
                                    selected = settings.touchMode == mode,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSettingsChanged(settings.copy(touchMode = mode)) },
                                )
                            }
                        }
                    }

                    item(key = "edit_touch_layout") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0E7A50), ChipShape)
                                .border(1.5.dp, Color(0xFF66FFC0), ChipShape)
                                .clickable(onClick = onEditControlsLayout)
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "EDIT TOUCH LAYOUT",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                            )
                        }
                    }

                    item(key = "touch_opacity") {
                        SettingsSectionHeader("TOUCH CONTROLS OPACITY (${(settings.globalOpacity * 100f).roundToInt()}%)")
                        Slider(
                            value = settings.globalOpacity,
                            onValueChange = { onSettingsChanged(settings.copy(globalOpacity = it)) },
                            valueRange = AppSettings.MIN_OPACITY..AppSettings.MAX_OPACITY,
                            modifier = Modifier.height(26.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = CyanGlow,
                                activeTrackColor = SegaBlueTop,
                                inactiveTrackColor = Color(0x552B4C8C),
                            ),
                        )
                    }

                    item(key = "touch_scale") {
                        SettingsSectionHeader("TOUCH CONTROLS SCALE (${(settings.globalScale * 100f).roundToInt()}%)")
                        Slider(
                            value = settings.globalScale,
                            onValueChange = { onSettingsChanged(settings.copy(globalScale = it)) },
                            valueRange = AppSettings.MIN_SCALE..AppSettings.MAX_SCALE,
                            modifier = Modifier.height(26.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = CyanGlow,
                                activeTrackColor = SegaBlueTop,
                                inactiveTrackColor = Color(0x552B4C8C),
                            ),
                        )
                    }
                }

                SettingsTab.GENERAL -> {
                    item(key = "skip_intro_logos") {
                        SettingsSectionHeader("SKIP INTRO LOGOS")
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SkipIntroOptions.forEach { (enabled, labels) ->
                                SettingsOptionChip(
                                    label = labels.first,
                                    subtitle = labels.second,
                                    selected = settings.skipIntroLogos == enabled,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSettingsChanged(settings.copy(skipIntroLogos = enabled)) },
                                )
                            }
                        }
                    }

                    item(key = "updates") {
                        SettingsSectionHeader("UPDATES (GITHUB RELEASES)")
                        Spacer(modifier = Modifier.height(5.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ChipUnselectedBg, ChipShape)
                                .border(1.dp, ChipUnselectedBorder, ChipShape)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "Current: v${updateUiState.currentVersion}" +
                                            if (updateUiState.latestVersion.isNotBlank()) {
                                                "  •  Latest: v${updateUiState.latestVersion}"
                                            } else {
                                                ""
                                            },
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = updateUiState.errorMessage ?: updateUiState.statusMessage,
                                        color = if (updateUiState.errorMessage != null) {
                                            Color(0xFFFF9CA5)
                                        } else if (updateUiState.updateAvailable) {
                                            Color(0xFF7BFFBE)
                                        } else {
                                            ChipUnselectedSubText
                                        },
                                        fontSize = 11.sp,
                                    )
                                }
                                Y2kActionChipButton(
                                    label = if (updateUiState.checking) "CHECKING..." else "CHECK FOR UPDATES",
                                    fillColor = Color(0xFF1A469B),
                                    borderColor = Color(0xFF7BEFFF),
                                    onClick = { if (!updateUiState.checking) onCheckForUpdates() },
                                )
                            }

                            if (updateUiState.releaseNotes.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = updateUiState.releaseNotes.take(220),
                                    color = Color(0xFFCFE2FA),
                                    fontSize = 11.sp,
                                    maxLines = 3,
                                )
                            }

                            if (updateUiState.downloading) {
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { updateUiState.downloadProgress / 100f },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                    color = Color(0xFF3CEBFF),
                                    trackColor = Color(0xFF10244E),
                                )
                            } else if (updateUiState.updateAvailable && updateUiState.downloadUrl.isNotBlank()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Y2kActionChipButton(
                                    label = "DOWNLOAD & INSTALL v${updateUiState.latestVersion}",
                                    fillColor = Color(0xFF0E6E46),
                                    borderColor = Color(0xFF7BFFBE),
                                    onClick = onDownloadAndInstallUpdate,
                                )
                            }
                        }
                    }

                    item(key = "reset_defaults") {
                        SettingsSectionHeader("MAINTENANCE")
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Restore GPU auto-defaults & touch layout",
                                color = ChipUnselectedText,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                            )
                            Y2kActionChipButton(
                                "RESET DEFAULTS",
                                Color(0xFF28437C),
                                Color(0xFFB8D4F8),
                                onResetSettingsAndLayout,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(text: String) {
    Text(
        text = text,
        color = Color(0xFF8FE9FF),
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun SettingsOptionChip(
    label: String,
    subtitle: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .background(if (selected) ChipSelectedBg else ChipUnselectedBg, ChipShape)
            .border(
                width = if (selected) 1.8.dp else 1.dp,
                color = if (selected) ChipSelectedBorder else ChipUnselectedBorder,
                shape = ChipShape,
            )
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            color = if (selected) ChipSelectedText else ChipUnselectedText,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                color = if (selected) ChipSelectedSubText else ChipUnselectedSubText,
                fontSize = 9.5.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LobbyStubCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(Color(0x440D204C), ChipShape)
            .border(1.2.dp, Color(0x667CA9E8), ChipShape)
            .padding(14.dp),
    ) {
        Text(
            text = title,
            color = Color(0xFFD5EAFF),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = body,
            color = Color(0xFF91AFCF),
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
        )
    }
}

private val ModalScrimColor = Color.Black.copy(alpha = 0.72f)
private val ModalBorderColors = listOf(Color(0xFFD9EBFF), CyanGlow, Color(0xFF7FA6D6), Color(0xFFE5F2FF))
private val ModalBgColors = listOf(Color(0xF00C2252), Color(0xF0061230), Color(0xF5040C20))
private val ModalHighlightColors = listOf(Color(0x2EFFFFFF), Color(0x04FFFFFF))

@Composable
private fun Y2kGlassModalCard(
    title: String,
    subtitle: String,
    dismissible: Boolean,
    scrollable: Boolean = true,
    fixedModalHeight: Boolean = false,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sizeModifier = if (fixedModalHeight) {
        Modifier
            .widthIn(min = 320.dp, max = 600.dp)
            .fillMaxWidth(0.78f)
            .fillMaxHeight(0.92f)
    } else {
        Modifier
            .widthIn(min = 320.dp, max = 600.dp)
            .fillMaxWidth(0.78f)
    }
    Box(
        modifier = sizeModifier
            .drawWithCache {
                val radiusPx = 14.dp.toPx()
                val corner = CornerRadius(radiusPx, radiusPx)
                val bgBrush = Brush.verticalGradient(ModalBgColors)
                val highlightBrush = Brush.verticalGradient(
                    colors = ModalHighlightColors,
                    startY = 4.dp.toPx(),
                    endY = 52.dp.toPx(),
                )
                val borderBrush = Brush.linearGradient(ModalBorderColors)
                val strokeWidthPx = 2.dp.toPx()
                val highlightPadX = 8.dp.toPx()
                val highlightPadY = 4.dp.toPx()
                val highlightHeight = 46.dp.toPx()
                val highlightCorner = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                onDrawBehind {
                    drawRoundRect(brush = bgBrush, cornerRadius = corner)
                    drawRoundRect(
                        brush = highlightBrush,
                        topLeft = Offset(highlightPadX, highlightPadY),
                        size = Size((size.width - highlightPadX * 2f).coerceAtLeast(0f), highlightHeight),
                        cornerRadius = highlightCorner,
                    )
                    drawRoundRect(
                        brush = borderBrush,
                        cornerRadius = corner,
                        style = Stroke(width = strokeWidthPx),
                    )
                }
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { /* absorb clicks so backdrop doesn't dismiss when tapping card */ },
    ) {
        val columnModifier = if (scrollable) {
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp)
        } else {
            Modifier.padding(horizontal = 22.dp, vertical = 14.dp)
        }
        Column(modifier = columnModifier) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            color = Color(0xFF7BE8FF),
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (dismissible) {
                    Spacer(modifier = Modifier.width(12.dp))
                    Y2kActionChipButton("CLOSE", Color(0xFF1A3A7A), Color(0xFF8DB9F2), onDismiss)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.5.dp)
                    .background(Color(0x553CEBFF)),
            )
            Spacer(modifier = Modifier.height(12.dp))

            content()
        }
    }
}

@Composable
private fun Y2kActionChipButton(
    label: String,
    fillColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .background(fillColor, ChipShape)
            .border(1.5.dp, borderColor, ChipShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}
