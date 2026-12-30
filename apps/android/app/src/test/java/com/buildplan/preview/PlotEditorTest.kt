package com.buildplan.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.buildplan.preview.R
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.ui.*
import com.buildplan.preview.ui.PlotHandle.Kind
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** The plot editor without a screen: hands, numbers, the magnet, the history, and where handles and words may stand. */
class PlotEditorTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val line = FenceLine(scene)
    private fun session(shape: PlotShape = PlotShape.RECTANGLE, snap: Boolean = true) = PlotSession(line, line.preset(shape), snap = snap)
    private fun v(x: Double, z: Double) = Vec3(x, 0.0, z)
    private fun corner(i: Int) = PlotHandle(Kind.CORNER, i)
    private fun side(i: Int) = PlotHandle(Kind.SIDE, i)

    @Test fun aCornerGoesWhereTheFingerGoesAndTheSidesFollow() {
        val s = session(snap = false)
        val start = s.draft
        val at = v(3.0, 4.0)
        assertTrue(s.take(corner(1), at))
        // One settled drag is one step of undo however many frames it took.
        for (k in 1..30) s.pull(at + v(0.11 * k, 0.07 * k), 0.2)
        assertEquals("only the draft moves", start, s.settled)
        s.drop()
        assertEquals(0.0, (s.settled.corner(1) - start.corner(1) - v(3.3, 2.1)).length, 0.011)
        for (i in listOf(0, 2, 3)) assertEquals("the others stay", start.corner(i), s.settled.corner(i))
        assertTrue(s.settled.irregular)
        s.take(corner(1), at); s.pull(at + v(1.0, 1.0), 0.2); s.cancelPull()
        assertEquals(s.settled, s.draft)
        s.undo()
        assertEquals(start, s.settled)
        assertFalse(s.canUndo)
        s.undo()
        assertEquals(start, s.settled)
    }

    @Test fun aSideKeepsItsDirectionAndItsNeighboursTheirLines() {
        val s = session(snap = false)
        s.take(corner(1), v(0.0, 0.0)); s.pull(v(4.0, 3.0), 0.2); s.drop()
        val before = s.settled
        s.take(side(1), v(0.0, 0.0))
        val out = before.away(1)
        s.pull(out * 2.0, 0.2); s.drop()
        val p = s.settled
        assertEquals(1.0, p.along(1) dot before.along(1), 1e-9)
        assertEquals(1.0, p.along(0) dot before.along(0), 1e-9)
        assertEquals(1.0, p.along(2) dot before.along(2), 1e-9)
        assertEquals(2.0, (p.corner(1) - before.corner(1)) dot out, 0.011)
    }

    @Test fun aCornerPutOnASideAndTakenAwayBringsTheSideBack() {
        val s = session(snap = false)
        val start = s.settled
        assertTrue(s.addCorner(1))
        assertEquals(corner(2), s.chosen)
        assertEquals(5, s.settled.corners.size)
        s.undo()
        assertEquals(start, s.settled)
        assertTrue(s.addCorner(3, 5.0))
        assertEquals(R.string.plot_corner_done, s.notice)
        assertEquals("the fence stays where it was", start.area, s.settled.area, 1e-3)
        s.nudge(s.chosen, v(0.0, -0.5)); s.nudge(s.chosen, v(0.0, -0.5))
        assertEquals(start.rear + 1.0, s.settled.rear, 0.011)
        assertTrue(s.removeCorner())
        assertEquals(start.corners, s.settled.corners)
        assertTrue(s.chosen in s.handles())
    }

    /** What a cut used to do: a corner put in, and the piece beside it pushed square across. */
    @Test fun aPieceOfASidePushedOutMakesAStepAndPushedBackIsLevelAgain() {
        val s = session()
        val start = s.settled
        s.addCorner(3, 6.0)
        s.choose(side(3))
        s.nudge(s.chosen, v(2.0, 0.0))
        assertEquals("a step square to both", 6, s.settled.corners.size)
        assertTrue(s.settled.square)
        assertEquals(start.rear + 2, s.settled.rear, 1e-6)
        s.nudge(s.chosen, v(-1.8, 0.0))
        assertEquals("nearly level is level", start.area, s.settled.area, 1e-3)
        assertEquals(5, s.settled.corners.size)
    }

    @Test fun anOvalSaysThatItBecameARectangle() {
        val s = session(PlotShape.ROUND)
        val oval = s.draft
        assertTrue(s.addCorner(0))
        assertEquals(R.string.plot_corner_oval, s.notice)
        assertFalse(s.draft.round)
        assertEquals(oval.width, s.draft.width, 1e-6)
        s.undo()
        assertEquals(oval, s.settled)
        s.nudge(side(1), v(1.0, 0.0))
        assertTrue(s.settled.round)
        assertEquals(oval.front + 1, s.settled.front, 0.051)
    }

    @Test fun theFenceStopsAtTheHouseSaysWhyAndSlidesAlongIt() {
        val s = session(snap = false)
        val from = s.settled.corner(1)
        s.take(corner(1), from)
        var stops = 0
        for (k in 1..60) if (s.pull(from + v(-0.5 * k, -0.5 * k), 0.2) == PlotTick.STOPPED) stops++
        assertEquals("felt once", 1, stops)
        assertTrue(s.notice in listOf(R.string.plot_limit_house, R.string.plot_limit_terrace))
        assertTrue(s.strain.length > 1)
        assertNull(line.limit(s.draft))
        val stuck = s.draft.corner(1)
        // Drawn on along the wall it goes on along the wall.
        for (k in 1..40) s.pull(from + v(-30.0, -30.0 + 0.6 * k), 0.2)
        assertTrue((s.draft.corner(1) - stuck).length > 1)
        s.pull(from, 0.2)
        assertNull("free again, nothing to say", s.notice)
        s.drop()
        assertEquals(Vec3.ZERO, s.strain)
    }

    @Test fun theMagnetFindsLinesRightAnglesAndWholeDecimetres() {
        val s = session()
        val p = s.settled
        fun near(a: Double, b: Double) = abs(a - b) < 1e-5
        // In line with the house along one side, the length whole.
        s.take(corner(1), p.corner(1))
        assertEquals(PlotTick.CAUGHT, s.pull(p.corner(1) + v(0.05, 3.23), 0.2))
        assertTrue(near(s.draft.corner(1).x, p.corner(1).x))
        assertEquals(0.0, (s.draft.length(0) * 10).let { it - round(it) }, 1e-4)
        assertTrue(s.marks.any { it.kind == PlotSnap.Kind.HOUSE })
        // Once held, a finger lets go later than it was caught.
        s.pull(p.corner(1) + v(0.29, 3.23), 0.2)
        assertTrue(near(s.draft.corner(1).x, p.corner(1).x))
        s.pull(p.corner(1) + v(0.9, 3.4), 0.2)
        assertFalse(near(s.draft.corner(1).x, p.corner(1).x))
        for (i in 0..1) assertEquals("both sides whole", 0.0, (s.draft.length(i) * 10).let { it - round(it) }, 1e-3)
        s.drop()
        // A right angle where nothing is in line with the house.
        val slanted = PlotSession(line, line.moveCorner(p, 0, p.corner(0) + v(3.0, -2.0)).plot)
        val q = slanted.settled
        val want = q.corner(1) + Vec3(-q.along(0).z, 0.0, q.along(0).x) * -0.0 + (q.corner(2) - q.corner(1)) * 0.0
        slanted.take(corner(2), want)
        val u = Vec3(-q.along(0).z, 0.0, q.along(0).x)
        slanted.pull(want + (q.corner(1) + u * 20.0 - q.corner(2)) + v(0.04, 0.05), 0.2)
        assertEquals(90.0, slanted.draft.angle(1), 1e-3)
        // Switched off it does nothing of the kind.
        val free = session(snap = false)
        free.take(corner(1), p.corner(1)); free.pull(p.corner(1) + v(0.05, 3.23), 0.2)
        assertTrue(free.marks.isEmpty())
        assertEquals(p.corner(1).x + 0.05, free.draft.corner(1).x, 0.0051)
    }

    @Test fun whateverTheMagnetHoldsIsTrueOfThePlace() {
        val r = Random(3)
        var held = 0
        for (p in Plots.edits(scene, 1, 60)) {
            if (p.round) continue
            repeat(6) {
                val i = r.nextInt(p.corners.size)
                val raw = p.corner(i) + v(r.nextDouble(-4.0, 4.0), r.nextDouble(-4.0, 4.0))
                val c = PlotSnap.corner(p, i, raw, 0.25)
                assertTrue("${(c.to - raw).length}", (c.to - raw).length < 0.45)
                val q = p.corners.toMutableList().also { it[i] = c.to }
                for (m in c.marks) when (m.kind) {
                    PlotSnap.Kind.HOUSE -> { held++; assertTrue(abs(m.a.x - m.b.x) < 1e-6 || abs(m.a.z - m.b.z) < 1e-6) }
                    PlotSnap.Kind.EQUAL -> Unit
                    else -> Unit
                }
                val squares = c.marks.filter { it.kind == PlotSnap.Kind.SQUARE }
                if (squares.size == 2) assertEquals(0.0, (squares[0].b - squares[0].a).normalized() dot (squares[1].b - squares[1].a).normalized(), 1e-6)
                val equal = c.marks.filter { it.kind == PlotSnap.Kind.EQUAL }
                if (equal.size == 2) assertEquals((equal[0].a - equal[0].b).length, (equal[1].a - equal[1].b).length, 1e-6)
                assertTrue(q.all { it.isFinite() })
            }
        }
        assertTrue("$held", held > 20)
    }

    @Test fun typedLengthsAnglesAndPlacesAreMet() {
        val s = session()
        val p = s.settled
        assertTrue(s.type(PlotNumber.Length(0), 41.37))
        assertEquals(41.37, s.settled.length(0), 1e-6)
        assertEquals("the later corner moves, along the side", p.corner(0), s.settled.corner(0))
        assertEquals(p.along(0), s.settled.along(0))
        val next = s.settled.length(1)
        assertTrue(s.type(PlotNumber.Angle(1), 97.5))
        assertEquals(97.5, s.settled.angle(1), 1e-6)
        assertEquals("what was typed holds", 41.37, s.settled.length(0), 1e-6)
        assertTrue(s.isTyped(PlotNumber.Length(0)) && s.isTyped(PlotNumber.Angle(1)))
        assertEquals("the next side only turned", next, s.settled.length(1), 1e-5)
        // The whole measured shape moves to stand this far from the house.
        assertTrue(s.type(PlotNumber.Setback(0), 6.25))
        assertEquals(6.25, line.clearance(s.settled, 0), 0.02)
        assertEquals(41.37, s.settled.length(0), 1e-5)
        // Dragged, a corner lets go of its own measures only.
        s.take(corner(1), v(0.0, 0.0)); s.pull(v(1.0, 2.0), 0.1); s.drop()
        assertFalse(s.isTyped(PlotNumber.Length(0)))
        s.undo()
        assertTrue(s.isTyped(PlotNumber.Length(0)))
        for ((n, bad) in listOf(PlotNumber.Length(0) to 0.2, PlotNumber.Length(0) to 900.0, PlotNumber.Angle(1) to 3.0, PlotNumber.Setback(0) to 500.0)) {
            val before = s.settled
            assertFalse("$n $bad", s.type(n, bad))
            assertNotNull(s.notice)
            assertEquals(before, s.settled)
        }
        val g = session()
        assertTrue(g.type(PlotNumber.Place(true), 9.0) || g.type(PlotNumber.Place(true), 8.0))
        assertNotNull(g.settled.gate)
        g.ahead(true)
        assertNull(g.settled.gate)
    }

    /** OWNER: "linie działki nie koniecznie idą równo". A survey map read off side by side, in whatever order, gives its own shape. */
    @Test fun theMeasuresOfASurveyMapLeadToItsShape() {
        val r = Random(11)
        val b = line.facts.box
        var done = 0
        repeat(24) { round ->
            val n = 3 + round % 4
            // A plot somebody has surveyed: the house well inside, no side in line with it.
            val truth = List(n) { i ->
                val t = 2 * PI * (i + r.nextDouble(-0.18, 0.18)) / n + 0.4
                val far = hypot(b.size.x, b.size.z) / 2 / cos(PI / n) + r.nextDouble(2.0, 6.0)
                b.center.copy(y = 0.0) + v(cos(t), sin(t)) * far
            }
            val want = Plot.of(truth)
            if (line.limit(want) != null) return@repeat
            var s = session()
            while (s.settled.corners.size < n) assertTrue(s.addCorner(s.settled.corners.size - 1))
            while (s.settled.corners.size > n) if (!s.removeCorner(1)) { s = PlotSession(line, want.let { w -> Plot.of(w.corners.map { it * 1.1 }) }); break }
            fun cm(x: Double) = round(x * 100) / 100
            val sides = (0 until n).map { PlotNumber.Length(it) to cm(want.length(it)) }
            val across = (2 until n - 1).map { PlotNumber.Diagonal(0, it) to cm((want.corner(0) - want.corner(it)).length) }
            val order = if (round % 2 == 0) sides + across else (sides + across).shuffled(r)
            for ((k, m) in order.withIndex()) {
                if (!s.type(m.first, m.second)) return@repeat // One of the shapes on the way there leaves no room for the house: said so, nothing broken.
                for (o in order.take(k + 1)) assertEquals("$o after $m", o.second, s.value(o.first)!!, 0.022)
            }
            done++
            assertEquals("round $round", want.area, s.settled.area, want.area * 0.004)
            for (i in 0 until n) for (j in i + 1 until n) assertEquals((want.corner(i) - want.corner(j)).length, (s.settled.corner(i) - s.settled.corner(j)).length, 0.12)
        }
        assertTrue("$done", done >= 14)
    }

    @Test fun whatWasTypedIsSavedAndWhatIsNoLongerTrueIsNot() {
        val s = session()
        s.type(PlotNumber.Length(0), 40.0); s.type(PlotNumber.Diagonal(0, 2), 47.0); s.type(PlotNumber.Angle(2), 91.0)
        assertEquals(3, s.typed.size)
        val text = PlotMeasures.encode(s.typed)
        assertEquals(s.typed, PlotMeasures.decode(text, line.decode(s.settled.encode())))
        assertEquals(emptyList<PlotMeasure>(), PlotMeasures.decode(text, line.preset()))
        for (bad in listOf(null, "", ";;", "D,1", "D,0,9,3", "K,-1,90", "K,x,90", "D,0,1,NaN", "D,2,2,0")) assertEquals(emptyList<PlotMeasure>(), PlotMeasures.decode(bad, s.settled))
    }

    @Test fun theGateSlidesAlongItsSideAndGoesOverToAnother() {
        val s = session(snap = false)
        val w = s.ways().gate!!
        val at = (w.a + w.b) * 0.5
        s.take(PlotHandle(Kind.GATE), at)
        s.pull(at + s.settled.along(w.side) * 3.0, 0.2); s.drop()
        val moved = s.ways().gate!!
        assertEquals(w.side, moved.side)
        assertEquals(3.0, ((moved.a + moved.b) * 0.5 - at).length, 0.05)
        val other = (w.side + 1) % 4
        val to = (s.settled.corner(other) + s.settled.corner(other + 1)) * 0.5
        s.take(PlotHandle(Kind.GATE), (moved.a + moved.b) * 0.5)
        s.pull(to + s.settled.away(other) * 2.0, 0.2); s.drop()
        assertEquals(other, s.ways().gate!!.side)
        // Drawn back to where it always was, it belongs there again.
        s.chooseSnapping(true)
        s.take(PlotHandle(Kind.GATE), to); s.pull(at + v(0.05, 0.0), 0.3); s.drop()
        assertNull(s.settled.gate)
        assertEquals("a corner moved takes the gate with it only as far as it must", s.settled, line.decode(s.settled.encode()))
    }

    @Test fun aCornerAddedOrTakenLeavesAMovedGateWhereItStands() {
        for (p in Plots.edits(scene, 4, 30)) {
            if (p.round) continue
            val q = line.moveOpening(p, true, PlotOpening(0, p.length(0) / 2)).takeIf { it.limit == null }?.plot ?: continue
            fun middle(x: Plot) = FenceWays.draft(line.facts, x).gate!!.let { (it.a + it.b) * 0.5 }
            val made = line.addCorner(q, 2 % q.sides, 1.0)
            if (made.limit == null) assertEquals(0.0, (middle(q) - middle(made.plot)).length, 0.01)
            val beside = line.addCorner(q, 0, 0.6)
            if (beside.limit == null) assertEquals(0.0, (middle(q) - middle(beside.plot)).length, 0.35)
        }
    }

    /** A drag is lines on the screen: its arithmetic must not be felt on any frame. */
    /** OWNER (1434): "dać możliwość takze zmiany takze poczatku sciezki i podjazdu recznie poza wykrytym". */
    @Test fun thePathAndTheDriveBeginWhereTheOwnerPutsThem() {
        val s = session(snap = false)
        for (kind in listOf(Kind.PATH, Kind.DRIVE)) {
            val h = PlotHandle(kind)
            assertTrue("$kind can be taken hold of", h in s.handles())
            val found = s.startOf(h)
            val was = s.ways().let { if (kind == Kind.PATH) it.door!! else it.garage!! }
            val along = v(-was.dz, was.dx)
            // Along the wall, whichever way there is room.
            val to = listOf(2.0, -2.0, 1.2, -1.2).map { found + along * it }.first { line.moveStart(s.settled, kind == Kind.DRIVE, it).limit == null }
            s.take(h, found); s.pull(to, 0.3); s.drop()
            val now = s.startOf(h)
            // Along the wall where the finger is; the wall itself may stand forward there.
            assertTrue("$kind follows the finger: $now for $to", abs((now - to) dot along) < 0.02 && (now - to).length < 2.0)
            val axis = s.ways().let { if (kind == Kind.PATH) it.footpath else it.drive }!!
            assertEquals("it is drawn from there", 0.0, axis.distanceTo(now.x + scene.site.center.x, now.z + scene.site.center.z), 0.05)
            // Kept, and read again.
            val read = line.decode(s.settled.encode())!!
            assertEquals(s.settled, read)
            // Another fence says nothing of the house.
            s.nudge(PlotHandle(Kind.SIDE, 1), v(1.0, 0.0))
            assertEquals(0.0, (s.startOf(h) - now).length, 1e-9)
            s.startFound(kind == Kind.DRIVE)
            assertEquals(0.0, (s.startOf(h) - found).length, 1e-9)
        }
        // Dropped inside, it begins at the nearest wall and leads out of the house.
        val inside = line.moveStart(s.settled, false, v(0.0, 0.0))
        if (inside.limit == null) FenceWays.draft(line.facts, inside.plot).door!!.let { d -> assertTrue(line.facts.stand(v(d.x + d.dx * 0.5, d.z + d.dz * 0.5)) != null) }
    }

    @Test fun aStepOfADragIsQuick() {
        var p = line.preset()
        repeat(10) { k -> p = line.addCorner(p, (k * 3) % p.sides, p.length((k * 3) % p.sides) / 2).plot }
        val s = PlotSession(line, p)
        fun run(): Double {
            val t = System.nanoTime()
            for (i in 0 until p.corners.size) { s.take(corner(i), v(0.0, 0.0)); for (k in 0 until 30) s.pull(v(sin(k * 0.3) * 6, cos(k * 0.2) * 6 - 6), 0.2); s.cancelPull() }
            return (System.nanoTime() - t) / 1e6 / (p.corners.size * 30)
        }
        repeat(3) { run() }
        val ms = run()
        println("a step of a drag: ${"%.3f".format(ms)} ms")
        assertTrue("$ms ms", ms < 12)
    }

    // --- the screen --------------------------------------------------------------------------------------------------

    private fun lens(yaw: Double, pitch: Double): SceneProjection {
        val camera = OrbitCamera(Bounds(Vec3(-12.0, 0.0, -12.0), Vec3(12.0, 8.0, 12.0)))
        return SceneProjection(camera, camera.home().copy(yawDeg = yaw, pitchDeg = pitch, distance = 70.0), 1080, 2340, ContentInsets(top = 200, bottom = 900))
    }

    @Test fun everyHandleStandsOnItsOwnPlaceOfTheFenceFromEverySide() {
        val s = session()
        val preview = FencePreview(s.draft, Vec3.ZERO, s.ways())
        val window = Rect(0f, 200f, 1080f, 1440f)
        for (h in s.handles()) s.choose(h).also {
            for (yaw in 0..330 step 30) for (pitch in listOf(25.0, 55.0)) {
                val eyes = lens(yaw.toDouble(), pitch)
                val spots = preview.spots(s, eyes, window, 144f)
                for (x in spots) {
                    assertEquals("$h", 0f, (x.at - eyes.screen(preview.anchor(x.handle))!!).getDistance(), 0f)
                    // A bar lies on the fence, its arrows square to it.
                    assertEquals(0.0, preview.line(x.handle) dot preview.out(x.handle), 1e-9)
                }
                for (a in preview.arrows(s, eyes, 3f)) {
                    assertEquals(h, a.handle)
                    val p = s.draft
                    when (h.kind) {
                        Kind.SIDE -> assertEquals("square to the side", 0.0, a.way dot p.along(h.index), 1e-9)
                        Kind.CORNER -> assertEquals("on along one of its sides", 1.0, maxOf(abs(a.way dot p.along(h.index)), abs(a.way dot p.along(h.index - 1))), 1e-9)
                        else -> assertEquals("along the fence", 0.0, a.way dot preview.out(h), 1e-9)
                    }
                    if (spots.none { (it.at - a.head).getDistance() < 60 }) assertEquals(h, PlotHandles.grip(spots, listOf(a), a.head, s.chosen, 3f)?.handle)
                }
            }
        }
        // The bar of a side is never in its gate.
        for (w in listOfNotNull(s.ways().gate, s.ways().wicket)) {
            val at = preview.anchor(side(w.side)).copy(y = 0.0)
            assertTrue("${(at - (w.a + w.b) * 0.5).length}", (at - (w.a + w.b) * 0.5).length > w.half + 0.8)
        }
    }

    @Test fun aCornerTakenByAnArrowGoesAlongItsSide() {
        val s = session()
        val before = s.settled
        val way = before.along(1) * -1.0
        s.take(corner(1), v(0.0, 0.0), way)
        s.pull(way * 1.43 + Vec3(-way.z, 0.0, way.x) * 2.0, 0.3)
        s.drop()
        val by = s.settled.corner(1) - before.corner(1)
        assertEquals(1.4, by dot way, 0.011)
        assertEquals("not a step aside", 0.0, by dot Vec3(-way.z, 0.0, way.x), 0.011)
    }

    @Test fun labelsNeverOverlapNorLeaveTheWindow() {
        val r = Random(5)
        for ((w, h) in listOf(411f to 560f, 360f to 420f, 800f to 260f)) for (scale in listOf(1f, 1.3f)) repeat(150) { k ->
            val n = 3 + k % 6
            val ring = List(n) { i -> (2 * PI * (i + r.nextDouble(-0.3, 0.3)) / n).let { Offset(w / 2 + cos(it).toFloat() * w * 0.36f, h / 2 + sin(it).toFloat() * h * 0.34f) } }
            val spots = ring.indices.flatMap { i ->
                val a = ring[i]; val b = ring[(i + 1) % n]
                val out = (b - a).let { Offset(it.y, -it.x) / it.getDistance() }
                listOf(HandleSpot(corner(i), a, out), HandleSpot(side(i), (a + b) / 2f, out))
            }
            val chosen = spots.random(r).handle
            val words = Rect(6f, 6f, w-6f, h-6f)
            val labels = PlotHandles.labels(spots, spots.associate { it.handle to Size(64f*scale, 26f*scale) }, chosen, words, 16f)
            assertTrue(labels.any { it.handle == chosen })
            for (i in labels.indices) {
                val b = labels[i].box
                assertTrue(b.left >= words.left-0.01f && b.top >= words.top-0.01f && b.right <= words.right+0.01f && b.bottom <= words.bottom+0.01f)
                for (j in i+1 until labels.size) assertFalse(b.overlaps(labels[j].box))
            }
        }
    }
}
