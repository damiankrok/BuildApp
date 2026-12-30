package com.buildplan.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.OrbitPose
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.edit.EditAxis
import com.buildplan.preview.edit.EditHandle
import com.buildplan.preview.edit.EditSheet
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.BundleVec3
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.ui.edit.Gizmo
import com.buildplan.preview.ui.edit.GizmoMode
import com.buildplan.preview.ui.edit.Grip
import com.buildplan.preview.ui.edit.HandleHold
import com.buildplan.preview.ui.edit.HandleStage
import com.buildplan.preview.ui.edit.Sight
import com.buildplan.preview.ui.edit.apart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The tool in the middle of a thing: what it offers, where it lies, and what a finger takes of it. */
class HouseEditGizmoTest {
    private val house = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val camera = OrbitCamera(house.bounds)
    private val dp = 3f
    private val window = Rect(60f, 260f, 1020f, 1380f)
    private val middle = house.bounds.center

    private fun pose(yaw: Double, pitch: Double, away: Double = 18.0) = camera.home().copy(yawDeg = yaw, pitchDeg = pitch, distance = away)
    private fun lens(pose: OrbitPose) = SceneProjection(camera, pose, 1080, 2340, ContentInsets(top = 200, bottom = 900))
    private fun sight(p: SceneProjection) = Sight { v -> p.project<Offset?>(v, { null }) { x, y -> Offset(x, y) } }

    private fun at(dx: Double = 0.0, dy: Double = 0.0, dz: Double = 0.0) = ModelFrame.point(middle.x + dx, middle.y + dy, middle.z).let { BundleVec3(it.x, it.y, it.z + dz) }
    private fun axis(param: String, x: Double, y: Double, z: Double, per: Double = 1.0, min: Double = -50.0, max: Double = 50.0) = EditAxis(param, BundleVec3(x, y, z), per, min, max)

    /** A partition as the engine describes it, four metres along x. */
    private val wall = EditSheet("w", "PARTITION", handles = listOf(
        EditHandle("push", "MOVE", at(), listOf(axis("push", 0.0, 0.0, 1.0))),
        EditHandle("start", "SIDE", at(-2.0), listOf(axis("offsetStart", -1.0, 0.0, 0.0))),
        EditHandle("end", "SIDE", at(2.0), listOf(axis("offsetEnd", 1.0, 0.0, 0.0))),
        EditHandle("top", "TOP", at(dy = 1.3), listOf(axis("height", 0.0, 1.0, 0.0))),
        EditHandle("turn", "TURN", at(), listOf(axis("rotation", 0.0, -1.0, 0.0, min = -180.0, max = 180.0))),
        EditHandle("cornerEnd", "CORNER", at(2.0), listOf(axis("offsetEnd", 1.0, 0.0, 0.0), axis("push", 0.0, 0.0, 1.0))),
    ))
    /** A window: carried along its wall and up. */
    private val pane = EditSheet("p", "WINDOW", handles = listOf(EditHandle("move", "MOVE", at(), listOf(axis("offset", 1.0, 0.0, 0.0), axis("sill", 0.0, 1.0, 0.0))), EditHandle("end", "SIDE", at(0.6), listOf(axis("offsetEnd", 1.0, 0.0, 0.0)))))
    /** A roof with its ridge along x; every eave would lift it. */
    private val roof = EditSheet("r", "ROOF", handles = listOf(
        EditHandle("a", "SIDE", at(dy = 3.0, dz = 5.0), listOf(axis("edgeA", 0.0, 0.0, 1.0), axis("eaveHeight", 0.0, 1.0, 0.0))),
        EditHandle("b", "SIDE", at(dy = 3.0, dz = -5.0), listOf(axis("edgeB", 0.0, 0.0, -1.0), axis("eaveHeight", 0.0, 1.0, 0.0))),
        EditHandle("ridge", "TOP", at(dy = 6.0), listOf(axis("ridgeHeight", 0.0, 1.0, 0.0))),
        EditHandle("turn", "TURN", at(dy = 4.5), listOf(axis("pitch", 1.0, 0.0, 0.0, min = 5.0, max = 60.0))),
    ))

    private fun stage(sheet: EditSheet, mode: GizmoMode, pose: OrbitPose) = HandleStage().also { it.lay(Gizmo.grips(sheet, true, mode), Gizmo.middle(sheet, true), lens(pose), window, null, Vec3.ZERO, dp) }

    @Test fun whatCanBeDoneIsMoveSizeAndTurn() {
        assertEquals(GizmoMode.entries.toSet(), Gizmo.modes(wall, true))
        assertEquals(setOf(GizmoMode.MOVE, GizmoMode.SIZE), Gizmo.modes(pane, true))
        val moves = Gizmo.grips(wall, true, GizmoMode.MOVE)
        assertTrue("a wall goes to and fro, and its middle is part of the arrow", moves[0].lone && moves[0].handle.key == "push")
        // OWNER (1435): "ruch wszystkiego w każdą stronę" – up it goes by its one free edge; along it has two, and those are its size.
        assertEquals(listOf("push" to true, "top" to false), moves.map { it.handle.key to it.lone })
        assertEquals(listOf("start", "end", "top"), Gizmo.grips(wall, true, GizmoMode.SIZE).map { it.handle.key })
        assertEquals(listOf(Grip.Kind.FREE, Grip.Kind.ARROW, Grip.Kind.ARROW), Gizmo.grips(pane, true, GizmoMode.MOVE).map { it.kind })
        assertEquals("the whole roof is lifted by one arrow, whichever eave says it", listOf("a:eaveHeight"), Gizmo.grips(roof, true, GizmoMode.MOVE).map { it.handle.key })
        assertEquals("steeper is the ridge's own arm", listOf("a:edgeA", "b:edgeB", "ridge"), Gizmo.grips(roof, true, GizmoMode.SIZE).map { it.handle.key })
    }

    @Test fun everyCornerAndEveryEdgeOfAWindowIsTakenByItself() {
        val three = EditSheet("t", "WINDOW", handles = listOf(
            EditHandle("corner-1", "CORNER", at(-1.0), listOf(axis("corner1Along", 1.0, 0.0, 0.0), axis("corner1Up", 0.0, 1.0, 0.0))),
            EditHandle("corner-2", "CORNER", at(1.0), listOf(axis("corner2Along", 1.0, 0.0, 0.0), axis("corner2Up", 0.0, 1.0, 0.0))),
            EditHandle("edge-1", "CORNER", at(), listOf(axis("edge1", 0.0, -1.0, 0.0)))))
        assertEquals(setOf(GizmoMode.SHAPE), Gizmo.modes(three, true))
        assertEquals(listOf(Grip.Kind.CORNER, Grip.Kind.CORNER, Grip.Kind.SIZE), Gizmo.grips(three, true, GizmoMode.SHAPE).map { it.kind })
        val s = stage(three, GizmoMode.SHAPE, pose(15.0, 20.0))
        for (a in s.arms) assertEquals(a.grip.handle.key, s.under(a.tipAt, 27 * dp))
    }

    @Test fun twoSidesThatGoOneWayStandAtTheirOwnEdges() {
        val deck = EditSheet("t", "TERRACE", handles = listOf(
            EditHandle("e1", "SIDE", at(4.0), listOf(axis("edge1", 1.0, 0.0, 0.0))), EditHandle("e2", "SIDE", at(2.0, dz = 2.0), listOf(axis("edge2", 1.0, 0.0, 0.0))), EditHandle("e3", "SIDE", at(-2.0), listOf(axis("edge3", -1.0, 0.0, 0.0)))))
        assertTrue(Gizmo.grips(deck, true, GizmoMode.SIZE).all { it.own != null })
        assertTrue(Gizmo.grips(wall, true, GizmoMode.SIZE).all { it.own == null })
    }

    @Test fun theGizmoStandsInTheMiddleAndItsArmsLieAlongTheirLines() {
        for (yaw in 0..345 step 15) for (pitch in listOf(12.0, 35.0, 70.0)) {
            val p = pose(yaw.toDouble(), pitch)
            val see = sight(lens(p))
            for (sheet in listOf(wall, pane, roof)) for (mode in Gizmo.modes(sheet, true)) {
                val s = stage(sheet, mode, p)
                val c = Gizmo.middle(sheet, true)!!
                if (see.at(c)?.let(window.deflate(160f)::contains) != true) continue
                assertEquals("it stays in the middle", 0.0, (s.centre - c).length, 1e-6)
                for (a in s.arms) {
                    assertTrue(a.seen)
                    if (a.grip.kind == Grip.Kind.CORNER) { assertEquals("where the corner is", 0.0, (a.tip - a.grip.own!!).length, 1e-6); continue }
                    if (a.grip.kind == Grip.Kind.FREE || a.grip.kind == Grip.Kind.RING) continue
                    assertEquals("along its own line", 1.0, (a.tip - c).normalized() dot a.grip.way, 1e-6)
                    // As large on the screen near by and far away: never longer than a straight look at it.
                    assertTrue("$yaw $pitch ${apart(a.tipAt, see.at(c)!!)}", apart(a.tipAt, see.at(c)!!) < HandleStage.ARM * dp * 1.25f)
                }
            }
        }
    }

    @Test fun aGizmoOutOfThePictureComesToItsEdge() {
        val far = EditSheet("f", "WINDOW", handles = listOf(EditHandle("move", "MOVE", at(6.0), listOf(axis("offset", 1.0, 0.0, 0.0), axis("sill", 0.0, 1.0, 0.0)))))
        val s = stage(far, GizmoMode.MOVE, pose(0.0, 20.0, 9.0))
        assertTrue(s.arms.all { it.seen })
        assertTrue("${s.arms[0].tipAt}", window.contains(s.arms[0].tipAt))
    }

    @Test fun aFingerTakesTheMiddleOrAnArmAlongItsWholeLength() {
        val s = stage(pane, GizmoMode.MOVE, pose(20.0, 25.0))
        val c = s.arms.first { it.grip.kind == Grip.Kind.FREE }.tipAt
        assertEquals("move", s.under(c + Offset(6f, -8f), 27 * dp))
        for (a in s.arms.filter { it.grip.kind == Grip.Kind.ARROW }) for (t in listOf(0.5f, 0.8f, 1f)) assertEquals(a.grip.handle.key, s.under(a.footAt + (a.tipAt - a.footAt) * t, 27 * dp))
        assertNull(s.under(c + Offset(0f, 300f), 27 * dp))
        // Face on the only way of a wall points at the eye: its middle still takes it.
        val face = stage(wall, GizmoMode.MOVE, pose(0.0, 1.0))
        assertEquals("push", face.under(face.placeOf("push")!!, 27 * dp))
    }

    @Test fun aWallTurnsWithTheFingerRoundTheRing() {
        for (yaw in listOf(0.0, 130.0)) for (deg in listOf(20.0, 45.0, 100.0, -60.0)) {
            val p = pose(yaw, 50.0)
            val s = stage(wall, GizmoMode.TURN, p)
            val see = sight(lens(p))
            val start = s.ringAt[7]!!
            assertEquals("turn", s.under(start, 27 * dp))
            val (from, ring) = s.hold("turn", start)!!
            assertNotNull(ring)
            val held = HandleHold(wall.handles.first { it.shape == "TURN" }, { 0.0 }, { false }, { 0.0 }, see, camera.eye(p), dp, from, ring)
            // Where a wall turned by so much comes to: the engine's direction from x towards z, seen in the mirror of the picture.
            val r = from - s.centre
            fun turned(d: Double): Vec3 { val m = ModelFrame.point(r.x, r.y, r.z); val a = d * PI / 180; return s.centre + ModelFrame.point(m.x * cos(a) - m.z * sin(a), m.y, m.x * sin(a) + m.z * cos(a)) }
            for (k in 1..10) held.move(see.at(turned(deg * k / 10))!! - start)
            assertEquals("yaw $yaw", deg, held.values().getValue("rotation"), 1.6)
            assertTrue("the mark goes along", (held.point - turned(deg)).length < 0.1 * r.length)
        }
    }

    @Test fun upIsSteeperOnEitherSideOfARoof() {
        val p = pose(75.0, 15.0)
        val s = stage(roof, GizmoMode.TURN, p)
        val see = sight(lens(p))
        assertTrue(s.sided && s.ringAt.any { it == null })
        val handle = roof.handles.first { it.shape == "TURN" }
        for (i in listOf(0, HandleStage.ROUND / 2)) {
            val (from, ring) = s.hold("turn", s.ringAt[i]!!)!!
            val held = HandleHold(handle, { 35.0 }, { false }, { 0.0 }, see, camera.eye(p), dp, from, ring)
            held.move(Offset(0f, -60f))
            assertTrue("${held.values()}", held.values().getValue("pitch") > 40)
            held.move(Offset(0f, 60f))
            assertTrue(held.values().getValue("pitch") < 30)
        }
    }

    @Test fun aSideIsPulledFromTheMiddleByAsMuchAsTheFingerGoes() {
        val p = pose(25.0, 30.0)
        val s = stage(wall, GizmoMode.SIZE, p)
        val see = sight(lens(p))
        val (from, ring) = s.hold("end", s.placeOf("end")!!)!!
        assertNull(ring)
        val held = HandleHold(wall.handles[2], { 0.0 }, { false }, { 0.0 }, see, camera.eye(p), dp, from, ring)
        held.move(see.at(from + Vec3(0.8, 0.0, 0.0))!! - see.at(from)!!)
        assertEquals(0.8, held.values().getValue("offsetEnd"), 0.03)
        assertTrue("the edge goes, not only the arm", abs((held.edge - ModelFrame.point(wall.handles[2].at)).x - 0.8) < 0.03)
    }
}
