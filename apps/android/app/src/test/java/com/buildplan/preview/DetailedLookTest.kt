package com.buildplan.preview

import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.scene.GeometryPart
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v3.55.2 stage G: the DETAILED look draws each finish the model states — timber boards on the timber, decking on
 * the deck, grain on the render; REALISTIC the boards and the deck — and every other look draws none.
 */
class DetailedLookTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)

    private fun patternsOf(mode: PresentationMode): Map<String, Float> {
        val out = HashMap<String, Float>()
        for (o in scene.objects) for (p in o.parts) {
            val m = p.materialId?.let { scene.materials[it] } ?: continue
            val k = mode.patternOf(p, m)[0]
            if (k > 0f) out["${m.finishClass}:${p.part}"] = k
        }
        return out
    }

    @Test
    fun `the detailed look draws timber boards, decking and render from the model's finishes`() {
        val p = patternsOf(PresentationMode.DETAILED)
        assertEquals(1f, p["TIMBER_VERTICAL:${GeometryPart.SURFACE_REGION}"])
        // v3.60.0: the deck is its boards (pieces) too; the platform under them is the house's base
        assertEquals(8f, p["DECK_BOARDS:${GeometryPart.TERRACE_COVER}"])
        // v3.56.0: the paving is its slabs (pieces); the platform under them is the house's base, in the slab's material
        assertEquals(8f, p["PAVING:${GeometryPart.TERRACE_COVER}"])
        assertEquals(4f, p["RENDER:${GeometryPart.WALL}"])
    }

    @Test
    fun `the realistic look draws the boards and the deck too, the render only in relief, and every other look nothing`() {
        val r = patternsOf(PresentationMode.REALISTIC)
        assertEquals(8f, r["DECK_BOARDS:${GeometryPart.TERRACE_COVER}"])
        assertEquals(1f, r["TIMBER_VERTICAL:${GeometryPart.SURFACE_REGION}"])
        // OWNER (1434): "coś jak mapa normalna": render has its relief there, no grain painted on it
        assertEquals(setOf(12f), r.filterKeys { it.startsWith("RENDER") }.values.toSet())
        // the HDR look draws exactly the as-built finishes: only its light and post-processing differ
        assertEquals(r, patternsOf(PresentationMode.CINEMATIC))
        for (mode in PresentationMode.entries.filter { it != PresentationMode.DETAILED && it != PresentationMode.REALISTIC && it != PresentationMode.FAIRYTALE && it != PresentationMode.CINEMATIC }) assertTrue("$mode", patternsOf(mode).isEmpty())
        val o = scene.objects.first { it.hasGeometry }
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 0f), PresentationMode.MODEL.patternOf(o.parts.first(), null), 0f)
    }
}
