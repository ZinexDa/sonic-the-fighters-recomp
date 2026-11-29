package com.stfxbla.app.input

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Loads, saves, and resets the user's fighting-game touch layout in `<filesDir>/touch_layout.json`.
 */
object TouchLayoutManager {

    const val ID_STICK = "stick"
    const val ID_BTN_P = "btn_p"
    const val ID_BTN_K = "btn_k"
    const val ID_BTN_B = "btn_b"
    const val ID_BTN_PK = "btn_pk"
    const val ID_BTN_PB = "btn_pb"
    const val ID_BTN_KB = "btn_kb"
    const val ID_BTN_PKB = "btn_pkb"
    const val ID_BTN_BACK = "btn_back"
    const val ID_BTN_START = "btn_start"

    val MACRO_IDS = listOf(ID_BTN_PK, ID_BTN_PB, ID_BTN_KB, ID_BTN_PKB)

    private const val LAYOUT_FILENAME = "touch_layout.json"

    fun createDefaults(): MutableList<TouchControlSpec> = mutableListOf(
        TouchControlSpec(ID_STICK, 0.145f, 0.70f, 1.00f, 1.00f, true, TouchControlSpec.SHAPE_STICK),
        TouchControlSpec(ID_BTN_P, 0.735f, 0.675f, 1.00f, 1.00f, true, TouchControlSpec.SHAPE_CIRCLE),
        TouchControlSpec(ID_BTN_K, 0.835f, 0.785f, 1.00f, 1.00f, true, TouchControlSpec.SHAPE_CIRCLE),
        TouchControlSpec(ID_BTN_B, 0.915f, 0.605f, 1.00f, 1.00f, true, TouchControlSpec.SHAPE_CIRCLE),
        TouchControlSpec(ID_BTN_PK, 0.740f, 0.455f, 0.90f, 1.00f, true, TouchControlSpec.SHAPE_PILL),
        TouchControlSpec(ID_BTN_PB, 0.765f, 0.320f, 0.90f, 1.00f, true, TouchControlSpec.SHAPE_PILL),
        TouchControlSpec(ID_BTN_KB, 0.895f, 0.265f, 0.90f, 1.00f, true, TouchControlSpec.SHAPE_PILL),
        TouchControlSpec(ID_BTN_PKB, 0.905f, 0.405f, 0.90f, 1.00f, true, TouchControlSpec.SHAPE_PILL),
        TouchControlSpec(ID_BTN_BACK, 0.395f, 0.085f, 0.85f, 0.92f, true, TouchControlSpec.SHAPE_PILL),
        TouchControlSpec(ID_BTN_START, 0.605f, 0.085f, 0.85f, 0.92f, true, TouchControlSpec.SHAPE_PILL),
    )

    fun load(context: Context): MutableList<TouchControlSpec> {
        val defaults = createDefaults()
        val file = File(context.filesDir, LAYOUT_FILENAME)
        if (!file.isFile) return defaults

        return runCatching {
            val array = JSONArray(file.readText(StandardCharsets.UTF_8))
            val merged = linkedMapOf<String, TouchControlSpec>()
            defaults.forEach { merged[it.id] = it }
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val spec = TouchControlSpec.fromJson(obj)
                if (spec.id.isNotEmpty()) {
                    merged[spec.id] = spec
                }
            }
            merged.values.toMutableList()
        }.getOrElse { defaults }
    }

    fun save(context: Context, specs: List<TouchControlSpec>) {
        val file = File(context.filesDir, LAYOUT_FILENAME)
        runCatching {
            val array = JSONArray().apply {
                specs.forEach { put(it.toJson()) }
            }
            file.writeText(array.toString(2), StandardCharsets.UTF_8)
        }
    }

    fun resetDefaults(context: Context): MutableList<TouchControlSpec> =
        createDefaults().also { save(context, it) }
}
