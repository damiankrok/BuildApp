package com.buildplan.preview.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * K1.8: the liquid glass's tint, chosen per pane by what lies under it — pure arithmetic, so the guarantee is a test.
 *
 * Layers under the words, bottom to top: the frosted copy of the house ([Frost]: no channel above [Frost.CAP]), the
 * milk ([Palette.GlassMilk]), the graphite tint ([Palette.GlassFrost]'s colour at the alpha chosen here). The liquid
 * glass has no grain and no inner light over its middle (K1.7 had both; with them the card's muted words over the
 * palest house fell to 3.7:1 — the K1.7 test counted neither). Its light is on the rim only, where no words stand.
 *
 * The adaptive part: a pane over a dark part of the house needs less tint to keep its words readable than a pane over
 * a white wall, so it is clearer. [tintAlpha] is the least alpha (never under [FLOOR_ALPHA], never over
 * [Palette.GlassFrost]'s own) at which, over a grey as bright as the brightest channel under the pane — the palest
 * pixel that brightness allows — ink keeps [INK_CONTRAST] and muted ink [MUTED_CONTRAST]. A pane over the palest
 * house is exactly the K1.7 card's tint.
 */
object GlassRecipe {
    /** The clearest the glass gets: below this the pane stops reading as a pane. */
    const val FLOOR_ALPHA = 0.2f

    /** The contrast the glass keeps under its words (a little above the WCAG thresholds: tints are quantised to bytes). */
    const val INK_CONTRAST = 7.05
    const val MUTED_CONTRAST = 4.55

    /** The densest tint: the K1.7 card's, which keeps both contrasts over the palest frosted pixel. */
    val maxAlpha: Float get() = Palette.GlassFrost.alpha

    private val table: FloatArray by lazy { FloatArray(256) { solve(it) } }

    /** The tint's alpha over a pane whose brightest frosted channel under it is [maxUnder] (0–255). */
    fun tintAlpha(maxUnder: Int): Float = table[maxUnder.coerceIn(0, 255)]

    /** The tint itself. */
    fun tint(maxUnder: Int): Color = Palette.GlassFrost.copy(alpha = tintAlpha(maxUnder))

    /** The pane's colour under the words over a frosted grey [under] with the tint at [alpha] (linear 0–1 sRGB). */
    fun paneOver(under: Int, alpha: Float): DoubleArray {
        val g = under.coerceIn(0, 255) / 255.0
        val milk = Palette.GlassMilk.alpha.toDouble()
        val milked = g + milk * (1 - g)
        val t = Palette.GlassFrost
        val a = alpha.toDouble()
        return doubleArrayOf(t.red * a + milked * (1 - a), t.green * a + milked * (1 - a), t.blue * a + milked * (1 - a))
    }

    fun contrast(text: Color, under: Int, alpha: Float): Double {
        val p = paneOver(under, alpha)
        return ratio(luminance(text.red.toDouble(), text.green.toDouble(), text.blue.toDouble()), luminance(p[0], p[1], p[2]))
    }

    private fun passes(under: Int, alpha: Float) =
        contrast(Palette.Ink, under, alpha) >= INK_CONTRAST && contrast(Palette.InkMutedOnGlass, under, alpha) >= MUTED_CONTRAST

    private fun solve(under: Int): Float {
        if (passes(under, FLOOR_ALPHA)) return FLOOR_ALPHA
        var lo = FLOOR_ALPHA
        var hi = 1f
        repeat(24) {
            val mid = (lo + hi) / 2f
            if (passes(under, mid)) hi = mid else lo = mid
        }
        // the least alpha that passes; over the palest frosted pixel it is at most the K1.7 card's tint (GlassRecipeTest)
        return hi
    }

    private fun linear(c: Double): Double = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    private fun luminance(r: Double, g: Double, b: Double) = 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)

    private fun ratio(a: Double, b: Double) = (max(a, b) + 0.05) / (min(a, b) + 0.05)
}
