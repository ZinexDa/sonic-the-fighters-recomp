package com.stfxbla.app.input

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Extensible Canvas renderer for the analog thumbstick and fighting-game buttons.
 * Automatically prefers drop-in PNG drawables from `res/drawable-nodpi/` when present
 * (`touch_btn_p`, `touch_btn_k`, `touch_btn_b`, `touch_btn_pk`, `touch_btn_pb`,
 * `touch_btn_kb`, `touch_btn_pkb`, `touch_btn_start`, `touch_btn_back`) and falls back
 * to crisp glossy Y2K SEGA vector icons.
 */
class ControlIconRenderer(context: Context) {

    private data class ButtonTheme(
        val label: String,
        val subLabel: String?,
        val topColor: Int,
        val bottomColor: Int,
        val rimColor: Int,
        val glowColor: Int,
        val overrideDrawableName: String,
    )

    private val pngOverrides = mutableMapOf<String, Drawable>()
    private val themes = mapOf(
        TouchLayoutManager.ID_BTN_P to ButtonTheme(
            "P", "X", 0xFF2882FF.toInt(), 0xFF0A2E80.toInt(), 0xFFB8E2FF.toInt(), 0xFF3CEBFF.toInt(), "touch_btn_p"
        ),
        TouchLayoutManager.ID_BTN_K to ButtonTheme(
            "K", "A", 0xFF25C86A.toInt(), 0xFF0B5C30.toInt(), 0xFFBDF7D4.toInt(), 0xFF56FF9F.toInt(), "touch_btn_k"
        ),
        TouchLayoutManager.ID_BTN_B to ButtonTheme(
            "B", "B", 0xFFFF4D5A.toInt(), 0xFF8C1420.toInt(), 0xFFFFCBD0.toInt(), 0xFFFF7A85.toInt(), "touch_btn_b"
        ),
        TouchLayoutManager.ID_BTN_PK to ButtonTheme(
            "P+K", null, 0xFF23B8FF.toInt(), 0xFF0D448F.toInt(), 0xFFB4F0FF.toInt(), 0xFF3CEBFF.toInt(), "touch_btn_pk"
        ),
        TouchLayoutManager.ID_BTN_PB to ButtonTheme(
            "P+B", null, 0xFFD24DFF.toInt(), 0xFF6B129E.toInt(), 0xFFF4C4FF.toInt(), 0xFFE575FF.toInt(), "touch_btn_pb"
        ),
        TouchLayoutManager.ID_BTN_KB to ButtonTheme(
            "K+B", null, 0xFF20D8C8.toInt(), 0xFF0A6B6E.toInt(), 0xFFB8FFF6.toInt(), 0xFF56FFE8.toInt(), "touch_btn_kb"
        ),
        TouchLayoutManager.ID_BTN_PKB to ButtonTheme(
            "P+K+B", null, 0xFFFFAF29.toInt(), 0xFFB84300.toInt(), 0xFFFFE5AF.toInt(), 0xFFFFCE54.toInt(), "touch_btn_pkb"
        ),
        TouchLayoutManager.ID_BTN_START to ButtonTheme(
            "START", null, 0xFF244385.toInt(), 0xFF0B183A.toInt(), 0xFFC7DAF7.toInt(), 0xFF5CC8FF.toInt(), "touch_btn_start"
        ),
        TouchLayoutManager.ID_BTN_BACK to ButtonTheme(
            "BACK", null, 0xFF244385.toInt(), 0xFF0B183A.toInt(), 0xFFC7DAF7.toInt(), 0xFF5CC8FF.toInt(), "touch_btn_back"
        ),
    )

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
        setShadowLayer(4f, 0f, 2f, 0xB0000000.toInt())
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val workRect = RectF()
    private val glossRect = RectF()
    private val drawableBounds = Rect()

    init {
        preloadOverrides(context)
    }

    @SuppressLint("DiscouragedApi")
    fun preloadOverrides(context: Context) {
        pngOverrides.clear()
        val res = context.resources
        val pkg = context.packageName
        for ((id, theme) in themes) {
            val resId = res.getIdentifier(theme.overrideDrawableName, "drawable", pkg)
            if (resId != 0) {
                ContextCompat.getDrawable(context, resId)?.mutate()?.let { drawable ->
                    pngOverrides[id] = drawable
                }
            }
        }
    }

    fun drawThumbstick(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        baseRadius: Float,
        nubOffsetX: Float,
        nubOffsetY: Float,
        active: Boolean,
        alpha: Float,
    ) {
        val alphaInt = clampAlpha(alpha)
        if (alphaInt <= 0) return

        if (active) {
            glowPaint.style = Paint.Style.STROKE
            glowPaint.strokeWidth = maxOf(4f, baseRadius * 0.09f)
            glowPaint.color = withAlpha(0xFF3CEBFF.toInt(), (alphaInt * 0.55f).roundToInt())
            canvas.drawCircle(cx, cy, baseRadius * 1.03f, glowPaint)
        }

        fillPaint.style = Paint.Style.FILL
        fillPaint.shader = RadialGradient(
            cx, cy - baseRadius * 0.15f, baseRadius,
            intArrayOf(
                withAlpha(0xCC112A5C.toInt(), alphaInt),
                withAlpha(0xAA07132E.toInt(), alphaInt),
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, baseRadius, fillPaint)
        fillPaint.shader = null

        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = maxOf(2.5f, baseRadius * 0.045f)
        strokePaint.color = withAlpha((if (active) 0xFF7BEFFF else 0xFFC5DCFA).toInt(), alphaInt)
        canvas.drawCircle(cx, cy, baseRadius, strokePaint)

        strokePaint.strokeWidth = maxOf(1.5f, baseRadius * 0.02f)
        strokePaint.color = withAlpha(0x663CEBFF, alphaInt)
        canvas.drawCircle(cx, cy, baseRadius * 0.68f, strokePaint)
        for (i in 0 until 8) {
            val rad = i * (Math.PI / 4.0)
            val cosR = cos(rad).toFloat()
            val sinR = sin(rad).toFloat()
            canvas.drawLine(
                cx + cosR * baseRadius * 0.80f,
                cy + sinR * baseRadius * 0.80f,
                cx + cosR * baseRadius * 0.92f,
                cy + sinR * baseRadius * 0.92f,
                strokePaint,
            )
        }

        val nubX = cx + nubOffsetX
        val nubY = cy + nubOffsetY
        val nubR = baseRadius * 0.42f

        if (active) {
            strokePaint.strokeWidth = maxOf(2f, baseRadius * 0.03f)
            strokePaint.color = withAlpha(0xAA3CEBFF.toInt(), alphaInt)
            canvas.drawLine(cx, cy, nubX, nubY, strokePaint)
        }

        glowPaint.style = Paint.Style.FILL
        glowPaint.shader = null
        glowPaint.color = withAlpha(0x88000000.toInt(), alphaInt)
        canvas.drawCircle(nubX, nubY + nubR * 0.12f, nubR * 1.04f, glowPaint)

        fillPaint.shader = LinearGradient(
            nubX, nubY - nubR, nubX, nubY + nubR,
            intArrayOf(
                withAlpha((if (active) 0xFF66D9FF else 0xFF3E8CFF).toInt(), alphaInt),
                withAlpha((if (active) 0xFF1766D8 else 0xFF0E327A).toInt(), alphaInt),
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(nubX, nubY, nubR, fillPaint)
        fillPaint.shader = null

        glossRect.set(
            nubX - nubR * 0.72f,
            nubY - nubR * 0.86f,
            nubX + nubR * 0.72f,
            nubY + nubR * 0.05f,
        )
        highlightPaint.shader = LinearGradient(
            0f, glossRect.top, 0f, glossRect.bottom,
            withAlpha(0x99FFFFFF.toInt(), alphaInt),
            withAlpha(0x0DFFFFFF, alphaInt),
            Shader.TileMode.CLAMP,
        )
        canvas.drawOval(glossRect, highlightPaint)
        highlightPaint.shader = null

        strokePaint.strokeWidth = maxOf(2f, nubR * 0.09f)
        strokePaint.color = withAlpha(0xFFEAF5FF.toInt(), alphaInt)
        canvas.drawCircle(nubX, nubY, nubR, strokePaint)
    }

    fun drawButton(
        canvas: Canvas,
        spec: TouchControlSpec,
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        pressed: Boolean,
        effectiveAlpha: Float,
    ) {
        val alphaInt = clampAlpha(effectiveAlpha)
        if (alphaInt <= 0) return

        val scaleMul = if (pressed) 0.93f else 1.0f
        val drawHW = halfW * scaleMul
        val drawHH = halfH * scaleMul
        workRect.set(cx - drawHW, cy - drawHH, cx + drawHW, cy + drawHH)
        val isCircle = spec.shape == TouchControlSpec.SHAPE_CIRCLE
        val cornerRadius = if (isCircle) drawHH else drawHH * 0.56f

        val theme = themes[spec.id] ?: ButtonTheme(
            label = spec.id.uppercase(),
            subLabel = null,
            topColor = 0xFF2876E8.toInt(),
            bottomColor = 0xFF0B2C78.toInt(),
            rimColor = 0xFFC5DCFA.toInt(),
            glowColor = 0xFF3CEBFF.toInt(),
            overrideDrawableName = "touch_${spec.id}",
        )

        pngOverrides[spec.id]?.let { overrideDrawable ->
            if (pressed) {
                glowPaint.style = Paint.Style.STROKE
                glowPaint.strokeWidth = maxOf(4f, drawHH * 0.14f)
                glowPaint.color = withAlpha(theme.glowColor, (alphaInt * 0.75f).roundToInt())
                canvas.drawRoundRect(workRect, cornerRadius, cornerRadius, glowPaint)
            }
            drawableBounds.set(
                workRect.left.roundToInt(),
                workRect.top.roundToInt(),
                workRect.right.roundToInt(),
                workRect.bottom.roundToInt(),
            )
            overrideDrawable.bounds = drawableBounds
            overrideDrawable.alpha = alphaInt
            overrideDrawable.draw(canvas)
            return
        }

        if (pressed) {
            glowPaint.style = Paint.Style.STROKE
            glowPaint.strokeWidth = maxOf(5f, drawHH * 0.16f)
            glowPaint.color = withAlpha(theme.glowColor, (alphaInt * 0.72f).roundToInt())
            canvas.drawRoundRect(workRect, cornerRadius, cornerRadius, glowPaint)
        }

        glowPaint.style = Paint.Style.FILL
        glowPaint.color = withAlpha(0x70000000, alphaInt)
        canvas.save()
        canvas.translate(0f, maxOf(2f, drawHH * 0.08f))
        canvas.drawRoundRect(workRect, cornerRadius, cornerRadius, glowPaint)
        canvas.restore()

        fillPaint.style = Paint.Style.FILL
        fillPaint.shader = LinearGradient(
            0f, workRect.top, 0f, workRect.bottom,
            intArrayOf(withAlpha(theme.topColor, alphaInt), withAlpha(theme.bottomColor, alphaInt)),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(workRect, cornerRadius, cornerRadius, fillPaint)
        fillPaint.shader = null

        val insetX = drawHW * 0.14f
        val insetY = drawHH * 0.10f
        glossRect.set(
            workRect.left + insetX,
            workRect.top + insetY,
            workRect.right - insetX,
            cy + drawHH * 0.02f,
        )
        highlightPaint.shader = LinearGradient(
            0f, glossRect.top, 0f, glossRect.bottom,
            withAlpha((if (pressed) 0xBBFFFFFF else 0x8CFFFFFF).toInt(), alphaInt),
            withAlpha(0x0CFFFFFF, alphaInt),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(glossRect, cornerRadius * 0.75f, cornerRadius * 0.75f, highlightPaint)
        highlightPaint.shader = null

        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = maxOf(2.2f, drawHH * 0.075f)
        strokePaint.color = withAlpha(if (pressed) Color.WHITE else theme.rimColor, alphaInt)
        canvas.drawRoundRect(workRect, cornerRadius, cornerRadius, strokePaint)

        val hasSub = !theme.subLabel.isNullOrEmpty()
        val mainSize = when {
            isCircle -> drawHH * if (hasSub) 0.78f else 0.88f
            theme.label.length >= 5 -> drawHH * 0.54f
            else -> drawHH * 0.62f
        }
        textPaint.textSize = mainSize
        textPaint.color = withAlpha(Color.WHITE, alphaInt)
        val fm = textPaint.fontMetrics
        val baseOffset = -(fm.ascent + fm.descent) * 0.5f
        val labelY = if (hasSub) cy - drawHH * 0.12f + baseOffset else cy + baseOffset
        canvas.drawText(theme.label, cx, labelY, textPaint)

        if (hasSub) {
            subTextPaint.textSize = drawHH * 0.34f
            subTextPaint.color = withAlpha(0xFFDCEFFF.toInt(), (alphaInt * 0.88f).roundToInt())
            canvas.drawText(theme.subLabel!!, cx, cy + drawHH * 0.56f, subTextPaint)
        }
    }

    private fun clampAlpha(alpha: Float): Int =
        (alpha * 255f).roundToInt().coerceIn(0, 255)

    private fun withAlpha(argb: Int, alpha: Int): Int {
        val a = (((argb ushr 24) and 0xFF) * alpha) / 255
        return (a shl 24) or (argb and 0x00FFFFFF)
    }
}
