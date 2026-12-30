package com.buildplan.preview

import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostPlan
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.costs.RoomRef
import com.buildplan.preview.costs.RoomShare
import com.buildplan.preview.costs.RoomTable
import com.buildplan.preview.costs.SceneLevelRef
import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.FenceLine
import com.buildplan.preview.presentation.Garden
import com.buildplan.preview.presentation.IslandSky
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.PlotShape
import com.buildplan.preview.presentation.ScenePresentation
import com.buildplan.preview.progress.ProgressSession
import com.buildplan.preview.progress.StageProjection
import com.buildplan.preview.render.HouseChange
import com.buildplan.preview.render.Lease
import com.buildplan.preview.scene.BundleBounds
import com.buildplan.preview.scene.BundleMesh
import com.buildplan.preview.scene.BundleParser
import com.buildplan.preview.scene.BundleResult
import com.buildplan.preview.scene.BundleScene
import com.buildplan.preview.scene.BundleStats
import com.buildplan.preview.scene.BundleVec3
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneBundle
import com.buildplan.preview.scene.ViewerState
import com.buildplan.preview.scene.VisibilityMode
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One house in two versions, on every scene the app ships: what stays on the GPU, and what of the surroundings, the
 * view and the owner's own records goes over to the new one. The second version is made here from the first one's
 * meshes, by a rule that knows no house: everything within reach of one side is drawn out by a metre, a window is
 * taken away and an object is added.
 */
class HouseSwapTest {
    private val keys = TestScenes.houses

    private fun edited(from: SceneBundle, taken: String?, grow: Double): SceneBundle {
        val edge = from.scene.bounds!!.max.x
        val moved = from.scene.meshes.filter { it.objectId != taken }.map { m -> m.with { x, _, _ -> if (x > edge - 1.2) x + grow else x } }
        val extra = moved.first { it.objectKind == "wall" && it.triangleCount > 4 }.let { w -> w.with("added-1") { x, _, _ -> x } }
        val all = moved + extra
        val xs = all.flatMap { m -> (0 until m.positions.size step 3).map { m.positions[it] } }
        val b = from.scene.bounds!!
        return SceneBundle(from.schema, from.schemaVersion, from.generatedFrom,
            BundleScene(from.scene.modelId, all, from.scene.diagnostics, BundleBounds(BundleVec3(minOf(b.min.x, xs.min()), b.min.y, b.min.z), BundleVec3(xs.max(), b.max.y, b.max.z)),
                BundleStats(all.sumOf { it.triangleCount }, all.size, all.map { it.objectId }.distinct().size)),
            from.levels, from.objects.filter { it.id != taken }, from.materials, from.styling, "edited").also {
            assertTrue((BundleParser.validate(it) as? BundleResult.Failure)?.message ?: "", BundleParser.validate(it) is BundleResult.Ok)
        }
    }

    private fun BundleMesh.with(id: String = objectId, x: (Double, Double, Double) -> Double) = BundleMesh(id, objectKind, part, levelId, solidId, hostWallId, hostRoofId, openingId, structural, materialId,
        semanticGroup, triangleCount, DoubleArray(positions.size) { i -> if (i % 3 == 0) x(positions[i], positions[i + 1], positions[i + 2]) else positions[i] }, motion)

    private inner class House(key: String, grow: Double = 1.0, plot: String? = null) {
        val bundle = TestScenes.bundle(key)
        val before = ModelScene.from(bundle, key, "t", "s")
        val taken = before.objects.first { it.kind == "window" && it.hasGeometry }.id
        val after = ModelScene.from(edited(bundle, taken, grow), key, "t", "s", before.site)
        val old = ScenePresentation.of(before, savedPlot = plot)
        val new = ScenePresentation.of(after, savedPlot = plot)
        val change = HouseChange(before, old, after, new)
    }

    private val houses by lazy { keys.associateWith { House(it) } }

    @Test fun `a house read twice is the same house to the last mesh`() {
        for (key in keys) {
            val a = houses.getValue(key).before
            val b = TestScenes.scene(key)
            val c = HouseChange(a, houses.getValue(key).old, b, ScenePresentation.of(b))
            assertEquals(b.renderableObjectIds, c.sameMesh)
            assertEquals(c.presentation.coverByObject.keys, c.sameCover)
            assertEquals(emptySet<String>(), c.touched)
            assertTrue(c.sameBox && c.sameYard && c.sameDetails && c.sameFlues)
            assertEquals(c.presentation.exterior.circuits.toSet(), c.sameLamps)
        }
    }

    /** OWNER (1437): paint is seen at once: what a coat of it cannot have changed is not worked out again. */
    @Test fun `a repainted house is the one that would have been worked out anew`() {
        for ((key, h) in houses) {
            val paved = h.before.objects.filter { it.kind == "terrace" }.flatMap { o -> o.parts.mapNotNull { it.materialId } }.toSet()
            val roofs = h.before.objects.flatMap { o -> o.parts.filter { it.part in com.buildplan.preview.presentation.RoofCover.COVERED_PARTS }.mapNotNull { it.materialId } }.toSet()
            fun coat(finish: Boolean) = SceneBundle(h.bundle.schema, h.bundle.schemaVersion, h.bundle.generatedFrom, h.bundle.scene, h.bundle.levels, h.bundle.objects, h.bundle.materials.map { m ->
                if (m.id in paved || m.finishClass?.startsWith("TIMBER") == true) m.copy(color = "#445566")
                else m.copy(color = "#778899", finishClass = if (!finish) m.finishClass else if (m.id in roofs) "METAL" else "BRICK")
            }, h.bundle.styling, "painted")
            for (finish in listOf(false, true)) {
                val to = ModelScene.from(coat(finish), key, "t", "s", h.before.site)
                val quick = ScenePresentation.repainted(h.old, h.before, to, null)
                assertNotNull("$key $finish", quick)
                val full = ScenePresentation.of(to)
                val c = HouseChange(to, full, to, quick!!)
                assertEquals(to.renderableObjectIds, c.sameMesh)
                assertEquals("$key $finish: the covering", full.coverByObject.keys, c.sameCover)
                assertEquals(full.coverByObject.keys, quick.coverByObject.keys)
                assertTrue(c.sameYard && c.sameDetails && c.sameFlues)
                assertEquals(full.exterior.circuits.toSet(), c.sameLamps)
                assertTrue(full.facadeLightmap?.rgba.contentEquals(quick.facadeLightmap?.rgba))
                assertTrue(full.roomField?.cells.contentEquals(quick.roomField?.cells))
                assertEquals(full.edges.segmentCount, quick.edges.segmentCount)
            }
            assertNull("$key: another shape", ScenePresentation.repainted(h.old, h.before, h.after, null))
        }
    }

    /** OWNER (1437): the old coat seen under the fresh one is the one that was there, in whatever order the parts come. */
    @Test fun `a part is known by where it lies`() {
        var several = 0
        for ((_, h) in houses) for (o in h.before.objects) {
            val mixed = com.buildplan.preview.scene.SceneObject(o.id, o.kind, o.levelId, o.positions, o.tangents, o.parts.reversed(), o.bounds, o.triangleCount, o.metadata)
            for (p in o.parts) {
                val found = o.partBefore(p, mixed)!!
                if (found === p) { if (o.parts.count { it.part == p.part } > 1) several++; continue }
                // Two coats in one place: either is right.
                assertEquals("${o.id} ${p.part}", p.part, found.part)
                assertTrue("${o.id} ${p.materialId} for ${found.materialId}", o.partBefore(p, o)?.materialId == found.materialId)
            }
        }
        assertTrue("$several", several > 10)
    }

    @Test fun `only what an edit reaches is uploaded again`() {
        for ((key, h) in houses) {
            val c = h.change
            assertTrue("$key: most of the house stays on the card", c.sameMesh.size > 0.5 * h.after.objects.size)
            assertTrue("$key: something moved", c.touched.size > 1)
            assertTrue(h.taken in c.touched)
            assertFalse("added-1" in c.sameMesh)
            for (o in h.after.objects) {
                val was = h.before.objectById(o.id)
                val stays = was != null && was.positions.contentEquals(o.positions)
                if (o.id in c.sameMesh) assertTrue("$key ${o.id}", stays) else if (stays) {
                    // a wall trimmed under a roof, or laid in pieces, is more than its positions; and an end that stood
                    // against a neighbour is seen once the neighbour has gone (Buried)
                    assertTrue("$key ${o.id}", h.new.joins.aligned[o.id] != null || h.old.joins.aligned[o.id] != null || h.new.pieces[o.id] != null || was!!.sameSurface(o))
                }
            }
            assertEquals("nothing is both kept and gone", emptySet<String>(), c.touched intersect (c.sameMesh - c.presentation.coverByObject.keys))
        }
    }

    @Test fun `the plot, the island and the garden stay where they were`() {
        for ((key, h) in houses) {
            val a = h.old.garden!!
            val b = h.new.garden!!
            assertFalse(h.before.bounds == h.after.bounds)
            assertEquals(key, a.spec, b.spec)
            assertEquals(key, a.scenery.centreX, b.scenery.centreX, 0.0)
            assertEquals(key, a.scenery.centreZ, b.scenery.centreZ, 0.0)
            assertEquals(key, a.scenery.groundY, b.scenery.groundY, 0.0)
            assertEquals("the same rock: the renderer asks for it by the plot and the span", IslandSky.span(a.spec, h.before.site.radius), IslandSky.span(b.spec, h.after.site.radius))
            // every plant stands where it stood, or where the grown house has left it room
            val moved = b.plants.plants.filter { p -> a.plants[p.seed]?.let { it.x != p.x || it.z != p.z } == true }
            assertTrue("$key: ${moved.size} of ${a.plants.plants.size} plants stepped aside", moved.size <= a.plants.plants.size / 3)
            for (p in b.plants.plants) assertTrue("$key: $p", b.ground.allows(p))
        }
    }

    @Test fun `a saved garden gives way to the house and nothing else`() {
        val h = houses.getValue(keys.first())
        val a = h.old.garden!!
        // one shrub right where the wall is going to stand, one far from it
        val edge = h.before.bounds.max.x - a.scenery.centreX
        val saved = a.ground.settle(com.buildplan.preview.presentation.PlantBed(listOf(
            com.buildplan.preview.presentation.Plant(com.buildplan.preview.presentation.PlantKind.SHRUB, edge + 0.9, 0.0, seed = 1),
            com.buildplan.preview.presentation.Plant(com.buildplan.preview.presentation.PlantKind.SHRUB, -a.spec.west + 1.5, a.spec.front - 1.5, seed = 2))))
        val b = Garden.build(h.after, a.spec, saved = saved)!!
        assertEquals(saved[2], b.plants[2])
        assertFalse(saved[1] == b.plants[1])
        assertTrue(b.ground.allows(b.plants[1]!!))
    }

    @Test fun `a fence that stood against the wall moves out with it`() {
        for (key in keys) {
            val before = houses.getValue(key).before
            val line = FenceLine(before)
            val tight = (0..3).fold(Plot.preset(before.bounds)) { p, e -> line.set(p, e, 0.4) }
            val h = House(key, grow = 1.0, plot = tight.encode())
            val spec = h.new.garden!!.spec
            assertTrue("$key: inside its own fence", h.after.objects.filter { it.kind == "wall" && it.levelId == h.after.groundLevelId }.all { o ->
                val c = h.after.site.center
                spec.inside(o.bounds.min.x - c.x, o.bounds.min.z - c.z) && spec.inside(o.bounds.max.x - c.x, o.bounds.max.z - c.z)
            })
        }
        // a house grown past even the ready-made plots
        val b = houses.getValue(keys.first()).bundle
        val huge = ModelScene.from(edited(b, null, 40.0), "k", "t", "s", ModelScene.from(b, "k", "t", "s").bounds)
        for (shape in PlotShape.entries) {
            val p = FenceLine(huge).preset(shape)
            assertTrue("$shape", p.inside(huge.bounds.max.x - 2 - huge.site.center.x, 0.0))
        }
    }

    @Test fun `an unedited house has the plot it always had`() {
        for (h in houses.values) for (shape in PlotShape.entries) assertEquals(Plot.preset(h.before.bounds, shape), FenceLine(h.before).preset(shape))
    }

    @Test fun `the view goes over`() {
        val h = houses.getValue(keys.first())
        val wall = h.after.objects.first { it.kind == "wall" }.id
        val all = ViewerState(visibility = VisibilityMode.UPPER_ONLY, selectedObjectId = wall, isolatedObjectId = wall, grid = true)
        assertEquals(all, all.on(h.after))
        val gone = ViewerState(selectedObjectId = h.taken, isolatedObjectId = h.taken).on(h.after)
        assertNull(gone.selectedObjectId)
        assertNull(gone.isolatedObjectId)
        val flat = ModelScene(h.after.key, "", "", h.after.bundle, h.after.objects, h.after.levels.take(1), h.after.bounds, h.after.materials)
        assertEquals(VisibilityMode.ALL, all.on(flat).visibility)
    }

    @Test fun `the progress goes over and reads the new house`() {
        val h = houses.getValue(keys.first())
        val dir = java.io.File.createTempFile("progress", "").also { it.delete(); it.mkdirs() }
        try {
            val session = ProgressSession(h.before, com.buildplan.preview.progress.ProgressStore(dir)) { 1L }
            session.markDone(session.stages.first { it.stageKey == com.buildplan.preview.progress.ConstructionStageKey.WALLS }.stageId)
            val over = session.over(h.after, StageProjection(h.after))
            assertEquals(session.state, over.state)
            assertEquals(session.houseId, over.houseId)
            val stage = com.buildplan.preview.progress.ConstructionStageKey.WALLS
            assertTrue("added-1" in over.introducedAt(stage))
            assertFalse(over.introducedAt(com.buildplan.preview.progress.ConstructionStageKey.JOINERY).contains(h.taken))
            assertEquals("and saves as before", com.buildplan.preview.progress.EditOutcome.Saved, over.markDone(over.stages.first().stageId))
        } finally { dir.deleteRecursively() }
    }

    @Test fun `costs keep their rooms, grown, and their words when the room is gone`() {
        for (key in keys) {
            val h = houses.getValue(key)
            val table = RoomTable.of(TestScenes.index.first { it.key == key }.roomTable) ?: continue
            val delivered = CostPlan.of(FloorPlans.of(h.before), table)
            val grown = CostPlan.of(FloorPlans.of(h.after), table, delivered)
            for (r in grown.regions) {
                assertEquals("$key ${r.id}: the room it always was", delivered.region(r.id)!!.name, r.name)
                assertEquals(delivered.region(r.id)!!.storeyKey, r.storeyKey)
            }
            val lost = delivered.regions.first()
            val without = h.after.bundle.let { b -> SceneBundle(b.schema, b.schemaVersion, b.generatedFrom, BundleScene(b.scene.modelId, b.scene.meshes.filter { it.objectId != lost.id }, emptyList(), b.scene.bounds, b.scene.stats), b.levels, b.objects.filter { it.id != lost.id }, b.materials, b.styling, "x") }
            val plan = CostPlan.of(FloorPlans.of(ModelScene.from(without, key, "t", "s", h.before.site)), table, delivered)
            assertNull(plan.region(lost.id))
            val share = RoomShare(RoomRef("a-room-nobody-has", emptyList()), 10_000)
            assertEquals("kept as it was", listOf(share), plan.resolveShares(listOf(share)))
            assertNotNull(CostTargetChoices.of(table, h.after.levels.map { SceneLevelRef(it.index, it.label) }, plan))
        }
    }

    @Test fun `nothing is freed twice, too early or never`() {
        // The renderer's own arithmetic with numbers for buffers: every version leases what it draws with, shares what
        // is the same with the version before it, and lets go of the rest; some versions never make it to the screen.
        val alive = HashSet<Int>()
        var made = 0
        fun make() = Lease(made++.also { alive += it }) { assertTrue("freed twice", alive.remove(it)) }
        val random = Random(7)
        var standing: Map<String, Lease<Int>> = (0 until 60).associate { "o$it" to make() }
        fun next(): Map<String, Lease<Int>> = standing.keys.filter { random.nextInt(20) != 0 }.associateWith { id -> if (random.nextInt(4) == 0) make() else standing.getValue(id).share() } +
            (0 until random.nextInt(3)).associate { "n${made}-$it" to make() }
        repeat(300) { round ->
            val version = next()
            if (random.nextInt(5) == 0) version.values.forEach { it.release() } // overtaken before its frame
            else { standing.values.forEach { it.release() }; standing = version }
            assertEquals("round $round", standing.values.map { it.of }.toSet(), alive)
        }
        assertTrue("most were drawn with again", made < 300 * 60 / 2)
        standing.values.forEach { it.release() }
        assertTrue(alive.isEmpty())
    }
}
