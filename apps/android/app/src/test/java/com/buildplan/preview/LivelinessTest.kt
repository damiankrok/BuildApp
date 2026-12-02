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
import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.ConstructionView
import com.buildplan.preview.progress.StageProjection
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
    fun `the entrance stands the stages up one after another and then is over`() {
        val stages = 6
        assertEquals(0, Entrance.stageAt(0, stages))
        assertEquals(0, Entrance.stageAt(-50, stages))
        val step = Entrance.stepMs(stages)
        for (i in 0 until stages) assertEquals(i, Entrance.stageAt(i * step + step / 2, stages))
        assertNull("over: the whole design stands", Entrance.stageAt(Entrance.buildMs(stages), stages))
        assertNull("nothing to build", Entrance.stageAt(0, 0))
        // never slower than it is worth waiting for, never a stage that only flashes
        assertTrue(Entrance.buildMs(stages) in 3_000L..6_000L)
        assertTrue(Entrance.stepMs(40) >= Entrance.MIN_STEP_MS)
        assertTrue("the camera lands after the last stage stands", Entrance.flightMs(stages) > Entrance.buildMs(stages))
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
    fun `an object comes into view its own way and ends exactly where the model put it`() {
        assertEquals(LiftKind.DROP, ObjectLift.kindOf(listOf(GeometryPart.ROOF, GeometryPart.ROOF_TRIM)))
        assertEquals(LiftKind.POP, ObjectLift.kindOf(listOf(GeometryPart.WINDOW_FRAME, GeometryPart.WINDOW_GLASS)))
        assertEquals(LiftKind.POP, ObjectLift.kindOf(listOf(GeometryPart.DOOR_FRAME, GeometryPart.DOOR_LEAF)))
        assertEquals(LiftKind.GROW, ObjectLift.kindOf(listOf(GeometryPart.WALL)))
        assertEquals(LiftKind.GROW, ObjectLift.kindOf(listOf(GeometryPart.SLAB)))
        for (kind in LiftKind.entries) {
            assertNull("$kind is over", ObjectLift.at(kind, kind.durationMs))
            assertNotNull("$kind waits in its starting pose", ObjectLift.at(kind, -200))
            assertEquals(ObjectLift.at(kind, 0), ObjectLift.at(kind, -200))
            val late = ObjectLift.at(kind, kind.durationMs - 1)!!
            assertTrue("$kind arrives without a jump: $late", abs(late.dy) < 0.01f && abs(late.scale - 1f) < 0.01f && abs(late.growY - 1f) < 0.01f)
        }
        assertTrue("a wall starts from its foot", ObjectLift.at(LiftKind.GROW, 0)!!.growY < 0.05f)
        assertEquals("a roof starts above its place", ObjectLift.DROP_FROM_M, ObjectLift.at(LiftKind.DROP, 0)!!.dy, 1e-6f)
        val swell = ObjectLift.at(LiftKind.PULSE, LiftKind.PULSE.durationMs / 2)!!.scale
        assertEquals("a touch is answered, gently", 1f + ObjectLift.PULSE_SCALE, swell, 1e-4f)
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
    }

    // --- the looks that live --------------------------------------------------

    @Test
    fun `a start shows the house as built, and every home look has smoke`() {
        assertEquals(PresentationMode.REALISTIC, StartLook.of(null))
        assertEquals(PresentationMode.REALISTIC, StartLook.of("NO_SUCH_LOOK"))
        assertEquals(PresentationMode.FAIRYTALE, StartLook.of("FAIRYTALE"))
        assertEquals("the working look is still there when chosen", PresentationMode.MODEL, StartLook.of("MODEL"))
        for (mode in PresentationMode.entries) assertEquals("$mode", mode.family == LookFamily.HOME, mode.showsSmoke)
    }
}
