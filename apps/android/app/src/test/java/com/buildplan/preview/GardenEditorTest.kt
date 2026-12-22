package com.buildplan.preview

import androidx.compose.ui.geometry.Offset
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.camera.OrbitCamera
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.ui.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random

/** One visit to the garden editor, the touch that means a plant, and how a plant moves. */
class GardenEditorTest {
    private val scene = TestScenes.scene("marcowki-c-v35501")
    private val lot = Garden.build(scene, Plot.preset(scene.bounds))!!
    private fun session(bed: PlantBed = lot.plants) = GardenSession(lot.ground, bed, lot.scenery.planting)
    private fun sound(s: GardenSession) {
        for (p in s.bed.plants) assertTrue("$p", lot.ground.allows(p, s.bed.plants))
        assertEquals(s.bed.plants.size, s.bed.plants.map { it.seed }.toSet().size)
        assertTrue(s.bed.plants.size <= PlantBed.LIMIT)
    }

    @Test fun aPlantIsCarriedAndOnlyItsPlaceChanges() {
        val s = session()
        val p = s.bed.plants.first()
        s.grab(p.seed)
        assertEquals(p.seed, s.chosen)
        s.carry(p.x + 0.5, p.z, false)
        assertEquals("nothing is rebuilt while it is carried", lot.plants, s.bed)
        s.drop()
        assertNull(s.held)
        assertTrue(hypot(s.bed[p.seed]!!.x - p.x - 0.5, s.bed[p.seed]!!.z - p.z) < 1.0)
        assertEquals(lot.plants.plants.drop(1), s.bed.plants.drop(1))
        s.undo()
        assertEquals(lot.plants, s.bed)
        assertFalse(s.canUndo)
    }

    @Test fun droppedInTheHouseItStandsBesideAndSaysSo() {
        val s = session()
        val p = s.bed.plants.first()
        s.grab(p.seed)
        s.carry(0.0, 0.0, false)
        assertFalse(s.held!!.allowed)
        s.drop()
        assertEquals(R.string.garden_beside, s.notice)
        assertTrue(lot.ground.allows(s.bed[p.seed]!!, s.bed.plants))
        s.grab(p.seed)
        s.carry(500.0, 0.0, false)
        assertFalse(s.held!!.allowed)
        s.letGo()
        assertNull(s.held)
        sound(s)
    }

    @Test fun theBasketTakesAPlantAndForgetsOneThatWasNeverPlanted() {
        val s = session()
        val p = s.bed.plants[2]
        s.grab(p.seed)
        s.carry(p.x, p.z, true)
        s.drop()
        assertNull(s.bed[p.seed])
        assertNull(s.chosen)
        s.undo()
        assertEquals(lot.plants, s.bed)
        assertTrue(s.bring(PlantKind.ROSE, 9.0, 9.0))
        assertTrue(s.fresh)
        s.carry(9.0, 9.0, true)
        s.drop()
        assertEquals(lot.plants, s.bed)
        assertFalse(s.canUndo)
    }

    @Test fun everyKindCanBeAddedByATapGrownTurnedAndTakenBack() {
        for (kind in PlantKind.entries) {
            val s = session()
            assertTrue(s.add(kind, 0.0, 8.0))
            val p = s.plant!!
            assertEquals(kind, p.kind)
            s.size(1.4); s.size(1.5)
            assertEquals(1.5, s.plant!!.size, 0.0)
            s.sized()
            assertEquals(1.5, s.plant!!.size, 0.0)
            s.turn(30.0)
            assertEquals((p.turnDeg + 30).mod(360.0), s.plant!!.turnDeg, 0.0)
            s.duplicate()
            assertTrue(s.chosen != p.seed && s.plant!!.kind == kind && s.plant!!.size == 1.5)
            sound(s)
            // One step each, however long the slider was held.
            repeat(4) { s.undo() }
            assertEquals(kind.name, lot.plants, s.bed)
        }
    }

    @Test fun aTapOnThePaletteLeavesRoomForTheCrown() {
        val s = session(PlantBed())
        repeat(6) { assertTrue(s.add(PlantKind.LEAFY, 0.0, 9.0)) }
        val p = s.bed.plants
        for (i in p.indices) for (j in 0 until i) assertTrue(hypot(p[i].x - p[j].x, p[i].z - p[j].z) > 0.8 * (p[i].spread + p[j].spread))
    }

    @Test fun theGardenIsFullAtItsLimitAndSaysSo() {
        val s = session(PlantBed())
        while (!s.full) assertTrue(s.add(PlantKind.MUSHROOMS, 0.0, 8.0))
        assertEquals(PlantBed.LIMIT, s.bed.plants.size)
        assertFalse(s.add(PlantKind.ROSE, 0.0, 8.0))
        assertEquals(R.string.garden_full, s.notice)
        assertFalse(s.bring(PlantKind.ROSE, 0.0, 8.0))
        assertNull(s.held)
        s.duplicate()
        assertEquals(PlantBed.LIMIT, s.bed.plants.size)
        s.remove()
        assertTrue(s.add(PlantKind.ROSE, 0.0, 8.0))
        sound(s)
    }

    @Test fun theDefaultGardenComesBackAndCanBeUndone() {
        val s = session()
        assertTrue(s.isWild)
        s.add(PlantKind.BENCH, 0.0, 8.0)
        s.choose(s.bed.plants.first().seed)
        s.remove()
        val own = s.bed
        assertFalse(s.isWild)
        s.restore()
        assertTrue(s.isWild)
        s.undo()
        assertEquals(own, s.bed)
    }

    @Test fun aLongRandomVisitStaysSoundAndTheWayBackIsWhole() {
        val rnd = Random(11)
        val s = session()
        val seen = ArrayList<PlantBed>()
        repeat(250) {
            val before = s.bed
            when (rnd.nextInt(8)) {
                0, 1 -> s.add(PlantKind.entries.random(rnd), rnd.nextDouble(-20.0, 20.0), rnd.nextDouble(-20.0, 20.0))
                2, 3 -> s.bed.plants.randomOrNull(rnd)?.let { s.grab(it.seed); s.carry(rnd.nextDouble(-25.0, 25.0), rnd.nextDouble(-25.0, 25.0), rnd.nextInt(9) == 0); s.drop() }
                4 -> { s.chooseNext(rnd.nextInt(-1, 2)); s.turn(45.0) }
                5 -> { s.chooseNext(1); s.size(rnd.nextDouble(0.1, 3.0)); s.sized() }
                6 -> { s.chooseNext(1); s.nudge(0.5, -0.5) }
                else -> { s.chooseNext(-1); if (rnd.nextBoolean()) s.remove() else s.duplicate() }
            }
            sound(s)
            if (s.bed != before) seen += before
        }
        while (s.canUndo) { s.undo(); assertEquals(seen.removeLast(), s.bed) }
        assertEquals(PlantBed.decode(s.bed.encode()), PlantBed.decode(PlantBed.decode(s.bed.encode())!!.encode()))
    }

    @Test fun aTouchMeansThePlantUnderIt() {
        val camera = OrbitCamera(scene.bounds)
        val g = lot.ground
        val bed = session(PlantBed()).apply { add(PlantKind.LEAFY, 9.0, 9.0); add(PlantKind.ROSE, -9.0, 9.0); add(PlantKind.HEDGE, 0.0, 10.0) }.bed.plants
        for (yaw in listOf(0.0, 35.0, 160.0, 290.0)) {
            val pose = camera.home().copy(yawDeg = yaw, pitchDeg = 56.0, distance = 45.0)
            val view = SceneProjection(camera, pose, 1080, 2200, ContentInsets(bottom = 600))
            fun screen(x: Double, y: Double, z: Double) = view.project<Offset?>(Vec3(g.centreX + x, g.groundY + y, g.centreZ + z), { null }) { a, b -> Offset(a, b) }
            for (p in bed) {
                val hit = GardenPick.at(screen(p.x, p.height * 0.5, p.z)!!, bed, 63f, ::screen)!!
                assertEquals(p.seed, hit.seed)
                assertEquals(p.height * 0.5, hit.height, p.height * 0.12 + 0.05)
                // A small plant can be taken 48 dp across.
                assertEquals(p.seed, GardenPick.at(screen(p.x, 0.0, p.z)!! + Offset(45f, 0f), bed, 63f, ::screen)?.seed)
                assertNull(GardenPick.at(screen(p.x, 0.0, p.z)!!, bed, 63f, ::screen) { true })
            }
            assertNull(GardenPick.at(Offset(-500f, -500f), bed, 63f, ::screen))
        }
        val wall = listOf(com.buildplan.preview.math.Bounds(Vec3(-1.0, 0.0, -1.0), Vec3(1.0, 3.0, 1.0)))
        assertTrue(GardenPick.behind(Vec3(0.0, 1.5, 9.0), Vec3(0.0, 1.0, -5.0), wall))
        assertFalse(GardenPick.behind(Vec3(0.0, 1.5, 9.0), Vec3(0.0, 1.0, 5.0), wall))
        assertFalse(GardenPick.behind(Vec3(0.0, 9.0, 9.0), Vec3(0.0, 1.0, -9.0), wall.map { it.copy(max = Vec3(1.0, 3.0, 1.0)) }))
    }

    @Test fun aPlantComesToRestExactlyWhereItWasPutAndThenNothingRuns() {
        val p = Plant(PlantKind.APPLE, 3.0, 4.0, 1.1, 20.0, 5)
        val body = PlantBody(p, new = true)
        fun rest(): Int { var n = 0; while (body.step(16, false)) assertTrue("${++n} steps", n < 200); return n }
        assertTrue(rest() > 10)
        val m = FloatArray(16)
        body.place(0.5, 10.0, -10.0, m)
        assertEquals(13f, m[12], 0f); assertEquals(0.5f, m[13], 0f); assertEquals(-6f, m[14], 0f); assertEquals(1.1f, m[5], 1e-6f)
        body.put(p, HeldPlant(p))
        rest()
        body.place(0.5, 10.0, -10.0, m)
        assertTrue("lifted", m[13] > 0.6f)
        val to = p.copy(x = 6.0)
        body.put(to, HeldPlant(to, allowed = false))
        repeat(5) { body.step(16, false) }
        assertTrue("on its way, a little late", body.x in 3.5..6.0)
        val home = p.copy(x = 5.0)
        body.put(home, null)
        var low = 9f
        while (body.step(16, false)) { body.place(0.5, 10.0, -10.0, m); low = min(low, m[5]) }
        assertTrue("it lands with a squash: $low", low in 0.85f..1.05f)
        body.place(0.5, 10.0, -10.0, m)
        assertEquals(15f, m[12], 0f); assertEquals(0.5f, m[13], 0f); assertEquals(1.1f, m[5], 1e-6f)
        assertFalse(body.step(16, false))
        body.remove()
        rest()
        assertTrue(body.over)
        // Reduced motion: there at once.
        val still = PlantBody(p, new = true)
        assertTrue(still.step(16, true)); assertFalse(still.step(16, true)); assertEquals(1.0, still.shown, 0.0)
    }

    @Test fun theDogWalksRoundWhatIsPlantedOnItsRun() {
        val dog = lot.scenery.items.first { it.kind == SceneryKind.DOG }
        val g = lot.ground
        var bed = PlantBed()
        for (k in 0..9) {
            val at = Scenery.placementAt(dog, k * 4_000L)
            lot.ground.nearest(Plant(PlantKind.LEAFY, at.x - g.centreX, at.z - g.centreZ, seed = k + 1).snapped(), bed.plants, 1.0)?.let { bed = bed.with(it) }
        }
        val solids = DogWay.solids(bed, lot.scenery)
        var bowed = 0
        var last: SceneryPlacement? = null
        for (t in 0L..60_000L step 33) {
            val base = Scenery.placementAt(dog, t)
            val at = DogWay.around(dog.motion, base, Scenery.placementAt(dog, t + 60), g.centreX, g.centreZ, solids)
            if (at.x != base.x) bowed++
            for (p in bed.plants) assertTrue("through $p", hypot(at.x - g.centreX - p.x, at.z - g.centreZ - p.z) > p.kind.foot * 0.8)
            last?.let { assertTrue("no jump at $t: ${hypot(at.x - it.x, at.z - it.z)}", hypot(at.x - it.x, at.z - it.z) < 0.25) }
            last = at
        }
        assertTrue("$bowed", bowed > 50)
        assertEquals(Scenery.placementAt(dog, 5_000L), DogWay.around(dog.motion, Scenery.placementAt(dog, 5_000L), Scenery.placementAt(dog, 5_060L), g.centreX, g.centreZ, FloatArray(0)))
    }
}
