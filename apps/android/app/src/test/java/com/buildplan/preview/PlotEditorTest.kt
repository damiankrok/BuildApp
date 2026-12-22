package com.buildplan.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.buildplan.preview.R
import com.buildplan.preview.presentation.*
import com.buildplan.preview.ui.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** The plot editor without a screen: the history, the chosen handle, and where handles and words may stand. */
class PlotEditorTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val line = FenceLine(scene)
    private fun session(shape: PlotShape = PlotShape.RECTANGLE) = PlotSession(line, scene.bounds, Plot.preset(scene.bounds, shape))

    @Test fun aCutAPushAndTheWayBack() {
        val s = session()
        val start = s.draft
        assertFalse(s.canUndo)
        assertTrue(s.cut(2, 0.0, 6.0))
        assertEquals(1, s.draft.edge(2).cuts.size)
        assertEquals(2, s.chosen.edge)
        assertFalse(s.chosen.cut)
        val cut = s.settled
        // A drag moves the draft alone; one settled drag is one step of undo however many frames it took.
        for (k in 1..30) s.drag(s.moved(cut, s.chosen, k*0.1))
        assertEquals(cut, s.settled)
        s.settle()
        assertEquals(cut.edge(2).distances[s.chosen.index] + 3.0, s.settled.edge(2).distances[s.chosen.index], 0.051)
        s.drag(s.moved(s.settled, s.chosen, 5.0))
        s.cancelDrag()
        assertEquals(s.settled, s.draft)
        s.undo()
        assertEquals(cut, s.settled)
        s.undo()
        assertEquals(start, s.settled)
        assertFalse(s.canUndo)
        s.undo()
        assertEquals(start, s.settled)
    }

    @Test fun theWholeWayByAccessibilityActions() {
        val s = session()
        s.choose(PlotHandle(0))
        assertTrue(s.cutChosen())
        val cut = PlotHandle(0, 0, true)
        val at = s.settled.edge(0).cuts[0]
        s.nudge(cut, 0.5)
        assertEquals(at + 0.5, s.settled.edge(0).cuts[0], 0.051)
        s.nudge(PlotHandle(0, 1), 0.5)
        s.nudge(PlotHandle(0, 1), 0.5)
        assertEquals(6, s.settled.outline().size)
        assertEquals(6, s.handles().size)
        s.choose(cut)
        s.removeCut()
        assertFalse(s.settled.irregular)
        assertTrue(s.chosen in s.handles())
    }

    @Test fun anOvalSaysThatItBecameARectangleAndStraightenKeepsTheExtents() {
        val s = session(PlotShape.ROUND)
        val oval = s.draft
        assertTrue(s.cut(1, 0.0, 6.0))
        assertEquals(R.string.plot_cut_oval, s.notice)
        assertFalse(s.draft.round)
        s.nudge(s.chosen, 4.0)
        val p = s.settled
        s.straighten()
        assertFalse(s.settled.irregular)
        assertEquals(listOf(p.west, p.east, p.rear, p.front), listOf(s.settled.west, s.settled.east, s.settled.rear, s.settled.front))
        repeat(3) { s.undo() }
        assertEquals(oval, s.settled)
    }

    @Test fun aRefusedCutChangesNothingAndSaysWhy() {
        val s = session()
        val before = s.settled
        assertFalse(s.cut(3, 900.0))
        assertEquals(R.string.plot_cut_blocked, s.notice)
        assertEquals(before, s.settled)
        assertFalse(s.canUndo)
        while (s.settled.edge(2).cuts.size < FenceLine.MAX_CUTS) assertTrue(s.cut(2, s.settled.edge(2).cuts.size * 4.0 - 7, 3.0))
        assertFalse(s.cut(2, 0.0))
        assertEquals(R.string.plot_cut_full, s.notice)
    }

    private fun anchors(r: Random, cuts: Int, w: Float, h: Float): List<HandleAnchor> = buildList {
        // A plot seen from above as the editor frames it, sides cut at random places at least 1.5 m apart.
        val box = Rect(w*0.14f, h*0.16f, w*0.86f, h*0.84f)
        val perMetre = box.width / 26f
        for (edge in 0..3) {
            val length = if (edge < 2) box.height else box.width
            val at = ArrayList<Float>()
            repeat(cuts) { val x = r.nextFloat()*length; if (at.none { kotlin.math.abs(it-x) < 1.5f*perMetre }) at += x }
            at.sort()
            val out = listOf(Offset(-1f,0f), Offset(1f,0f), Offset(0f,-1f), Offset(0f,1f))[edge]
            fun p(x: Float) = when (edge) { 0 -> Offset(box.left, box.top+x); 1 -> Offset(box.right, box.top+x); 2 -> Offset(box.left+x, box.top); else -> Offset(box.left+x, box.bottom) }
            val ends = listOf(0f) + at + length
            for (k in 0..at.size) add(HandleAnchor(PlotHandle(edge,k), p((ends[k]+ends[k+1])/2), out))
            for ((k, x) in at.withIndex()) add(HandleAnchor(PlotHandle(edge,k,true), p(x), out))
        }
    }

    @Test fun handlesAreATouchTargetApartAndLabelsNeverOverlapOrLeaveTheWindow() {
        val r = Random(5)
        for ((w, h) in listOf(411f to 560f, 360f to 420f, 800f to 260f)) for (scale in listOf(1f, 1.3f)) repeat(150) { n ->
            val window = Rect(24f, 24f, w-24f, h-24f)
            val all = anchors(r, n % 3, w, h)
            val spots = PlotHandles.place(all, window, 48f)
            assertEquals(all.map { it.handle }, spots.map { it.handle })
            assertTrue(spots.all { window.inflate(0.01f).contains(it.at) })
            if (n % 3 < 2 && h > 400f) for (i in spots.indices) for (j in i+1 until spots.size)
                assertTrue("$w $n ${spots[i].handle} ${spots[j].handle}", (spots[i].at-spots[j].at).getDistance() >= 47.9f)
            val chosen = all.random(r).handle
            val words = Rect(6f, 6f, w-6f, h-6f)
            val labels = PlotHandles.labels(spots, all.associate { it.handle to Size((if (it.handle.cut) 84f else 58f)*scale, 26f*scale) }, chosen, words, 16f)
            assertTrue(labels.any { it.handle == chosen })
            for (i in labels.indices) {
                val b = labels[i].box
                assertTrue(b.left >= words.left-0.01f && b.top >= words.top-0.01f && b.right <= words.right+0.01f && b.bottom <= words.bottom+0.01f)
                for (j in i+1 until labels.size) assertFalse(b.overlaps(labels[j].box))
            }
        }
    }

    @Test fun theHandleUnderTheFingerKeepsItsDistance() {
        val all = anchors(Random(3), 2, 411f, 560f)
        val window = Rect(24f, 24f, 387f, 536f)
        for (s in PlotHandles.place(all, window, 48f)) {
            val moved = all.map { if (it.handle == s.handle) HandleAnchor(it.handle, it.at - it.out*7f, it.out) else it }
            val next = PlotHandles.place(moved, window, 48f, held = s).single { it.handle == s.handle }
            assertEquals(0f, (next.at - next.anchor - (s.at - s.anchor)).getDistance(), 7.01f)
        }
    }
}
