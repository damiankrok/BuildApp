package com.buildplan.preview

import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.TerraceCover
import com.buildplan.preview.scene.GeometryPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v3.55.4 (OWNER: "deski na tarasie każda pojedynczo"): a terrace's covering arrives as pieces (`TERRACE_COVER`) — the
 * deck's boards and the paving's slabs, each a closed solid with a real gap — and the as-built looks draw each piece's
 * own face (kind 8) and the platform under them dark through the gaps (kind 9).
 */
class TerraceCoverTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val deck = scene.objects.first { it.id == "terrace-rear-66" }
    private val paving = scene.objects.first { it.id == "terrace-front-66" }

    @Test
    fun `the deck and the paving arrive as pieces on their platforms`() {
        for (o in listOf(deck, paving)) {
            assertTrue(o.id, o.parts.any { it.part == GeometryPart.TERRACE_COVER })
            assertTrue(o.id, o.parts.any { it.part == GeometryPart.TERRACE })
        }
        // v3.60.0: 34 cm boards inside a border board along every edge: the rear deck has its border runs (cut
        // every 3.6 m) and six rows inside them
        val boards = deck.parts.first { it.part == GeometryPart.TERRACE_COVER }
        val pieces = com.buildplan.preview.presentation.Pieces.countOf(deck)
        assertTrue("$pieces pieces", pieces in 20..60)
        // a border board runs along z on the deck's sides, the rows along x: the pieces say which way they run
        val data = com.buildplan.preview.presentation.Pieces.dataOf(deck) ?: error("no piece data")
        val runs = (boards.first until boards.first + boards.count).map { data[it * com.buildplan.preview.presentation.Pieces.STRIDE + 2] }.toSet()
        assertEquals(setOf(0f, com.buildplan.preview.presentation.Pieces.ALONG_Z), runs)
    }

    @Test
    fun `the boards run along the deck's long side at a board-and-gap pitch`() {
        val boards = deck.parts.first { it.part == GeometryPart.TERRACE_COVER }
        assertFalse("along x (render x is model x)", TerraceCover.alongZ(deck, boards))
        // v3.60.0: 34 cm + 3.5 cm, eased so 6 rows fill the 2.34 m between the border boards whole; the 0.99 m paving takes two rows
        assertEquals(0.3958f, TerraceCover.pitchOf(deck, boards), 2e-4f)
        val slabs = paving.parts.first { it.part == GeometryPart.TERRACE_COVER }
        assertEquals(0.498f, TerraceCover.pitchOf(paving, slabs), 5e-4f)
    }

    @Test
    fun `the rows' phase puts every piece in one row of its own`() {
        // v3.60.0: a deck with a border is toned piece by piece (its border runs across its rows); slabs keep their rows
        for (o in listOf(paving)) {
            val part = o.parts.first { it.part == GeometryPart.TERRACE_COVER }
            val pitch = TerraceCover.pitchOf(o, part)
            val phase = TerraceCover.phaseOf(o, part, pitch)
            val z = TerraceCover.alongZ(o, part)
            val rowOfEdge = HashMap<Long, Int>()
            for (k in 0 until part.count / 36) {
                val across = (0 until 36).map { v -> val i = part.first + k * 36 + v; o.positions[i * 3 + if (z) 0 else 2] }
                val lo = kotlin.math.floor(across.min() / pitch - phase + 1e-3).toInt()
                val hi = kotlin.math.floor(across.max() / pitch - phase - 1e-3).toInt()
                assertEquals("${o.id} piece $k lies in one row", lo, hi)
                rowOfEdge[kotlin.math.round(across.min() * 1000.0).toLong()] = lo
            }
            // pieces of two different rows never share a row index
            assertEquals(o.id, rowOfEdge.size, rowOfEdge.values.toSet().size)
        }
    }

    @Test
    fun `the as-built looks draw each piece and darken the platform under it, every other look nothing`() {
        val boards = deck.parts.first { it.part == GeometryPart.TERRACE_COVER }
        val platform = deck.parts.first { it.part == GeometryPart.TERRACE }
        val mat = scene.materials[boards.materialId]
        for (mode in listOf(PresentationMode.REALISTIC, PresentationMode.DETAILED)) {
            val p = mode.patternOf(boards, mat, deck)
            assertEquals(8f, p[0])
            assertEquals(1f, p[2]) // boards: ribs
            assertEquals(9f, mode.patternOf(platform, mat, deck)[0])
        }
        assertEquals(0f, PresentationMode.MODEL.patternOf(boards, mat, deck)[0])
    }
}
