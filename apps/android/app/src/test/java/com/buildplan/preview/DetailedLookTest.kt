package com.buildplan.preview

import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.scene.GeometryPart
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v3.55.2 stage G: the DETAILED look draws each finish the model states — timber boards on the timber, decking on
 * the deck, grain on the render — and every other look draws none (the material as it was).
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
        assertEquals(3f, p["DECK_BOARDS:${GeometryPart.TERRACE}"])
        assertEquals(6f, p["PAVING:${GeometryPart.TERRACE}"])
        assertEquals(4f, p["RENDER:${GeometryPart.WALL}"])
    }

    @Test
    fun `every other look draws no pattern`() {
        for (mode in PresentationMode.entries.filter { it != PresentationMode.DETAILED }) assertTrue("$mode", patternsOf(mode).isEmpty())
        val o = scene.objects.first { it.hasGeometry }
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 0f), PresentationMode.REALISTIC.patternOf(o.parts.first(), null), 0f)
    }
}
