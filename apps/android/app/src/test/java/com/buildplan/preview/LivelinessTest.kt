package com.buildplan.preview

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.AmbientOpenings
import com.buildplan.preview.presentation.Entrance
import com.buildplan.preview.presentation.Lift
import com.buildplan.preview.presentation.LiftKind
import com.buildplan.preview.presentation.LookFamily
import com.buildplan.preview.presentation.ObjectLift
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.SunDrift
import com.buildplan.preview.presentation.Sway
import com.buildplan.preview.render.GlassOrder
import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.ConstructionView
import com.buildplan.preview.progress.StageProjection
import com.buildplan.preview.progress.StageSemanticRules
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.ui.StartLook
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * v3.56.0 (OWNER: "model jest sztywny, brakuje życia"): what the house does by itself, as arithmetic — the entrance
 * that builds it stage by stage, the idle sway that returns to where it began, the sun that wanders and comes back,
 * the element that opens now and then, and an object's way into view. None of it changes the model.
 */
class LivelinessTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)

    // --- the entrance ---------------------------------------------------------

    @Test
    fun `the entrance waits for the app, then stands the stages up one after another and is over`() {
        // it waits for enough frames, and for one that came on time; and never for ever
        assertFalse(Entrance.warmedUp(framesDrawn = 3, lastFrameMs = 16, waitedMs = 100))
        assertFalse("a late frame is not a steady app", Entrance.warmedUp(Entrance.WARM_FRAMES, lastFrameMs = 80, waitedMs = 400))
        assertFalse("the first callback has no frame time yet", Entrance.warmedUp(Entrance.WARM_FRAMES, lastFrameMs = 0, waitedMs = 400))
        assertTrue(Entrance.warmedUp(Entrance.WARM_FRAMES, lastFrameMs = 16, waitedMs = 400))
        assertTrue(Entrance.warmedUp(Entrance.WARM_FRAMES + 30, lastFrameMs = 33, waitedMs = 900))
        assertTrue("it has waited long enough", Entrance.warmedUp(2, lastFrameMs = 200, waitedMs = Entrance.WARM_MAX_MS))

        val counts = listOf(3, 30, 2, 5, 28, 1)
        val schedule = Entrance.schedule(counts)
        assertEquals(counts.size + 1, schedule.size)
        assertEquals(0L, schedule.first())
        for (i in counts.indices) {
            assertTrue("stage $i has its lead and tail", schedule[i + 1] - schedule[i] >= Entrance.STAGE_LEAD_MS + Entrance.STAGE_TAIL_MS)
            assertTrue("its spread fits its slot", Entrance.spreadIn(schedule, i) <= Entrance.spreadMs(counts[i]))
        }
        assertTrue("a crowded stage takes longer than a single element", schedule[2] - schedule[1] > schedule[6] - schedule[5])
        assertTrue("worth watching, not worth waiting for: ${schedule.last()} ms", schedule.last() in 3_000L..Entrance.BUILD_MAX_MS)
        assertTrue("the camera lands after the last stage began to settle", Entrance.flightMs(schedule) > schedule.last())
        // however many elements, the build fits; the spreads shrink, the leads and tails stay
        val crowded = Entrance.schedule(List(9) { 400 })
        assertTrue(crowded.last() <= Entrance.BUILD_MAX_MS)
        assertTrue(Entrance.spreadIn(crowded, 0) > 0)

        assertEquals(0, Entrance.stageAt(0, schedule))
        assertEquals(0, Entrance.stageAt(-50, schedule))
        for (i in counts.indices) assertEquals(i, Entrance.stageAt((schedule[i] + schedule[i + 1]) / 2, schedule))
        for (i in 1 until counts.size) assertEquals("a stage begins on its time", i, Entrance.stageAt(schedule[i], schedule))
        assertNull("over: the whole design stands", Entrance.stageAt(schedule.last(), schedule))
        assertNull("nothing to build", Entrance.stageAt(0, Entrance.schedule(emptyList())))
    }

    @Test
    fun `the showcase is built in the time machine's own order, each stage keeping what stood before`() {
        val projection = StageProjection(scene)
        val steps = ConstructionStageKey.entries.filter { projection.hasGeometry(it) }
            .mapNotNull { projection.visibleIds(ConstructionView.AtStage(it)) }
        assertTrue("several stages have geometry", steps.size >= 4)
        for (i in 1 until steps.size) {
            assertTrue("stage $i keeps stage ${i - 1}", steps[i].containsAll(steps[i - 1]))
            assertTrue("stage $i adds something", steps[i].size > steps[i - 1].size)
        }
        // the roof is not among the first things to stand, and it does stand at the end
        val roofs = scene.objects.filter { o -> o.parts.any { it.part == GeometryPart.ROOF } }.map { it.id }
        assertTrue(roofs.isNotEmpty())
        assertTrue(roofs.none { it in steps.first() })
        assertTrue(steps.last().containsAll(roofs))
    }

    /** OWNER (1443): "jakby się nakładała półprzeźroczysta warstwa": the tint of a room is not laid on fresh concrete. */
    @Test
    fun `the zones of the rooms come when the house is covered`() {
        val projection = StageProjection(scene)
        val rooms = scene.objects.filter { it.kind == "room" }.mapTo(HashSet()) { it.id }
        val steps = ConstructionStageKey.entries.filter { projection.hasGeometry(it) }.mapNotNull { projection.visibleIds(ConstructionView.AtStage(it)) }
        val shown = Entrance.zonesLast(steps, rooms)
        assertTrue(rooms.isNotEmpty())
        assertTrue(shown.dropLast(1).all { s -> s.none { it in rooms } })
        assertEquals(steps.last(), shown.last())
        assertEquals(steps.map { it - rooms }, shown.map { it - rooms })
    }

    // --- the sway -------------------------------------------------------------

    @Test
    fun `the sway starts from rest, stays within a few degrees and comes back to where it began`() {
        assertEquals(0.0, Sway.offsetDeg(0), 0.0)
        assertEquals(0.0, Sway.offsetDeg(Sway.MAX_MS), 0.0)
        assertTrue(Sway.finished(Sway.MAX_MS))
        assertFalse(Sway.finished(Sway.MAX_MS - 1))
        var widest = 0.0
        var fastest = 0.0
        var t = 0L
        while (t < Sway.MAX_MS) {
            val a = Sway.offsetDeg(t)
            widest = maxOf(widest, abs(a))
            fastest = maxOf(fastest, abs(Sway.offsetDeg(t + 33) - a) / 0.033)
            t += 33
        }
        assertTrue("it moves enough to be seen", widest > Sway.AMPLITUDE_DEG * 0.9)
        assertTrue("never beyond its amplitude", widest <= Sway.AMPLITUDE_DEG + 1e-9)
        assertTrue("slow: under 4 degrees a second ($fastest)", fastest < 4.0)
        assertTrue("eased in: the first frames barely move", abs(Sway.offsetDeg(100)) < 0.01)
        assertTrue("eased out: back at rest just before the end", abs(Sway.offsetDeg(Sway.MAX_MS - 50)) < 0.01)
    }

    // --- the sun --------------------------------------------------------------

    @Test
    fun `the wandering sun keeps its height and its length and comes back`() {
        val d = floatArrayOf(0.55f, -0.62f, -0.56f)
        val len = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
        for (deg in listOf(-24.0, -7.5, 0.0, 12.0, 24.0)) {
            val r = SunDrift.rotated(d, deg)
            assertEquals("the sun's height is the look's", d[1], r[1], 0f)
            assertEquals(len, sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2]), 1e-5f)
        }
        assertArrayEquals(d, SunDrift.rotated(d, 0.0), 1e-6f)
        assertEquals(0.0, SunDrift.angleDeg(0), 0.0)
        assertEquals(0.0, SunDrift.angleDeg(SunDrift.PERIOD_MS), 1e-9)
        assertEquals(SunDrift.AMPLITUDE_DEG, SunDrift.angleDeg(SunDrift.PERIOD_MS / 4), 1e-9)
    }

    // --- the openings ---------------------------------------------------------

    @Test
    fun `an element opens by itself now and then, one at a time, ajar, and shuts`() {
        val candidates = listOf("a", "b", "c", "d", "e")
        assertNull("the entrance comes first", AmbientOpenings.at(AmbientOpenings.FIRST_AFTER_MS - 1, candidates))
        assertNull(AmbientOpenings.at(100_000, emptyList()))
        val opened = LinkedHashSet<String>()
        var t = AmbientOpenings.FIRST_AFTER_MS
        var widest = 0f
        while (t < AmbientOpenings.FIRST_AFTER_MS + AmbientOpenings.CYCLE_MS * 5) {
            AmbientOpenings.at(t, candidates)?.let { (id, k) ->
                opened.add(id)
                widest = maxOf(widest, k)
                assertTrue(k > 0f && k <= AmbientOpenings.AMOUNT)
            }
            t += 50
        }
        assertEquals("five turns open five different elements", candidates.toSet(), opened)
        assertEquals(AmbientOpenings.AMOUNT, widest, 1e-6f)
        // each turn ends shut, with a rest before the next
        val rest = AmbientOpenings.FIRST_AFTER_MS + 2 * AmbientOpenings.MOVE_MS + AmbientOpenings.HOLD_MS + 100
        assertNull(AmbientOpenings.at(rest, candidates))
        // the same on every run
        assertEquals(AmbientOpenings.at(31_337, candidates), AmbientOpenings.at(31_337, candidates))
    }

    @Test
    fun `what opens by itself is what is seen from outside`() {
        val operable = mapOf(
            "window" to listOf(GeometryPart.WINDOW_FRAME, GeometryPart.WINDOW_GLASS),
            "garage" to listOf(GeometryPart.DOOR_FRAME, GeometryPart.DOOR_PANEL),
            "inner" to listOf(GeometryPart.DOOR_FRAME, GeometryPart.DOOR_LEAF, GeometryPart.DOOR_HANDLE),
            "rooflight" to listOf(GeometryPart.ROOFLIGHT_FRAME, GeometryPart.ROOFLIGHT_GLASS),
        )
        assertEquals(listOf("garage", "rooflight", "window"), AmbientOpenings.candidates(operable))
        assertEquals("only plain leaves: all of them", listOf("inner"), AmbientOpenings.candidates(operable.filterKeys { it == "inner" }))
    }

    // --- an object's way into view -------------------------------------------

    @Test
    fun `an object is set in its place its own way and ends exactly where the model put it`() {
        assertEquals(LiftKind.DROP, ObjectLift.kindOf(listOf(GeometryPart.ROOF, GeometryPart.ROOF_TRIM)))
        assertEquals(LiftKind.POP, ObjectLift.kindOf(listOf(GeometryPart.WINDOW_FRAME, GeometryPart.WINDOW_GLASS)))
        assertEquals(LiftKind.POP, ObjectLift.kindOf(listOf(GeometryPart.DOOR_FRAME, GeometryPart.DOOR_LEAF)))
        assertEquals("what stands is brought in and set down", LiftKind.PLACE, ObjectLift.kindOf(listOf(GeometryPart.WALL)))
        assertEquals("what lies rises out of the ground", LiftKind.RISE, ObjectLift.kindOf(listOf(GeometryPart.SLAB)))
        assertEquals(LiftKind.RISE, ObjectLift.kindOf(listOf(GeometryPart.TERRACE, GeometryPart.TERRACE_COVER)))
        for (kind in LiftKind.entries - LiftKind.SPECK) {
            assertNull("$kind is over", ObjectLift.at(kind, kind.durationMs))
            val late = ObjectLift.at(kind, kind.durationMs - 1)!!
            assertTrue(
                "$kind arrives without a jump: $late",
                abs(late.dy) < 0.01f && abs(late.slide) < 0.01f && abs(late.scale - 1f) < 0.01f && abs(late.growY - 1f) < 0.01f && late.left < 0.01f,
            )
        }
        // OWNER (1443): what lies in the earth is never raised through it: full thickness from the first moment to the last
        val slab = scene.objects.first { StageSemanticRules.isBaseSlab(it, scene) }
        val ground = com.buildplan.preview.presentation.Plot.grade(scene)
        assertEquals(LiftKind.SPREAD, ObjectLift.kindOf(slab.parts.map { it.part }, slab.bounds, ground))
        for (o in scene.objects.filter { it.kind == "slab" && it.hasGeometry && it.bounds.min.y > ground + 1 }) assertEquals(LiftKind.RISE, ObjectLift.kindOf(o.parts.map { it.part }, o.bounds, ground))
        for (ms in 0L until LiftKind.SPREAD.durationMs step 20) ObjectLift.matrix(ObjectLift.at(LiftKind.SPREAD, ms)!!, slab.bounds).let { m ->
            val y = { at: Double -> m[5] * at.toFloat() + m[13] }
            assertEquals(slab.bounds.min.y.toFloat(), y(slab.bounds.min.y), 1e-3f); assertEquals(slab.bounds.max.y.toFloat(), y(slab.bounds.max.y), 1e-3f)
            assertTrue(m[0] in 0.019f..1f)
        }
        // waiting its turn, an arriving object is a speck: drawn, not seen, its edges not yet drawn
        for (kind in listOf(LiftKind.RISE, LiftKind.SPREAD, LiftKind.PLACE, LiftKind.DROP, LiftKind.POP)) {
            val waiting = ObjectLift.at(kind, -200)!!
            assertEquals(Entrance.SPECK, waiting.scale, 0f)
            assertTrue(waiting.away)
            assertTrue("$kind has its whole way to go", ObjectLift.at(kind, 0)!!.left == 1f)
            assertTrue("$kind is away from its place as it starts", ObjectLift.at(kind, 0)!!.away)
        }
        assertEquals("the house warming up is a speck for as long as it takes", Entrance.SPECK, ObjectLift.at(LiftKind.SPECK, 1_000_000L)!!.scale, 0f)
        // a wall comes from outside and above; a roof from higher still; a slab onto its boards
        val wall = ObjectLift.at(LiftKind.PLACE, 0)!!
        assertEquals(ObjectLift.SLIDE_FROM_M, wall.slide, 1e-6f)
        assertEquals(ObjectLift.PLACE_FROM_M, wall.dy, 1e-6f)
        assertEquals(ObjectLift.DROP_FROM_M, ObjectLift.at(LiftKind.DROP, 0)!!.dy, 1e-6f)
        assertTrue(ObjectLift.at(LiftKind.RISE, 0)!!.growY < 0.06f)
        // set down: it touches, rebounds a little once and never goes through its place; it squashes as it lands
        var touched = false
        var rebound = 0f
        var squashed = 1f
        for (ms in 0L until LiftKind.DROP.durationMs step 8) {
            val l = ObjectLift.at(LiftKind.DROP, ms)!!
            assertTrue("never below its place", l.dy >= -1e-6f)
            if (l.dy < 0.02f) touched = true
            if (touched) rebound = maxOf(rebound, l.dy)
            squashed = minOf(squashed, l.growY)
        }
        assertTrue("it rebounds, a little: $rebound", rebound in 0.02f..0.2f)
        assertTrue("it squashes as it lands: $squashed", squashed in 0.94f..0.99f)
        val swell = ObjectLift.at(LiftKind.PULSE, LiftKind.PULSE.durationMs / 2)!!
        assertEquals("a touch is answered, gently", 1f + ObjectLift.PULSE_SCALE, swell.scale, 1e-4f)
        assertFalse("a touched element keeps its edges", swell.away)
        assertEquals(0f, swell.left, 0f)
    }

    @Test
    fun `a roof is built - rafters, then battens, then tiles arriving as the wave - and is bare until it is whole`() {
        val roof = Bounds(Vec3(0.0, 4.0, -15.0), Vec3(8.0, 8.0, 0.0))
        val b = com.buildplan.preview.presentation.RoofBuild
        val a = com.buildplan.preview.presentation.PieceAssembly
        // waiting for its turn: nothing of it is there
        val waiting = b.at(roof, -1)!!
        assertTrue(waiting.bare)
        for (p in listOf(waiting.rafters, waiting.battens, waiting.tiles)) assertEquals(a.PENDING, p)
        // the order: rafters begin first; battens begin while the last rafters come in; tiles when the battens are well on
        val early = b.at(roof, 100)!!
        assertTrue("rafters are coming", early.rafters != a.PENDING && early.rafters != null)
        assertEquals(a.PENDING, early.battens)
        assertEquals(a.PENDING, early.tiles)
        val mid = b.at(roof, b.RAFTERS_MS + 50)!!
        assertNull("every rafter lies", mid.rafters)
        assertTrue(mid.battens != a.PENDING && mid.battens != null)
        assertEquals(a.PENDING, mid.tiles)
        val late = b.at(roof, b.TILES_FROM_MS + 400)!!
        assertNull(late.battens)
        val tiles = late.tiles!!
        // the tiles arrive AS the wave: along the longer side in plan (here z), the last component minus the crest
        assertEquals(0f, tiles[0], 0f)
        assertEquals(1f, tiles[1], 0f)
        assertEquals(-a.WAVE_HEIGHT_M.toFloat(), tiles[3], 0f)
        assertTrue(late.bare)
        // the front only goes forward, from before the near end to past the far end by the wave's band
        var last = Float.NEGATIVE_INFINITY
        for (ms in b.TILES_FROM_MS until b.DURATION_MS step 16) { val f = b.at(roof, ms)!!.tiles!![2]; assertTrue(f >= last); last = f }
        assertTrue("it starts before the near end", b.at(roof, b.TILES_FROM_MS)!!.tiles!![2] + a.SPREAD_M <= roof.min.z.toFloat() + 1e-4f)
        assertTrue("it ends past the far end", (last - a.SPREAD_M - roof.max.z) / a.WAVE_BAND_M >= 0.98)
        // whole: no build, the body and the flashings are drawn
        assertNull(b.at(roof, b.DURATION_MS))
        // a roof longer the other way is built the other way
        val across = b.at(Bounds(Vec3(0.0, 4.0, 0.0), Vec3(20.0, 8.0, 6.0)), 100)!!.rafters!!
        assertEquals(1f, across[0], 0f)
        assertEquals(0f, across[1], 0f)
    }

    @Test
    fun `glass writes depth and markers are drawn before it, so the picture does not depend on the order`() {
        for (part in GeometryPart.entries.filter { it.isTranslucent }) {
            val glass = part == GeometryPart.WINDOW_GLASS || part == GeometryPart.DOOR_GLASS || part == GeometryPart.ROOFLIGHT_GLASS || part == GeometryPart.RAILING_INFILL
            assertEquals("$part", glass, GlassOrder.writesDepth(part))
        }
        assertTrue(GeometryPart.entries.filter { !it.isTranslucent }.none { GlassOrder.writesDepth(it) })
        assertTrue(GlassOrder.MARKER < GlassOrder.DEFAULT && GlassOrder.DEFAULT < GlassOrder.RAILING)
        assertEquals(GlassOrder.MARKER, GlassOrder.priorityOf(listOf(GeometryPart.ROOM_FLOOR)))
        assertEquals(GlassOrder.DEFAULT, GlassOrder.priorityOf(listOf(GeometryPart.WINDOW_GLASS)))
        assertEquals(GlassOrder.RAILING, GlassOrder.priorityOf(listOf(GeometryPart.RAILING_INFILL)))
        assertTrue(GlassOrder.SHEEN > 0f && GlassOrder.SHEEN <= 1f)
    }

    @Test
    fun `a lift places an object about its own box`() {
        val box = Bounds(Vec3(2.0, 0.0, 4.0), Vec3(6.0, 3.0, 5.0))
        fun apply(m: FloatArray, x: Float, y: Float, z: Float) = floatArrayOf(
            m[0] * x + m[4] * y + m[8] * z + m[12],
            m[1] * x + m[5] * y + m[9] * z + m[13],
            m[2] * x + m[6] * y + m[10] * z + m[14],
        )
        assertArrayEquals(ObjectLift.IDENTITY, ObjectLift.matrix(Lift(), box), 0f)
        assertTrue(Lift().atRest)
        // grown from its foot: the foot stays, the top comes down, the plan is untouched
        val grow = ObjectLift.matrix(Lift(growY = 0.5f), box)
        assertArrayEquals(floatArrayOf(2f, 0f, 4f), apply(grow, 2f, 0f, 4f), 1e-5f)
        assertArrayEquals(floatArrayOf(6f, 1.5f, 5f), apply(grow, 6f, 3f, 5f), 1e-5f)
        // scaled about its centre: the centre stays
        val pop = ObjectLift.matrix(Lift(scale = 0.6f), box)
        assertArrayEquals(floatArrayOf(4f, 1.5f, 4.5f), apply(pop, 4f, 1.5f, 4.5f), 1e-5f)
        // raised: every point by the same height
        val drop = ObjectLift.matrix(Lift(dy = 1.8f), box)
        assertArrayEquals(floatArrayOf(2f, 1.8f, 4f), apply(drop, 2f, 0f, 4f), 1e-5f)
        // pushed out of the house along the direction given, and not at all without one
        val slid = ObjectLift.matrix(Lift(slide = 1.5f), box, 0.6f, -0.8f)
        assertArrayEquals(floatArrayOf(2.9f, 0f, 2.8f), apply(slid, 2f, 0f, 4f), 1e-5f)
        assertArrayEquals(floatArrayOf(2f, 0f, 4f), apply(ObjectLift.matrix(Lift(slide = 1.5f), box), 2f, 0f, 4f), 1e-5f)
        // a glow alone moves nothing
        assertArrayEquals(ObjectLift.IDENTITY, ObjectLift.matrix(Lift(left = 0.7f), box), 0f)
        assertFalse(Lift(left = 0.7f).atRest)
        assertFalse(Lift(left = 0.7f).away)
    }

    // --- the looks that live --------------------------------------------------

    @Test
    fun `a start shows a house with smoke, and every home look has it`() {
        assertTrue(StartLook.LOOK.showsSmoke)
        for (mode in PresentationMode.entries) assertEquals("$mode", mode.family == LookFamily.HOME, mode.showsSmoke)
    }
}
