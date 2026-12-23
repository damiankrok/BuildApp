package com.buildplan.preview.ui.edit

import androidx.annotation.ArrayRes
import androidx.compose.ui.graphics.Color
import com.buildplan.preview.R
import com.buildplan.preview.edit.EditParam
import com.buildplan.preview.edit.EditSheet
import com.buildplan.preview.scene.ModelScene
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A few colours that belong on a house, and their names. [names] is a string array in the same order. */
internal enum class ColourShelf(@ArrayRes val names: Int, vararg val colours: Int) {
    FACADE(R.array.house_edit_facade_names, 0xF4F2EC, 0xEFE6D2, 0xDCCBA8, 0xD3D3CF, 0xA3A5A4, 0x6E7174, 0x383E42, 0xA5563C, 0x8A8B6C, 0xB9C9D1),
    ROOF(R.array.house_edit_roof_names, 0x383E42, 0x1F2123, 0x5A5F63, 0x4E3629, 0x9B4A33, 0x5E2A28, 0xA5A8A6, 0x38503F),
    WOOD(R.array.house_edit_wood_names, 0xD9B27C, 0xC08B4F, 0xA97B4B, 0x8C5A32, 0x5D4130, 0x9A938A, 0x33291F),
}

internal object EditColours {
    fun parse(text: String?): Int? = text?.removePrefix("#")?.takeIf { it.length == 6 }?.toIntOrNull(16)
    fun hex(rgb: Int): String = String.format(Locale.ROOT, "#%06x", rgb and 0xffffff)
    fun of(rgb: Int): Color = Color(0xff000000.toInt() or (rgb and 0xffffff))

    /** Which colours come first: a deck and a frame of timber want wood, a roof what roofs are. */
    fun shelf(sheet: EditSheet, p: EditParam): ColourShelf {
        val finish = sheet.params.firstOrNull { it.key == "finish" }?.word.orEmpty()
        return when {
            p.key == "frameColour" -> ColourShelf.ROOF
            finish.startsWith("TIMBER") || finish == "DECK_BOARDS" || sheet.kind == "TIMBER_FRAME" -> ColourShelf.WOOD
            sheet.kind in ROOFS || finish.startsWith("TILE") || finish in SHEETS -> ColourShelf.ROOF
            else -> ColourShelf.FACADE
        }
    }

    /** The colours this house already has, the most used first, none of them twice to the eye. Glass is not a paint. */
    fun ofHouse(scene: ModelScene, most: Int = 6): List<Int> {
        val used = HashMap<Int, Int>()
        for (o in scene.objects) for (part in o.parts) {
            val m = part.materialId?.let { scene.materials[it] } ?: continue
            if (m.opacity != null && m.opacity < 1.0) continue
            val rgb = parse(m.color) ?: continue
            used[rgb] = (used[rgb] ?: 0) + part.count
        }
        val out = ArrayList<Int>()
        for ((rgb, _) in used.entries.sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })) {
            if (out.none { distance(it, rgb) < ALIKE }) out += rgb
            if (out.size == most) break
        }
        return out
    }

    /** The shelf's name nearest to a colour, for whoever hears it: the shelf and the place on it. */
    fun nearest(rgb: Int): Pair<ColourShelf, Int> = ColourShelf.entries.flatMap { s -> s.colours.indices.map { s to it } }
        .minBy { (s, i) -> distance(s.colours[i], rgb) }

    fun distance(a: Int, b: Int): Int = abs((a shr 16 and 255) - (b shr 16 and 255)) + abs((a shr 8 and 255) - (b shr 8 and 255)) + abs((a and 255) - (b and 255))

    /** Hue 0…360, saturation and brightness 0…1. */
    fun hsv(rgb: Int): FloatArray {
        val r = (rgb shr 16 and 255) / 255f
        val g = (rgb shr 8 and 255) / 255f
        val b = (rgb and 255) / 255f
        val top = max(r, max(g, b))
        val d = top - min(r, min(g, b))
        val hue = when {
            d == 0f -> 0f
            top == r -> 60 * (((g - b) / d).mod(6f))
            top == g -> 60 * ((b - r) / d + 2)
            else -> 60 * ((r - g) / d + 4)
        }
        return floatArrayOf(hue, if (top == 0f) 0f else d / top, top)
    }

    fun rgb(hue: Float, saturation: Float, value: Float): Int {
        fun channel(n: Int): Int {
            val k = (n + hue / 60f).mod(6f)
            return ((value - value * saturation * max(0f, min(min(k, 4 - k), 1f))) * 255).roundToInt().coerceIn(0, 255)
        }
        return channel(5) shl 16 or (channel(3) shl 8) or channel(1)
    }

    private const val ALIKE = 18
    private val ROOFS = setOf("ROOF", "ROOF_PLANE", "DORMER", "CHIMNEY", "ROOFLIGHT")
    private val SHEETS = setOf("STANDING_SEAM", "MEMBRANE", "METAL")
}
