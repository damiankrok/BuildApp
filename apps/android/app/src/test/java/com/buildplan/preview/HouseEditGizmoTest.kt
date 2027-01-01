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
        // OWNER (1441): "gizmo nie zawsze się całe pokazuje" – where it is fastened it goes by its free ends, both of them.
        assertEquals(listOf("push" to true, "start" to false, "end" to false, "top" to false), moves.filter { it.kind == Grip.Kind.ARROW }.map { it.handle.key to it.lone })
        assertEquals(listOf("start", "end", "top"), Gizmo.grips(wall, true, GizmoMode.SIZE).filter { it.kind == Grip.Kind.SIZE }.map { it.handle.key })
        assertEquals(listOf(Grip.Kind.FREE, Grip.Kind.ARROW, Grip.Kind.ARROW, Grip.Kind.TILE, Grip.Kind.GHOST), Gizmo.grips(pane, true, GizmoMode.MOVE).map { it.kind })
        assertEquals("the whole roof is lifted by one arrow, whichever eave says it", listOf("a:eaveHeight", "a:edgeA", "b:edgeB"), Gizmo.grips(roof, true, GizmoMode.MOVE).filter { it.kind == Grip.Kind.ARROW }.map { it.handle.key })
        assertEquals("steeper is the ridge's own arm", listOf("a:edgeA", "b:edgeB", "ridge"), Gizmo.grips(roof, true, GizmoMode.SIZE).filter { it.kind == Grip.Kind.SIZE }.map { it.handle.key })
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
                if (see.at(c)?.let(window.deflate(265f)::contains) != true) continue
                assertEquals("it stays in the middle", 0.0, (s.centre - c).length, 1e-6)
                for (a in s.arms) {
                    if (a.grip.kind == Grip.Kind.TILE) continue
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
        assertTrue(s.arms.all { it.seen || it.grip.kind == Grip.Kind.TILE })
        // OWNER (1441): the whole of it, not its middle only.
        for (a in s.arms.filter { it.seen }) assertTrue("${a.grip.handle.key} ${a.tipAt}", window.inflate(12 * dp).contains(a.tipAt))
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

    /** OWNER (1441): "gizmo jak w blenderze lub ue5, tak można np. złapać dwie strony naraz". */
    @Test fun aTileBetweenTwoArmsGoesAlongBothAtOnce() {
        for (yaw in listOf(20.0, 60.0, 160.0, 235.0)) for ((sheet, mode) in listOf(pane to GizmoMode.MOVE, wall to GizmoMode.SIZE, roof to GizmoMode.SIZE)) {
            val p = pose(yaw, 28.0)
            val see = sight(lens(p))
            val s = HandleStage().also { it.lay(Gizmo.grips(sheet, true, mode), Gizmo.middle(sheet, true), lens(p), window, null, Vec3.ZERO, dp, camera.eye(p)) }
            val tiles = s.arms.filter { it.grip.kind == Grip.Kind.TILE && it.seen }
            assertTrue("$yaw ${sheet.kind}", tiles.isNotEmpty())
            assertEquals("one between two lines", tiles.size, tiles.map { a -> a.grip.both!!.let { setOf(it.first.tint, it.second.tint) } }.distinct().size)
            for (a in tiles) {
                val key = a.grip.handle.key
                assertEquals(key, s.under(a.tipAt, 27 * dp))
                val of = Gizmo.handle(sheet, key)!!
                assertEquals(a.grip.handle.axes, of.axes)
                val held = HandleHold(of, { 1.0 }, { false }, { 0.0 }, see, camera.eye(p), dp, s.hold(key, a.tipAt)!!.first)
                assertEquals(2, held.ways.size)
                // Under the finger wherever it goes: 40 cm one way and 30 the other.
                val to = held.from + held.ways[0].way * 0.4 + held.ways[1].way * 0.3
                held.move(see.at(to)!! - a.tipAt, magnet = false)
                assertEquals("$yaw $key", 0.4, held.places[0].drawn, 0.03)
                assertEquals("$yaw $key", 0.3, held.places[1].drawn, 0.03)
                assertEquals(held.ways.map { it.param }.toSet(), held.values().keys)
            }
        }
    }

    @Test fun allThreeWaysAreAlwaysSeenAndOneThatCannotBeGoneIsNotTaken() {
        for (sheet in listOf(wall, pane, roof)) for (mode in listOf(GizmoMode.MOVE, GizmoMode.SIZE)) {
            val grips = Gizmo.grips(sheet, true, mode).filter { it.way.length > 0.5 }
            for (w in listOf(Vec3(1.0, 0.0, 0.0), Vec3.UP, Vec3(0.0, 0.0, 1.0))) assertTrue("${sheet.kind} $mode $w", grips.any { abs(it.way dot w) > 0.9 })
        }
        val s = stage(pane, GizmoMode.MOVE, pose(40.0, 30.0))
        val stub = s.arms.single { it.grip.kind == Grip.Kind.GHOST }
        assertTrue(stub.seen)
        assertTrue(s.under(stub.tipAt, 27 * dp)?.startsWith("ghost") != true)
    }

    private fun solid(vararg corners: List<Vec3>): com.buildplan.preview.scene.SceneObject {
        val p = corners.toList().flatten().flatMap { listOf(it.x.toFloat(), it.y.toFloat(), it.z.toFloat()) }.toFloatArray()
        return com.buildplan.preview.scene.SceneObject("o", "wallPanel", null, p, FloatArray(p.size / 3 * 4), emptyList(), com.buildplan.preview.math.Bounds(Vec3(0.0, 0.0, 0.0), Vec3(6.0, 5.0, 1.0)), p.size / 9, null)
    }

    /** OWNER (1441): "aby można było wybrać i edytować każdą powierzchnię płaską, nawet nowo powstałą". */
    @Test fun theFlatSideUnderTheFingerIsFoundWholeAndFoundAgainAfterAChange() {
        fun v(x: Double, z: Double, y: Double) = Vec3(x, y, z)
        // Seen from below: a strip in three pieces that do not share their corners, a step beside it, and a side.
        fun foot(y: Double) = arrayOf(
            listOf(v(0.0, 0.0, y), v(2.0, 0.0, y), v(2.0, 1.0, y)), listOf(v(0.0, 0.0, y), v(2.0, 1.0, y), v(0.0, 1.0, y)),
            listOf(v(2.0, 0.2, y), v(3.0, 0.2, y), v(2.0, 0.8, y)),
            listOf(v(5.0, 0.0, y), v(6.0, 0.0, y), v(6.0, 1.0, y)),
            listOf(v(0.0, 0.0, y + 3), v(2.0, 0.0, y + 3), v(2.0, 1.0, y + 3)),
            listOf(v(0.0, 0.0, y), v(0.0, 0.0, y + 3), v(2.0, 0.0, y)),
        )
        val ray = com.buildplan.preview.camera.TapRay.Ray(Vec3(1.0, -5.0, 0.5), Vec3(0.0, 1.0, 0.0))
        val f = com.buildplan.preview.ui.edit.FlatFace.under("o", solid(*foot(3.0)), ray)!!
        assertEquals("out of the thing, towards the eye", -1.0, f.normal.y, 1e-6)
        assertEquals("the three that hold together", 3, f.pieces.size)
        assertEquals(0.0, (f.point - Vec3(1.0, 3.0, 0.5)).length, 1e-6)
        // Round it once, without the lines inside: the strip's four sides and the two free ones of the triangle, the strip's side cut by it.
        val long = f.border.chunked(2).sumOf { (a, b) -> (b - a).length }
        assertEquals(2 + 1 + 2 + 0.4 + 1.0 + kotlin.math.hypot(1.0, 0.6), long, 0.02)
        val next = f.again(solid(*foot(2.26)), Vec3(0.0, -0.74, 0.0))!!
        assertEquals(2.26, next.point.y, 1e-6)
        assertEquals(3, next.pieces.size)
        assertEquals("found without being told how far it went too", 2.26, f.again(solid(*foot(2.26)))!!.point.y, 1e-6)
        assertNull("beside it there is nothing", com.buildplan.preview.ui.edit.FlatFace.under("o", solid(*foot(3.0)), com.buildplan.preview.camera.TapRay.Ray(Vec3(9.0, -5.0, 0.5), Vec3(0.0, 1.0, 0.0))))
    }

    @Test fun aFlatSideIsPulledByWhatStandsInItOrCarriesTheThing() {
        fun face(at: BundleVec3, n: Vec3) = com.buildplan.preview.ui.edit.FlatFace("w", ModelFrame.point(at), n, emptyList(), emptyList())
        fun key(at: BundleVec3, n: Vec3) = Gizmo.facing(wall, true, face(at, n))?.handle?.key
        assertEquals("face|top", key(at(dx = 1.0, dy = 1.3), Vec3.UP))
        assertEquals("face|end", key(at(2.0, 0.5), Vec3(1.0, 0.0, 0.0)))
        assertEquals("face|push", key(at(1.0, 0.5), Vec3(0.0, 0.0, 1.0)))
        assertNull("its foot stands on the floor", key(at(dy = -1.3), Vec3.UP * -1.0))
        assertEquals(wall.handles.first { it.key == "top" }.axes, Gizmo.handle(wall, "face|top")!!.axes)
        // Taken where the finger was, not in the middle.
        val p = pose(30.0, 35.0)
        val g = Gizmo.facing(wall, true, face(at(dx = 1.0, dy = 1.3), Vec3.UP))!!
        val s = HandleStage().also { it.lay(Gizmo.grips(wall, true, GizmoMode.MOVE) + g, Gizmo.middle(wall, true), lens(p), window, null, Vec3.ZERO, dp, camera.eye(p)) }
        assertEquals("face|top", s.under(sight(lens(p)).at(g.own!!)!!, 27 * dp))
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

    @Test fun aWayHasItsColourOnEveryThing() {
        fun tints(s: EditSheet) = Gizmo.grips(s, true, GizmoMode.SIZE).filter { it.kind == Grip.Kind.SIZE }.associate { it.handle.key to it.tint }
        val sides = EditSheet("leg", "FRAME_LEG", handles = listOf(
            EditHandle("front", "SIDE", at(dz = -0.5), listOf(axis("depth", 0.0, 0.0, -1.0))),
            EditHandle("inner", "SIDE", at(-0.3), listOf(axis("width", -1.0, 0.0, 0.0))),
        ))
        // whichever the engine names first: a beam's length and a leg's width go the same way and look the same
        assertEquals(mapOf("front" to Grip.Tint.ACROSS, "inner" to Grip.Tint.ALONG), tints(sides))
        assertEquals(tints(sides), tints(sides.copy(handles = sides.handles.reversed())))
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
