package com.buildplan.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.OrbitPose
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.edit.EditAxis
import com.buildplan.preview.edit.EditHandle
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.BundleVec3
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.ui.edit.AxisRule
import com.buildplan.preview.ui.edit.HandleField
import com.buildplan.preview.ui.edit.HandleHold
import com.buildplan.preview.ui.edit.HandleSight
import com.buildplan.preview.ui.edit.NumberPlace
import com.buildplan.preview.ui.edit.Sight
import com.buildplan.preview.ui.edit.apart
import com.buildplan.preview.ui.edit.point
import com.buildplan.preview.ui.edit.way
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/** A handle under a finger: metres out of pixels, limits that give, alignments that catch, and handles that never pile up. */
class HouseEditPullTest {
    private val house = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val camera = OrbitCamera(house.bounds)
    private val dp = 3f
    private fun eyeOf(yaw: Double, pitch: Double, distance: Double) = camera.home().copy(yawDeg = yaw, pitchDeg = pitch, distance = distance)
    private fun sight(pose: OrbitPose): Sight {
        val p = SceneProjection(camera, pose, 1080, 2340, ContentInsets(top = 200, bottom = 900))
        return Sight { v -> p.project<Offset?>(v, { null }) { x, y -> Offset(x, y) } }
    }
    private val middle = house.bounds.center

    /** A handle in the middle of the house that goes along model axes. */
    private fun handle(vararg axes: EditAxis, shape: String = "SIDE") = ModelFrame.point(middle.x, middle.y, middle.z).let { EditHandle("h", shape, BundleVec3(it.x, it.y, it.z), axes.toList()) }
    private fun axis(param: String, x: Double, y: Double, z: Double, per: Double = 1.0, min: Double = -100.0, max: Double = 100.0, step: Double = 0.01, snaps: List<Double> = emptyList()) =
        EditAxis(param, BundleVec3(x, y, z), per, min, max, step, snaps)
    private fun hold(h: EditHandle, pose: OrbitPose, base: Double = 2.0) = HandleHold(h, { base }, { true }, { 0.0 }, sight(pose), camera.eye(pose), Offset.Zero, dp)

    @Test fun theHandleStaysUnderTheFingerFromAnySide() {
        for (yaw in 0..330 step 30) for (pitch in listOf(8.0, 30.0, 60.0)) for (away in listOf(9.0, 25.0)) {
            val pose = eyeOf(yaw.toDouble(), pitch, away)
            val see = sight(pose)
            for (a in listOf(axis("a", 1.0, 0.0, 0.0), axis("a", 0.0, 1.0, 0.0), axis("a", 0.0, 0.0, 1.0))) for (t in listOf(-1.5, 0.4, 2.0)) {
                val h = handle(a)
                val from = see.at(h.point) ?: continue
                val near = see.at(h.point + a.way * 0.5) ?: continue
                if (apart(from, near) < 60) continue // Points almost at the eye: the finger cannot follow it exactly.
                val to = see.at(h.point + a.way * t) ?: continue
                val held = hold(h, pose)
                held.move(to - from)
                // To the step the finger can place at that distance.
                assertEquals("yaw $yaw pitch $pitch away $away $a", 2.0 + t, held.places[0].value, 0.06)
            }
        }
    }

    @Test fun twoWaysAtOnceFollowThePlaneTheyLieIn() {
        val pose = eyeOf(35.0, 35.0, 18.0)
        val see = sight(pose)
        val h = handle(axis("x", 1.0, 0.0, 0.0), axis("z", 0.0, 0.0, 1.0), shape = "MOVE")
        val to = see.at(h.point + h.axes[0].way * 1.5 + h.axes[1].way * -2.0)!!
        val held = hold(h, pose, 0.0)
        held.move(to - see.at(h.point)!!)
        assertEquals(1.5, held.places[0].value, 0.03)
        assertEquals(-2.0, held.places[1].value, 0.03)
        assertEquals(setOf("x", "z"), held.values().keys)
    }

    @Test fun aWallSeenFaceOnIsStillPulledOut() {
        // Towards the owner is down the screen, and a long pull is still metres, not kilometres.
        val pose = eyeOf(0.0, 2.0, 20.0)
        val eye = camera.eye(pose)
        val towards = if (((Vec3(0.0, 0.0, 1.0)) dot (eye - middle)) > 0) -1.0 else 1.0
        val h = handle(axis("push", 0.0, 0.0, towards))
        assertTrue((h.axes[0].way dot (eye - h.point)) > 0)
        val held = hold(h, pose, 0.0)
        held.move(Offset(0f, 300f))
        assertTrue("${held.places[0].value}", held.places[0].value in 0.5..6.0)
        held.move(Offset(0f, -300f))
        assertTrue(held.places[0].value < -0.5)
    }

    @Test fun aLimitGivesALittleAndHolds() {
        val a = axis("w", 1.0, 0.0, 0.0, min = 0.5, max = 3.0)
        val in100 = AxisRule.place(a, 2.0, 5.0, 100.0, 1f, -1)
        assertEquals(3.0, in100.value, 0.0)
        assertEquals(1, in100.limit)
        assertTrue("it gives", in100.drawn > 1.0)
        assertTrue("and holds", in100.drawn < 1.0 + AxisRule.GIVE_DP / 100)
        val more = AxisRule.place(a, 2.0, 50.0, 100.0, 1f, -1)
        assertTrue(more.drawn > in100.drawn && more.drawn < 1.0 + AxisRule.GIVE_DP / 100)
        assertEquals(-1, AxisRule.place(a, 2.0, -9.0, 100.0, 1f, -1).limit)
        // Half a metre of the axis is a whole one of the number: a handle in the middle of a width.
        assertEquals(2.4, AxisRule.place(axis("w", 1.0, 0.0, 0.0, per = 2.0), 2.0, 0.2, 100.0, 1f, -1).value, 1e-9)
        assertEquals(1.8, AxisRule.place(axis("w", 1.0, 0.0, 0.0, per = -1.0), 2.0, 0.2, 100.0, 1f, -1).value, 1e-9)
    }

    @Test fun anAlignmentCatchesAndLetsGoALittleLater() {
        val a = axis("w", 1.0, 0.0, 0.0, snaps = listOf(2.5, 4.0))
        // 100 px a metre, 1 px a dp: 7 dp are 7 cm.
        assertEquals(-1, AxisRule.place(a, 2.0, 0.40, 100.0, 1f, -1).snap)
        val caught = AxisRule.place(a, 2.0, 0.44, 100.0, 1f, -1)
        assertEquals(0, caught.snap)
        assertEquals(2.5, caught.value, 0.0)
        assertEquals("still held", 0, AxisRule.place(a, 2.0, 0.40, 100.0, 1f, 0).snap)
        assertEquals("gone", -1, AxisRule.place(a, 2.0, 0.38, 100.0, 1f, 0).snap)
        assertEquals("one beyond the limit is none", -1, AxisRule.place(axis("w", 1.0, 0.0, 0.0, max = 2.2, snaps = listOf(2.5)), 2.0, 0.5, 100.0, 1f, -1).snap)
    }

    @Test fun theFigureThatIsReadIsTheRoundOne() {
        // A wall of 8,437 m pulled out by some 30 cm comes out 8,75 long, not 8,437 and a round piece.
        val a = axis("end", 1.0, 0.0, 0.0, step = 0.05)
        assertEquals(8.75, 8.437 + AxisRule.place(a, 0.0, 0.31, 100.0, 1f, -1, reads = 8.437).value, 1e-6)
    }

    @Test fun figuresAreAsRoundAsTheFingerIsFar() {
        assertEquals(0.01, AxisRule.roundStep(0.01, 200.0), 1e-9)
        assertEquals(0.05, AxisRule.roundStep(0.01, 20.0), 1e-9)
        assertEquals(0.1, AxisRule.roundStep(0.01, 8.0), 1e-9)
        assertEquals(0.5, AxisRule.roundStep(0.5, 100.0), 1e-9)
    }

    @Test fun aPullGoesOnOverAHouseThatChanged() {
        val pose = eyeOf(20.0, 30.0, 15.0)
        val see = sight(pose)
        val h = handle(axis("w", 1.0, 0.0, 0.0))
        val held = hold(h, pose)
        val way = see.at(h.point + h.axes[0].way * 1.0)!! - see.at(h.point)!!
        held.move(way)
        val next = held.onto(h, { 5.0 })
        assertEquals(6.0, next.places[0].value, 0.03)
        assertTrue("nothing moved is nothing to set", hold(h, pose).values().isEmpty())
    }

    @Test fun numbersOnOneLineGoTogether() {
        // The left side of a window: where it begins goes one way, how wide it is the other; the right side keeps the place.
        val now = mapOf("offset" to 2.0, "width" to 1.2, "height" to 1.4)
        val left = handle(axis("offset", 1.0, 0.0, 0.0, min = 0.5, max = 2.8), axis("width", 1.0, 0.0, 0.0, per = -1.0, min = 0.4, max = 9.0))
        val pose = eyeOf(10.0, 20.0, 14.0)
        val see = sight(pose)
        fun pulled(h: EditHandle, metres: Double) = HandleHold(h, now::get, { it != "offset" }, { 0.0 }, see, camera.eye(pose), Offset.Zero, dp).also { it.move(see.at(h.point + h.axes[0].way * metres)!! - see.at(h.point)!!) }
        val wider = pulled(left, -1.0)
        assertEquals("the width is read", listOf("width"), wider.ways.map { it.param })
        assertEquals(1.2 + (2.0 - wider.values().getValue("offset")), wider.values().getValue("width"), 1e-6)
        assertEquals(2.2, wider.places[0].value, 0.06)
        assertEquals("the corner of the wall is the window's limit too", 2.7, pulled(left, -4.0).values().getValue("width"), 1e-6)
        assertEquals(0.5, pulled(left, -4.0).values().getValue("offset"), 1e-6)
        val right = handle(axis("offset", 1.0, 0.0, 0.0, per = 0.0, min = 2.0, max = 2.0), axis("width", 1.0, 0.0, 0.0, min = 0.4, max = 4.0))
        val held = pulled(right, 1.0)
        assertEquals(1, held.ways.size)
        assertEquals("what is kept is said", 2.0, held.values().getValue("offset"), 0.0)
        assertEquals(2.2, held.values().getValue("width"), 0.06)
        assertTrue(pulled(right, 0.0).values().isEmpty())
        // The same line named from its other end.
        val turned = handle(axis("offset", 1.0, 0.0, 0.0, min = 0.5, max = 2.8), axis("width", -1.0, 0.0, 0.0, min = 0.4, max = 9.0))
        assertEquals(wider.values().getValue("width"), pulled(turned, -1.0).values().getValue("width"), 0.011)
    }

    @Test fun noTwoHandlesUnderOneFinger() {
        val random = Random(7)
        val window = Rect(40f, 200f, 1040f, 1500f)
        repeat(300) { round ->
            val n = 2 + random.nextInt(9)
            val f = HandleField(n)
            val c = Offset(150f + random.nextFloat() * 780, 350f + random.nextFloat() * 1000)
            for (i in 0 until n) {
                val out = Offset(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f).let { it / it.getDistance() }
                f.set(i, c + out * (random.nextFloat() * 160f), if (i == 0) Offset.Zero else out)
            }
            f.spread(144f, window)
            for (i in 0 until n) {
                assertTrue(f.seen[i])
                assertTrue(window.inflate(0.5f).contains(Offset(f.x[i], f.y[i])))
                for (j in 0 until i) assertTrue("round $round: $i $j ${apart(Offset(f.x[i], f.y[i]), Offset(f.x[j], f.y[j]))}", apart(Offset(f.x[i], f.y[i]), Offset(f.x[j], f.y[j])) > 144f * 0.86f)
            }
        }
    }

    @Test fun handlesFarApartStandWhereTheyBelongAndTheHeldOneStays() {
        val f = HandleField(3)
        f.set(0, Offset(300f, 600f), Offset(-1f, 0f))
        f.set(1, Offset(700f, 600f), Offset(1f, 0f))
        f.set(2, Offset(1900f, 600f), Offset(1f, 0f))
        val window = Rect(40f, 200f, 1040f, 1500f)
        f.spread(144f, window)
        assertEquals(300f, f.x[0], 0f)
        assertEquals(700f, f.x[1], 0f)
        assertFalse("out of the picture is not dragged into it", f.seen[2])
        f.set(1, Offset(320f, 600f), Offset(1f, 0f))
        f.spread(144f, window, held = 0)
        assertEquals(300f, f.x[0], 0f)
        assertEquals(1, f.under(Offset(f.x[1], f.y[1] + 20), 80f) { false })
        assertEquals("nothing within reach", -1, f.under(Offset(900f, 1400f), 80f) { false })
    }

    @Test fun whatTheHouseHidesIsKnown() {
        val wall = house.objects.first { it.kind == "chimney" }
        val c = wall.bounds.center
        val front = Vec3(c.x, c.y, wall.bounds.max.z + 0.02)
        val back = Vec3(c.x, c.y, wall.bounds.min.z - 0.4)
        val eye = Vec3(c.x + 0.3, c.y + 0.4, wall.bounds.max.z + 12)
        assertEquals(listOf(false, true), HandleSight.behind(eye, listOf(front, back), listOf(wall)).toList())
    }

    @Test fun theNumberNeverLiesUnderTheFingerNorOutside() {
        val window = Rect(30f, 200f, 1050f, 1500f)
        for (x in 40..1040 step 100) for (y in 210..1490 step 100) for (way in listOf(Offset(1f, 0f), Offset(0f, 1f))) {
            val finger = Offset(x.toFloat(), y.toFloat())
            val at = NumberPlace.of(finger, 260f, 100f, 138f, way, window)
            val box = Rect(at.x, at.y, at.x + 260, at.y + 100)
            assertTrue("$finger $box", box.left >= window.left && box.right <= window.right && box.top >= window.top && box.bottom <= window.bottom)
            assertFalse("$finger $box", box.inflate(20f).contains(finger))
        }
    }
}
