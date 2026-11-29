package com.stfxbla.app.input

import org.json.JSONObject

/**
 * Serializable touch control geometry & visibility model persisted in `<filesDir>/touch_layout.json`.
 */
data class TouchControlSpec(
    val id: String,
    var normX: Float,
    var normY: Float,
    var scale: Float = 1.0f,
    var opacity: Float = 1.0f,
    var visible: Boolean = true,
    var shape: String = SHAPE_CIRCLE,
) {
    init {
        normX = clamp(normX, 0.03f, 0.97f)
        normY = clamp(normY, 0.04f, 0.96f)
        scale = clamp(scale, 0.50f, 2.00f)
        opacity = clamp(opacity, 0.15f, 1.00f)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("normX", normX.toDouble())
        put("normY", normY.toDouble())
        put("scale", scale.toDouble())
        put("opacity", opacity.toDouble())
        put("visible", visible)
        put("shape", shape)
    }

    companion object {
        const val SHAPE_STICK = "stick"
        const val SHAPE_CIRCLE = "circle"
        const val SHAPE_PILL = "pill"

        fun fromJson(obj: JSONObject): TouchControlSpec =
            TouchControlSpec(
                id = obj.getString("id"),
                normX = obj.optDouble("normX", 0.5).toFloat(),
                normY = obj.optDouble("normY", 0.5).toFloat(),
                scale = obj.optDouble("scale", 1.0).toFloat(),
                opacity = obj.optDouble("opacity", 1.0).toFloat(),
                visible = obj.optBoolean("visible", true),
                shape = obj.optString("shape", SHAPE_CIRCLE),
            )

        fun clamp(v: Float, min: Float, max: Float): Float =
            if (v.isNaN()) min else v.coerceIn(min, max)
    }
}
