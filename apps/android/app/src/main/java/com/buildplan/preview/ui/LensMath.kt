package com.buildplan.preview.ui

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The rounded glass lens and a reference implementation of the shader's refraction in pane-local coordinates.
 *
 * The glass is a slab with a rounded rim. Seen through its flat middle, the house stands where it is; seen through the
 * rim, which curves down to the edge, it is refracted: a point of the glass at depth `x` from the edge (inside a band
 * `B` wide) shows the backdrop from a little further in, at `x + A·(1 − x/B)²`. At the very edge that is `A` inward,
 * and the shift fades to nothing at the band's inner side — so the backdrop near the edge is magnified and bent along
 * the rim, the way a thick pane bends what lies under its edge, and the middle stays clear.
 *
 * [STRENGTH] (`A/B`) stays under ½: the mapping then keeps its order (a point further in always shows something
 * further in), so the lens keeps the order of the sampled points.
 *
 * Coordinates are the glass's own pixels, its top-left at (0, 0). The shape is a rounded rectangle; the band is held
 * no wider than the corner radius ([band]), so inside the band every point has one nearest edge and one normal.
 */
object LensMath {
    /** How far in the edge samples, as a share of the band (A/B). Under ½: the lens never folds. */
    const val STRENGTH = 0.42f

    /** The extra shift of the red channel over green, and the blue channel's shortfall (the rim's colour fringe). */
    const val CHROMA = 0.12f

    /** The rim band actually used: [wanted], held within the corner radius and half the short side. */
    fun band(width: Float, height: Float, corner: Float, wanted: Float): Float =
        max(0f, minOf(wanted, corner, min(width, height) / 2f))

    /** The corner radius the shape can hold (a pill's ends are half its height). */
    fun corner(width: Float, height: Float, corner: Float): Float = max(0f, minOf(corner, width / 2f, height / 2f))

    /**
     * The signed distance from (x, y) to the edge of the rounded rectangle [width] × [height] with corner [corner]:
     * negative inside. [out] receives the outward unit normal of the nearest edge (x, y).
     */
    fun distance(x: Float, y: Float, width: Float, height: Float, corner: Float, out: FloatArray? = null): Float {
        val r = corner(width, height, corner)
        val hx = width / 2f
        val hy = height / 2f
        val px = x - hx
        val py = y - hy
        val qx = abs(px) - (hx - r)
        val qy = abs(py) - (hy - r)
        val sx = if (px < 0f) -1f else 1f
        val sy = if (py < 0f) -1f else 1f
        return if (qx > 0f && qy > 0f) {
            val len = sqrt(qx * qx + qy * qy)
            if (out != null) {
                out[0] = sx * qx / len
                out[1] = sy * qy / len
            }
            len - r
        } else {
            if (out != null) {
                if (qx >= qy) {
                    out[0] = sx; out[1] = 0f
                } else {
                    out[0] = 0f; out[1] = sy
                }
            }
            max(qx, qy) - r
        }
    }

    /** Where a point at depth [x] from the edge looks into the backdrop: further in, by the rim's refraction. */
    fun sampleDepth(x: Float, band: Float, strength: Float = STRENGTH): Float {
        if (band <= 0f || x >= band) return x
        if (x <= 0f) return x + strength * band
        val k = 1f - x / band
        return x + strength * band * k * k
    }

    /**
     * The backdrop point a glass point (x, y) shows, in the glass's pixels: moved inward along its edge's normal by the
     * rim's refraction ([sampleDepth]); unchanged in the clear middle. [out] receives (x, y) of the backdrop point.
     */
    fun refract(x: Float, y: Float, width: Float, height: Float, corner: Float, band: Float, out: FloatArray, strength: Float = STRENGTH) {
        val n = FloatArray(2)
        val depth = -distance(x, y, width, height, corner, n)
        val shift = sampleDepth(depth, band, strength) - depth
        out[0] = x - n[0] * shift
        out[1] = y - n[1] * shift
    }
}
