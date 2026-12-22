package com.buildplan.preview.presentation

import kotlin.math.max

/**
 * How stone breaks, shared by the island and the massifs: clefts and buttresses that run down the face, beds that
 * stick out at uneven heights over cut-back undersides, and blocks that have come away. All in metres of rock; the
 * callers scale their own size to it. Added to a signed distance, so a positive answer takes stone away.
 */
internal object RockForm {
    /** The large forms: clefts, buttresses and beds. [y] is the height, growing upwards. */
    fun relief(x: Float, y: Float, z: Float, cell: FloatArray): Float {
        // The clefts wander: the space is bent before they are cut.
        val bx = x + 2.6f * WorldNoise.value(x * 0.075f + 3.1f, y * 0.06f, z * 0.075f)
        val bz = z + 2.6f * WorldNoise.value(x * 0.075f + 9.7f, y * 0.06f + 4f, z * 0.075f + 2f)
        val swell = WorldNoise.value(bx * 0.105f, y * 0.028f, bz * 0.105f)
        val cleft = WorldNoise.ridge(bx * 0.125f + 7f, y * 0.022f + 1f, bz * 0.125f + 5f)
        val rib = WorldNoise.ridge(bx * 0.30f + 1f, y * 0.026f, bz * 0.30f + 8f)
        // Great prisms, twice as tall as wide, each split off along flat faces of its own slant.
        WorldNoise.cells(bx * 0.15f + 5f, y * 0.062f + 2f, bz * 0.15f, cell)
        val split = cell[1] - cell[0]
        var d = -0.7f * swell + 2.3f * (cell[2] - 0.5f) + 3.4f * cell[3]
        if (split < 0.10f) d += 1.1f * (1f - split / 0.10f)
        val c = max(0f, (cleft - 0.72f) / 0.28f)
        d += 2.2f * c * c
        val r = max(0f, (rib - 0.6f) / 0.4f)
        d += 0.8f * r * r
        // Beds: each sticks out at its foot and is cut back beneath. Their heights drift from face to face, and
        // half of the faces have none.
        val tilt = 0.045f * x - 0.03f * z
        val bed = (y + tilt) / 4.3f + 0.95f * WorldNoise.value(x * 0.055f, 2f, z * 0.055f) + 0.35f * WorldNoise.value(x * 0.16f, 4f, z * 0.16f)
        val t = bed - kotlin.math.floor(bed)
        val here = ramp(-0.25f, 0.45f, WorldNoise.value(x * 0.09f + 5f, y * 0.05f, z * 0.09f + 1f))
        d += here * 0.95f * (if (t < 0.16f) 0.5f - t / 0.16f else (t - 0.16f) / 0.84f - 0.5f)
        return d
    }

    /** The broken surface: blocks of two sizes, each standing out or missing, with gaps between them. */
    fun blocks(x: Float, y: Float, z: Float, cell: FloatArray): Float {
        val wx = x + 0.5f * WorldNoise.value(x * 0.5f, y * 0.4f, z * 0.5f)
        WorldNoise.cells(wx * 0.36f, y * 0.19f, z * 0.36f + 3f, cell)
        // Every block has its own slanting face, so the wall is chiselled rather than swollen.
        var d = 0.85f * (cell[2] - 0.5f) + 1.35f * cell[3]
        val gap = cell[1] - cell[0]
        if (gap < 0.09f) d += 0.45f * (1f - gap / 0.09f)
        WorldNoise.cells(x * 0.72f + 11f, y * 0.46f + 4f, wx * 0.2f + z * 0.72f, cell)
        d += 0.30f * (cell[2] - 0.5f) + 0.55f * cell[3]
        return d + 0.10f * WorldNoise.value(x * 1.7f, y * 1.7f, z * 1.7f)
    }

    // Linear albedo. A pale, cool limestone: weathered faces almost white, fresh breaks warm grey, damp hollows blue-black.
    private val PALE = floatArrayOf(0.50f, 0.49f, 0.46f)
    private val WARM = floatArrayOf(0.34f, 0.305f, 0.255f)
    private val COLD = floatArrayOf(0.20f, 0.215f, 0.235f)
    private val DAMP = floatArrayOf(0.075f, 0.09f, 0.115f)
    private val MOSS = floatArrayOf(0.085f, 0.145f, 0.035f)
    private val MOSS_DRY = floatArrayOf(0.17f, 0.185f, 0.055f)

    /**
     * The stone's colour at a point into [out]: tinted by its bed, pale on what stands out ([out] of the rock, −1..1),
     * dark and damp in the hollows, green where moss holds ([green], 0..1).
     */
    fun colour(x: Float, y: Float, z: Float, proud: Float, light: Float, green: Float, out: FloatArray) {
        val bed = WorldNoise.value(x * 0.03f + 2f, (y + 0.045f * x - 0.03f * z) * 0.42f, z * 0.03f)
        val patch = WorldNoise.value(x * 0.13f, y * 0.05f, z * 0.13f + 7f)
        val warm = ramp(-0.5f, 0.6f, bed * 0.7f + patch * 0.5f)
        val pale = ramp(-0.1f, 0.7f, proud + 0.35f * patch)
        val damp = ramp(0.5f, -0.35f, proud * 0.7f + light) * 0.85f
        val g = green * (0.75f + 0.25f * patch)
        val dry = ramp(-0.3f, 0.7f, WorldNoise.value(x * 0.31f + 4f, y * 0.3f, z * 0.31f))
        for (c in 0..2) {
            var v = mix(COLD[c], WARM[c], warm)
            v = mix(v, PALE[c], pale * 0.75f)
            v = mix(v, DAMP[c], damp)
            out[c] = mix(v, mix(MOSS[c], MOSS_DRY[c], dry), g.coerceIn(0f, 1f))
        }
    }

}
