package com.stfxbla.app.input

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.stfxbla.app.data.AppSettings
import com.stfxbla.app.data.TouchControlMode
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Multi-touch fighting-game overlay layered above SDL/Vulkan or the layout editor backdrop.
 * Translates thumbstick + P / K / B / P+K / P+K+B / START / BACK gestures into SDL3
 * virtual gamepad events via JNI with combo-safe bitmask merging.
 */
class TouchOverlayView(context: Context) : View(context) {

    interface OverlayListener {
        fun onEditModeSaved(specs: List<TouchControlSpec>)
        fun onEditModeExited()
    }

    companion object {
        private const val BIT_SOUTH = 1 shl NativeTouchGamepad.BUTTON_SOUTH // Xbox A -> P (Punch)
        private const val BIT_EAST = 1 shl NativeTouchGamepad.BUTTON_EAST   // Xbox B -> K (Kick)
        private const val BIT_WEST = 1 shl NativeTouchGamepad.BUTTON_WEST   // Xbox X -> B (Barrier)
        private const val BIT_BACK = 1 shl NativeTouchGamepad.BUTTON_BACK
        private const val BIT_START = 1 shl NativeTouchGamepad.BUTTON_START
        private const val STICK_DEADZONE = 0.08f
    }

    private val renderer = ControlIconRenderer(context)
    private val primaryIds = setOf(
        TouchLayoutManager.ID_BTN_P,
        TouchLayoutManager.ID_BTN_K,
        TouchLayoutManager.ID_BTN_B,
    )
    private val controlBitmasks = mapOf(
        TouchLayoutManager.ID_BTN_P to BIT_SOUTH,
        TouchLayoutManager.ID_BTN_K to BIT_EAST,
        TouchLayoutManager.ID_BTN_B to BIT_WEST,
        TouchLayoutManager.ID_BTN_PK to (BIT_SOUTH or BIT_EAST),
        TouchLayoutManager.ID_BTN_PB to (BIT_SOUTH or BIT_WEST),
        TouchLayoutManager.ID_BTN_KB to (BIT_EAST or BIT_WEST),
        TouchLayoutManager.ID_BTN_PKB to (BIT_SOUTH or BIT_EAST or BIT_WEST),
        TouchLayoutManager.ID_BTN_BACK to BIT_BACK,
        TouchLayoutManager.ID_BTN_START to BIT_START,
    )

    private var specs: MutableList<TouchControlSpec> = TouchLayoutManager.load(context)
    private var globalOpacity: Float = AppSettings.DEFAULT_OPACITY
    private var globalScale: Float = AppSettings.DEFAULT_SCALE
    private var userVisible: Boolean = true
    private var hardwareHidden: Boolean = false
    private var editMode: Boolean = false

    var nativeDispatchEnabled: Boolean = true
    var overlayListener: OverlayListener? = null

    private var stickPointerId: Int = -1
    private var stickDx: Float = 0f
    private var stickDy: Float = 0f
    private var lastDispatchedAxisX: Short = 0
    private var lastDispatchedAxisY: Short = 0
    private val pointerButtonIds = mutableMapOf<Int, String>()
    private val pointerSlidePrimaryButtons = mutableMapOf<Int, MutableSet<String>>()
    private var lastDispatchedMask: Int = 0

    private var selectedId: String = TouchLayoutManager.ID_BTN_P
    private var dragPointerId: Int = -1
    private var dragOffsetX: Float = 0f
    private var dragOffsetY: Float = 0f
    private var scalingInProgress: Boolean = false

    private val editMinusRect = RectF()
    private val editPlusRect = RectF()
    private val editResetRect = RectF()
    private val editSaveRect = RectF()
    private val editExitRect = RectF()
    private val editBannerRect = RectF()
    private val editMacroBannerRect = RectF()
    private val editMacroRects = linkedMapOf(
        TouchLayoutManager.ID_BTN_PK to RectF(),
        TouchLayoutManager.ID_BTN_PB to RectF(),
        TouchLayoutManager.ID_BTN_KB to RectF(),
        TouchLayoutManager.ID_BTN_PKB to RectF(),
    )
    private val macroLabels = mapOf(
        TouchLayoutManager.ID_BTN_PK to "P+K",
        TouchLayoutManager.ID_BTN_PB to "P+B",
        TouchLayoutManager.ID_BTN_KB to "K+B",
        TouchLayoutManager.ID_BTN_PKB to "P+K+B",
    )

    private val gridPaint = Paint().apply {
        color = 0x283CEBFF
        strokeWidth = 2f
    }
    private val selPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = 0xFF3CEBFF.toInt()
        pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    }
    private val pillFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                scalingInProgress = true
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                findSpecById(selectedId)?.let { spec ->
                    spec.scale = TouchControlSpec.clamp(spec.scale * detector.scaleFactor, 0.55f, 1.75f)
                    invalidate()
                }
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                scalingInProgress = false
            }
        },
    )

    fun applySettings(settings: AppSettings) {
        globalOpacity = settings.globalOpacity
        globalScale = settings.globalScale
        userVisible = settings.touchMode != TouchControlMode.HIDDEN
        updateEffectiveVisibility()
    }

    fun setHardwareGamepadConnected(connected: Boolean, mode: TouchControlMode) {
        hardwareHidden = mode == TouchControlMode.AUTO && connected
        userVisible = mode != TouchControlMode.HIDDEN
        updateEffectiveVisibility()
    }

    fun isOverlayShowingControls(): Boolean =
        editMode || (userVisible && !hardwareHidden)

    fun reloadLayout() {
        specs = TouchLayoutManager.load(context)
        invalidate()
    }

    fun setEditMode(edit: Boolean) {
        if (editMode == edit) return
        clearGameplayInput()
        editMode = edit
        if (edit) {
            visibility = VISIBLE
        } else {
            updateEffectiveVisibility()
        }
        invalidate()
    }

    fun clearGameplayInput() {
        stickPointerId = -1
        stickDx = 0f
        stickDy = 0f
        pointerButtonIds.clear()
        pointerSlidePrimaryButtons.clear()
        if (nativeDispatchEnabled) {
            if (lastDispatchedMask != 0) {
                dispatchBitmaskDiff(0)
            }
            if (lastDispatchedAxisX != 0.toShort()) {
                NativeTouchGamepad.safeSetAxis(NativeTouchGamepad.AXIS_LEFTX, 0)
            }
            if (lastDispatchedAxisY != 0.toShort()) {
                NativeTouchGamepad.safeSetAxis(NativeTouchGamepad.AXIS_LEFTY, 0)
            }
        }
        lastDispatchedAxisX = 0
        lastDispatchedAxisY = 0
        lastDispatchedMask = 0
        invalidate()
    }

    private fun updateEffectiveVisibility() {
        if (!editMode && (!userVisible || hardwareHidden)) {
            clearGameplayInput()
            visibility = GONE
        } else {
            visibility = VISIBLE
        }
        invalidate()
    }

    private fun getBaseUnit(): Float = maxOf(1f, minOf(width, height).toFloat())

    private fun getControlRadiusX(spec: TouchControlSpec): Float {
        val unit = getBaseUnit()
        val scale = spec.scale * globalScale
        return when (spec.shape) {
            TouchControlSpec.SHAPE_STICK -> unit * 0.145f * scale
            TouchControlSpec.SHAPE_PILL -> when (spec.id) {
                TouchLayoutManager.ID_BTN_PKB -> unit * 0.088f * scale
                TouchLayoutManager.ID_BTN_PK,
                TouchLayoutManager.ID_BTN_PB,
                TouchLayoutManager.ID_BTN_KB -> unit * 0.076f * scale
                else -> unit * 0.072f * scale
            }
            else -> unit * 0.072f * scale
        }
    }

    private fun getControlRadiusY(spec: TouchControlSpec): Float {
        val unit = getBaseUnit()
        val scale = spec.scale * globalScale
        return when (spec.shape) {
            TouchControlSpec.SHAPE_STICK -> unit * 0.145f * scale
            TouchControlSpec.SHAPE_PILL -> unit * 0.045f * scale
            else -> unit * 0.072f * scale
        }
    }

    private fun getControlCenterX(spec: TouchControlSpec): Float = spec.normX * width

    private fun getControlCenterY(spec: TouchControlSpec): Float = spec.normY * height

    private fun findSpecById(id: String): TouchControlSpec? = specs.firstOrNull { it.id == id }

    private fun hitTestControl(x: Float, y: Float, slop: Float, onlyIds: Set<String>? = null): TouchControlSpec? {
        for (i in specs.indices.reversed()) {
            val spec = specs[i]
            if (!spec.visible && !editMode) continue
            if (onlyIds != null && !onlyIds.contains(spec.id)) continue
            val cx = getControlCenterX(spec)
            val cy = getControlCenterY(spec)
            val rx = getControlRadiusX(spec) * slop
            val ry = getControlRadiusY(spec) * slop
            if (spec.shape == TouchControlSpec.SHAPE_PILL) {
                if (abs(x - cx) <= rx && abs(y - cy) <= ry) return spec
            } else {
                val dx = (x - cx) / rx
                val dy = (y - cy) / ry
                if (dx * dx + dy * dy <= 1.0f) return spec
            }
        }
        return null
    }

    private fun isButtonActive(id: String): Boolean =
        pointerButtonIds.containsValue(id) ||
            pointerSlidePrimaryButtons.values.any { it.contains(id) }

    private fun syncNativeButtons() {
        var nextMask = 0
        for (spec in specs) {
            if (isButtonActive(spec.id)) {
                nextMask = nextMask or (controlBitmasks[spec.id] ?: 0)
            }
        }
        if (nativeDispatchEnabled && nextMask != lastDispatchedMask) {
            dispatchBitmaskDiff(nextMask)
        }
        lastDispatchedMask = nextMask
    }

    private fun dispatchBitmaskDiff(nextMask: Int) {
        val changed = nextMask xor lastDispatchedMask
        val buttons = intArrayOf(
            NativeTouchGamepad.BUTTON_SOUTH,
            NativeTouchGamepad.BUTTON_EAST,
            NativeTouchGamepad.BUTTON_WEST,
            NativeTouchGamepad.BUTTON_BACK,
            NativeTouchGamepad.BUTTON_START,
        )
        for (button in buttons) {
            val bit = 1 shl button
            if ((changed and bit) != 0) {
                NativeTouchGamepad.safeSetButton(button, (nextMask and bit) != 0)
            }
        }
    }

    private fun updateThumbstickFromTouch(stickSpec: TouchControlSpec, tx: Float, ty: Float) {
        val cx = getControlCenterX(stickSpec)
        val cy = getControlCenterY(stickSpec)
        val maxTravel = getControlRadiusX(stickSpec) * 0.72f

        var dx = tx - cx
        var dy = ty - cy
        val dist = hypot(dx, dy)
        if (dist > maxTravel && dist > 0.001f) {
            val clampScale = maxTravel / dist
            dx *= clampScale
            dy *= clampScale
        }
        stickDx = dx
        stickDy = dy

        val nx = if (maxTravel > 0.001f) dx / maxTravel else 0f
        val ny = if (maxTravel > 0.001f) dy / maxTravel else 0f
        val mag = hypot(nx, ny)

        var ax: Short = 0
        var ay: Short = 0
        if (mag > STICK_DEADZONE) {
            val rescaled = (mag - STICK_DEADZONE) / (1.0f - STICK_DEADZONE)
            val scale = minOf(1.0f, rescaled) / mag
            val sx = TouchControlSpec.clamp(nx * scale * 1.08f, -1.0f, 1.0f)
            val sy = TouchControlSpec.clamp(ny * scale * 1.08f, -1.0f, 1.0f)
            ax = toSignedAxis(sx)
            ay = toSignedAxis(sy)
        }
        if (nativeDispatchEnabled) {
            if (ax != lastDispatchedAxisX) {
                NativeTouchGamepad.safeSetAxis(NativeTouchGamepad.AXIS_LEFTX, ax)
                lastDispatchedAxisX = ax
            }
            if (ay != lastDispatchedAxisY) {
                NativeTouchGamepad.safeSetAxis(NativeTouchGamepad.AXIS_LEFTY, ay)
                lastDispatchedAxisY = ay
            }
        }
    }

    private fun resetThumbstickToNeutral() {
        stickPointerId = -1
        stickDx = 0f
        stickDy = 0f
        if (nativeDispatchEnabled) {
            if (lastDispatchedAxisX != 0.toShort()) {
                NativeTouchGamepad.safeSetAxis(NativeTouchGamepad.AXIS_LEFTX, 0)
            }
            if (lastDispatchedAxisY != 0.toShort()) {
                NativeTouchGamepad.safeSetAxis(NativeTouchGamepad.AXIS_LEFTY, 0)
            }
        }
        lastDispatchedAxisX = 0
        lastDispatchedAxisY = 0
    }

    private fun toSignedAxis(normalized: Float): Short =
        if (normalized >= 0f) {
            (normalized * 32767f).roundToInt().coerceAtMost(32767).toShort()
        } else {
            (normalized * 32768f).roundToInt().coerceAtLeast(-32768).toShort()
        }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateToolRects(w, h)
    }

    private fun updateToolRects(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val unit = minOf(w, h).toFloat()
        val topY = maxOf(8f, unit * 0.022f)

        val barH = maxOf(32f, unit * 0.088f)
        val btnGap = unit * 0.016f
        val wMinus = unit * 0.10f
        val wPlus = unit * 0.10f
        val wReset = unit * 0.15f
        val wSave = unit * 0.15f
        val wExit = unit * 0.14f
        val totalBarW = wMinus + wPlus + wReset + wSave + wExit + btnGap * 6f
        val barLeft = (w - totalBarW) * 0.5f
        editBannerRect.set(barLeft, topY, barLeft + totalBarW, topY + barH)

        var curX = barLeft + btnGap
        val btnTop = topY + barH * 0.14f
        val btnBot = topY + barH * 0.86f
        editMinusRect.set(curX, btnTop, curX + wMinus, btnBot)
        curX += wMinus + btnGap
        editPlusRect.set(curX, btnTop, curX + wPlus, btnBot)
        curX += wPlus + btnGap
        editResetRect.set(curX, btnTop, curX + wReset, btnBot)
        curX += wReset + btnGap
        editSaveRect.set(curX, btnTop, curX + wSave, btnBot)
        curX += wSave + btnGap
        editExitRect.set(curX, btnTop, curX + wExit, btnBot)

        // Second slim bar directly below for toggling per-macro HUD visibility (P+K, P+B, K+B, P+K+B).
        val macroBarTop = editBannerRect.bottom + maxOf(6f, unit * 0.012f)
        val macroBarH = maxOf(28f, unit * 0.068f)
        val macroChipW = unit * 0.135f
        val macroGap = unit * 0.014f
        val totalMacroW = macroChipW * editMacroRects.size + macroGap * (editMacroRects.size + 1)
        val macroLeft = (w - totalMacroW) * 0.5f
        editMacroBannerRect.set(macroLeft, macroBarTop, macroLeft + totalMacroW, macroBarTop + macroBarH)

        var mX = macroLeft + macroGap
        val mTop = macroBarTop + macroBarH * 0.14f
        val mBot = macroBarTop + macroBarH * 0.86f
        for (rect in editMacroRects.values) {
            rect.set(mX, mTop, mX + macroChipW, mBot)
            mX += macroChipW + macroGap
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (visibility != VISIBLE) return false
        updateToolRects(width, height)
        return if (editMode) handleEditTouch(event) else handleGameplayTouch(event)
    }

    private fun handleEditTouch(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val idx = event.actionIndex
        val x = event.getX(idx)
        val y = event.getY(idx)

        scaleDetector.onTouchEvent(event)

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                if (editMinusRect.contains(x, y)) {
                    adjustSelectedScale(-0.08f)
                    return true
                }
                if (editPlusRect.contains(x, y)) {
                    adjustSelectedScale(+0.08f)
                    return true
                }
                if (editResetRect.contains(x, y)) {
                    specs = TouchLayoutManager.resetDefaults(context)
                    selectedId = TouchLayoutManager.ID_BTN_P
                    invalidate()
                    return true
                }
                if (editSaveRect.contains(x, y)) {
                    TouchLayoutManager.save(context, specs)
                    overlayListener?.onEditModeSaved(specs)
                    setEditMode(false)
                    return true
                }
                if (editExitRect.contains(x, y)) {
                    TouchLayoutManager.save(context, specs)
                    overlayListener?.onEditModeExited()
                    setEditMode(false)
                    return true
                }
                for ((macroId, macroRect) in editMacroRects) {
                    if (macroRect.contains(x, y)) {
                        findSpecById(macroId)?.let { macroSpec ->
                            macroSpec.visible = !macroSpec.visible
                            selectedId = macroId
                            invalidate()
                        }
                        return true
                    }
                }
                hitTestControl(x, y, 1.35f)?.let { hit ->
                    selectedId = hit.id
                    dragPointerId = event.getPointerId(idx)
                    dragOffsetX = x - getControlCenterX(hit)
                    dragOffsetY = y - getControlCenterY(hit)
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!scalingInProgress && dragPointerId != -1 && width > 0 && height > 0) {
                    val pIdx = event.findPointerIndex(dragPointerId)
                    if (pIdx >= 0) {
                        findSpecById(selectedId)?.let { spec ->
                            val nx = (event.getX(pIdx) - dragOffsetX) / width
                            val ny = (event.getY(pIdx) - dragOffsetY) / height
                            spec.normX = TouchControlSpec.clamp(nx, 0.04f, 0.96f)
                            spec.normY = TouchControlSpec.clamp(ny, 0.06f, 0.94f)
                            invalidate()
                        }
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragPointerId = -1
                return true
            }
        }
        return true
    }

    private fun adjustSelectedScale(delta: Float) {
        findSpecById(selectedId)?.let { spec ->
            spec.scale = TouchControlSpec.clamp(spec.scale + delta, 0.55f, 1.75f)
            invalidate()
        }
    }

    private fun handleGameplayTouch(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val actionIndex = event.actionIndex
        val pointerId = event.getPointerId(actionIndex)

        return when (action) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.getX(actionIndex)
                val y = event.getY(actionIndex)

                val hit = hitTestControl(x, y, 1.28f)
                if (hit != null) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    if (hit.id == TouchLayoutManager.ID_STICK) {
                        if (stickPointerId == -1) {
                            stickPointerId = pointerId
                            updateThumbstickFromTouch(hit, x, y)
                            invalidate()
                        }
                    } else {
                        pointerButtonIds[pointerId] = hit.id
                        if (primaryIds.contains(hit.id)) {
                            pointerSlidePrimaryButtons[pointerId] = linkedSetOf(hit.id)
                        }
                        syncNativeButtons()
                        invalidate()
                    }
                    true
                } else {
                    // Do not claim touches that begin outside all visible virtual controls so
                    // SDLSurface underneath receives taps for ReXGlue ImGui system dialogs.
                    false
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val x = event.getX(actionIndex)
                val y = event.getY(actionIndex)

                val hit = hitTestControl(x, y, 1.28f)
                if (hit != null) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    if (hit.id == TouchLayoutManager.ID_STICK) {
                        if (stickPointerId == -1) {
                            stickPointerId = pointerId
                            updateThumbstickFromTouch(hit, x, y)
                            invalidate()
                        }
                    } else {
                        pointerButtonIds[pointerId] = hit.id
                        if (primaryIds.contains(hit.id)) {
                            pointerSlidePrimaryButtons[pointerId] = linkedSetOf(hit.id)
                        }
                        syncNativeButtons()
                        invalidate()
                    }
                    true
                } else {
                    // Keep the active multitouch stream alive if another virtual control
                    // (e.g., thumbstick or attack button) is currently held.
                    stickPointerId != -1 || pointerButtonIds.isNotEmpty()
                }
            }

            MotionEvent.ACTION_MOVE -> {
                var slideUpdated = false
                if (stickPointerId != -1) {
                    val stickIdx = event.findPointerIndex(stickPointerId)
                    val stickSpec = findSpecById(TouchLayoutManager.ID_STICK)
                    if (stickIdx >= 0 && stickSpec != null) {
                        updateThumbstickFromTouch(stickSpec, event.getX(stickIdx), event.getY(stickIdx))
                        invalidate()
                    } else if (stickIdx < 0) {
                        resetThumbstickToNeutral()
                        invalidate()
                    }
                }
                if (pointerSlidePrimaryButtons.isNotEmpty()) {
                    for (idx in 0 until event.pointerCount) {
                        val pId = event.getPointerId(idx)
                        if (pId == stickPointerId) continue
                        val chordSet = pointerSlidePrimaryButtons[pId] ?: continue
                        val slideHit = hitTestControl(event.getX(idx), event.getY(idx), 1.32f, primaryIds)
                        if (slideHit != null && chordSet.add(slideHit.id)) {
                            slideUpdated = true
                        }
                    }
                    if (slideUpdated) {
                        syncNativeButtons()
                        invalidate()
                    }
                }
                stickPointerId != -1 || pointerButtonIds.isNotEmpty()
            }

            MotionEvent.ACTION_POINTER_UP -> {
                var changed = false
                if (pointerId == stickPointerId) {
                    resetThumbstickToNeutral()
                    changed = true
                }
                val removedPrimary = pointerSlidePrimaryButtons.remove(pointerId) != null
                if (pointerButtonIds.remove(pointerId) != null || removedPrimary) {
                    syncNativeButtons()
                    changed = true
                }
                // Keep updating an active thumbstick from its own pointer index when another finger lifts.
                if (stickPointerId != -1) {
                    val stickIdx = event.findPointerIndex(stickPointerId)
                    val stickSpec = findSpecById(TouchLayoutManager.ID_STICK)
                    if (stickIdx >= 0 && stickSpec != null) {
                        updateThumbstickFromTouch(stickSpec, event.getX(stickIdx), event.getY(stickIdx))
                        changed = true
                    }
                }
                if (changed) invalidate()
                true
            }

            MotionEvent.ACTION_UP -> {
                var changed = false
                if (pointerId == stickPointerId) {
                    resetThumbstickToNeutral()
                    changed = true
                }
                val removedPrimary = pointerSlidePrimaryButtons.remove(pointerId) != null
                if (pointerButtonIds.remove(pointerId) != null || removedPrimary) {
                    syncNativeButtons()
                    changed = true
                }
                // ACTION_UP is the last remaining pointer in the gesture; clean up any stale state.
                if (event.pointerCount <= 1 && (stickPointerId != -1 || pointerButtonIds.isNotEmpty())) {
                    clearGameplayInput()
                    return true
                }
                if (changed) invalidate()
                changed
            }

            MotionEvent.ACTION_CANCEL -> {
                val wasTracked = stickPointerId != -1 || pointerButtonIds.isNotEmpty()
                clearGameplayInput()
                wasTracked
            }

            else -> stickPointerId != -1 || pointerButtonIds.isNotEmpty()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return

        if (editMode) {
            updateToolRects(width, height)
            drawEditGrid(canvas, width, height)
        }

        for (spec in specs) {
            if (!spec.visible && !editMode) continue
            val cx = getControlCenterX(spec)
            val cy = getControlCenterY(spec)
            val rx = getControlRadiusX(spec)
            val ry = getControlRadiusY(spec)
            val alpha = if (editMode) {
                if (spec.visible) maxOf(0.85f, spec.opacity) else 0.24f
            } else {
                TouchControlSpec.clamp(spec.opacity * globalOpacity, 0.12f, 1.0f)
            }

            if (spec.id == TouchLayoutManager.ID_STICK) {
                renderer.drawThumbstick(canvas, cx, cy, rx, stickDx, stickDy, stickPointerId != -1, alpha)
            } else {
                val pressed = !editMode && isButtonActive(spec.id)
                renderer.drawButton(canvas, spec, cx, cy, rx, ry, pressed, alpha)
            }

            if (editMode && spec.id == selectedId) {
                val pad = minOf(rx, ry) * 0.16f + 6f
                val box = RectF(cx - rx - pad, cy - ry - pad, cx + rx + pad, cy + ry + pad)
                canvas.drawRoundRect(box, 18f, 18f, selPaint)
            }
        }

        if (editMode) {
            drawEditToolbar(canvas)
        }
    }

    private fun drawEditGrid(canvas: Canvas, w: Int, h: Int) {
        canvas.drawColor(0x55040D22)
        val step = maxOf(48f, minOf(w, h) / 10f)
        var x = step
        while (x < w) {
            canvas.drawLine(x, 0f, x, h.toFloat(), gridPaint)
            x += step
        }
        var y = step
        while (y < h) {
            canvas.drawLine(0f, y, w.toFloat(), y, gridPaint)
            y += step
        }
        gridPaint.color = 0x4C3CEBFF
        canvas.drawLine(w * 0.5f, 0f, w * 0.5f, h.toFloat(), gridPaint)
        canvas.drawLine(0f, h * 0.5f, w.toFloat(), h * 0.5f, gridPaint)
        gridPaint.color = 0x283CEBFF
    }

    private fun drawEditToolbar(canvas: Canvas) {
        val rad = editBannerRect.height() * 0.42f
        pillFillPaint.style = Paint.Style.FILL
        pillFillPaint.shader = LinearGradient(
            0f, editBannerRect.top, 0f, editBannerRect.bottom,
            0xEE0D2354.toInt(), 0xEE06122E.toInt(), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(editBannerRect, rad, rad, pillFillPaint)
        pillFillPaint.shader = null

        pillStrokePaint.style = Paint.Style.STROKE
        pillStrokePaint.strokeWidth = 2.5f
        pillStrokePaint.color = 0xFF3CEBFF.toInt()
        canvas.drawRoundRect(editBannerRect, rad, rad, pillStrokePaint)

        val btnRad = editMinusRect.height() * 0.45f
        drawMiniPill(canvas, editMinusRect, "SIZE -", 0xDD15429E.toInt(), 0xFFB8E2FF.toInt(), btnRad)
        drawMiniPill(canvas, editPlusRect, "SIZE +", 0xDD15429E.toInt(), 0xFFB8E2FF.toInt(), btnRad)
        drawMiniPill(canvas, editResetRect, "RESET", 0xDD274685.toInt(), 0xFFD0E3FC.toInt(), btnRad)
        drawMiniPill(canvas, editSaveRect, "SAVE", 0xDD0E784B.toInt(), 0xFF7BFFBE.toInt(), btnRad)
        drawMiniPill(canvas, editExitRect, "EXIT", 0xDD96410A.toInt(), 0xFFFFD08A.toInt(), btnRad)

        val macroBarRad = editMacroBannerRect.height() * 0.42f
        pillFillPaint.style = Paint.Style.FILL
        pillFillPaint.shader = LinearGradient(
            0f, editMacroBannerRect.top, 0f, editMacroBannerRect.bottom,
            0xDD091B44.toInt(), 0xDD051029.toInt(), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(editMacroBannerRect, macroBarRad, macroBarRad, pillFillPaint)
        pillFillPaint.shader = null

        pillStrokePaint.style = Paint.Style.STROKE
        pillStrokePaint.strokeWidth = 2f
        pillStrokePaint.color = 0x993CEBFF.toInt()
        canvas.drawRoundRect(editMacroBannerRect, macroBarRad, macroBarRad, pillStrokePaint)

        for ((macroId, macroRect) in editMacroRects) {
            val isVisible = findSpecById(macroId)?.visible ?: true
            val chipRad = macroRect.height() * 0.45f
            val baseLabel = macroLabels[macroId] ?: macroId
            val chipLabel = if (isVisible) "$baseLabel ON" else "$baseLabel OFF"
            val fillCol = if (isVisible) 0xDD154A9E.toInt() else 0xBB1B253A.toInt()
            val strokeCol = if (isVisible) 0xFF56E0FF.toInt() else 0xFF6B7B99.toInt()
            drawMiniPill(canvas, macroRect, chipLabel, fillCol, strokeCol, chipRad)
        }
    }

    private fun drawMiniPill(
        canvas: Canvas,
        rect: RectF,
        text: String,
        fillColor: Int,
        strokeColor: Int,
        radius: Float,
    ) {
        pillFillPaint.style = Paint.Style.FILL
        pillFillPaint.color = fillColor
        canvas.drawRoundRect(rect, radius, radius, pillFillPaint)

        pillStrokePaint.style = Paint.Style.STROKE
        pillStrokePaint.strokeWidth = 2f
        pillStrokePaint.color = strokeColor
        canvas.drawRoundRect(rect, radius, radius, pillStrokePaint)

        pillTextPaint.color = 0xFFFFFFFF.toInt()
        pillTextPaint.textSize = rect.height() * 0.44f
        val fm = pillTextPaint.fontMetrics
        canvas.drawText(text, rect.centerX(), rect.centerY() - (fm.ascent + fm.descent) * 0.5f, pillTextPaint)
    }
}
