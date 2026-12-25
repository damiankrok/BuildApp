package com.buildplan.preview

import com.buildplan.preview.PresentationFixtures.Mesh
import com.buildplan.preview.PresentationFixtures.Tris
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.CoverPlane
import com.buildplan.preview.presentation.RoofCover
import com.buildplan.preview.presentation.RoofCoverBatch
import com.buildplan.preview.presentation.RoofCoverSpec
import com.buildplan.preview.presentation.TileDrop
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.TangentFrames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ceil

/**
 * The roof covering on generic fixtures: roofs that belong to no building,
 * built to exercise one rule each, then the shipped scenes held to budgets.
 */
class RoofCoverTest {

    private val spec = RoofCoverSpec.DEFAULT

    private fun gableScene(yawDeg: Double = 0.0, pitchDeg: Double = 35.0, extra: List<Mesh> = emptyList()): ModelScene =
        PresentationFixtures.scene(
            "fixture-gable",
            listOf(Mesh("roof-a", "roof", "ROOF", PresentationFixtures.gableRoof(span = 8.0, length = 11.0, pitchDeg = pitchDeg, eaveY = 3.0, yawDeg = yawDeg), levelId = null, semanticGroup = "ROOF_MAIN")) + extra,
        )

    private fun stOf(plane: CoverPlane, p: Vec3): Pair<Double, Double> = ((p - plane.origin) dot plane.across) to ((p - plane.origin) dot plane.up)

    /** The plane a covering point lies over: on its surface once projected, and within the relief above it. */
    private fun ownPlane(planes: List<CoverPlane>, p: Vec3): CoverPlane? = planes.filter { pl ->
        val off = (p - pl.origin) dot pl.normal
        val (s, t) = stOf(pl, p)
        off > -0.01 && off < spec.maximumOffset + 0.01 && t >= pl.tMin - 1e-3 && t <= pl.tMax + 1e-3 &&
            // a tile cut on a level edge stands on it to a rounding: asked a hair either side
            listOf(0.0, -1e-3, 1e-3).any { d -> pl.coverage((t + d).coerceIn(pl.tMin + 1e-5, pl.tMax - 1e-5)).any { s >= it[0] - 1e-3 && s <= it[1] + 1e-3 } }
    }.minByOrNull { (p - it.origin) dot it.normal }

    private fun corners(batch: RoofCoverBatch): List<Vec3> =
        (0 until batch.vertexCount).map { Vec3(batch.positions[it * 3].toDouble(), batch.positions[it * 3 + 1].toDouble(), batch.positions[it * 3 + 2].toDouble()) }

    @Test
    fun `a pitched roof is covered, a flat one and the walls are not`() {
        val flat = Tris().box(Vec3(12.0, 2.6, 0.0), Vec3(18.0, 2.9, 6.0))
        val wall = Tris().box(Vec3(0.0, 0.0, 0.0), Vec3(11.0, 3.0, 0.3))
        val scene = gableScene(extra = listOf(
            Mesh("roof-flat", "roof", "ROOF", flat, levelId = null, semanticGroup = "FLAT_ROOF"),
            Mesh("wall-a", "wall", "WALL", wall, semanticGroup = "WALL_MAIN"),
        ))
        val batches = RoofCover.of(scene)
        assertEquals(listOf("roof-a"), batches.map { it.objectId })
        val batch = batches.single()
        assertEquals(2, batch.planeCount)
        // 8 m span at 35°: each slope ≈ 4.88 m, so 15 courses of 0.325 m on it; 11 m / 0.30 m = 37 columns.
        assertTrue("tiles: ${batch.tileCount}", batch.tileCount in 900..1200)
        assertEquals(batch.tileCount * RoofCover.VERTICES_PER_TILE, batch.vertexCount)
        // Untrimmed tiles carry all their triangles; trimmed ones may lose slivers, never gain any.
        assertTrue(batch.triangleCount <= batch.tileCount * RoofCover.TRIANGLES_PER_TILE)
        assertTrue(batch.triangleCount >= batch.tileCount * RoofCover.TRIANGLES_PER_TILE * 9 / 10)
    }

    /**
     * Stage R (OWNER on APK 1381: "modułowy dach nie działa tutaj … złożony dach"): a composite roof is ONE object whose
     * surface is several planes — the main slope cut back at two valleys, a wing's two slopes running into it, the two
     * ridges level so the valleys meet on the main ridge. Every plane is covered, each on its own courses, and no tile
     * hangs past a valley into the other plane's air: tiles are trimmed to the valley line.
     */
    @Test
    fun `a composite roof is tiled on every plane, trimmed at its valleys`() {
        val k = kotlin.math.tan(Math.toRadians(35.0))
        val t = Tris()
        fun face(vararg plan: Pair<Double, Double>, y: (Double, Double) -> Double) {
            val ps = plan.map { (x, z) -> Vec3(x, y(x, z), z) }
            for (i in 1 until ps.size - 1) {
                val n = (ps[i] - ps[0]) cross (ps[i + 1] - ps[0])
                if (n.y > 0) t.tri(ps[0], ps[i], ps[i + 1]) else t.tri(ps[0], ps[i + 1], ps[i])
            }
        }
        val main = { x: Double, _: Double -> 3.0 + (8.0 - x) * k }
        face(8.0 to 0.0, 8.0 to 1.0, 4.0 to 5.0, 4.0 to 0.0, y = main)
        face(4.0 to 5.0, 8.0 to 9.0, 8.0 to 10.0, 4.0 to 10.0, y = main)
        face(12.0 to 1.0, 12.0 to 5.0, 4.0 to 5.0, 8.0 to 1.0) { _, z -> 3.0 + (z - 1.0) * k }
        face(12.0 to 5.0, 12.0 to 9.0, 8.0 to 9.0, 4.0 to 5.0) { _, z -> 3.0 + (9.0 - z) * k }
        val scene = PresentationFixtures.scene("fixture-composite", listOf(Mesh("roof-main", "roof", "ROOF_PLANE", t, levelId = null, semanticGroup = "ROOF_MAIN")))
        val planes = RoofCover.planesOf(scene.objectById("roof-main")!!)
        assertEquals("the main slope (two pieces, one plane) and the wing's two slopes", 3, planes.size)
        val batch = RoofCover.of(scene).single()
        assertEquals("roof-main", batch.objectId)
        assertEquals(3, batch.planeCount)
        val perPlane = HashMap<CoverPlane, Int>()
        for (p in corners(batch)) {
            val own = ownPlane(planes, p)
            assertNotNull("a tile corner at $p hangs off the roof", own)
            perPlane[own!!] = (perPlane[own] ?: 0) + 1
        }
        for (plane in planes) assertTrue("plane at pitch ${plane.pitchDeg} has tiles: ${perPlane[plane]}", (perPlane[plane] ?: 0) > 100 * RoofCover.VERTICES_PER_TILE)
    }

    @Test
    fun `a plane flatter than the minimum pitch is left plain`() {
        assertTrue(RoofCover.of(gableScene(pitchDeg = 8.0)).isEmpty())
        assertTrue(RoofCover.of(gableScene(pitchDeg = 20.0)).isNotEmpty())
    }

    @Test
    fun `tiles stand just above the plane, within the module's relief`() {
        val scene = gableScene()
        val planes = RoofCover.planesOf(scene.objectById("roof-a")!!)
        val batch = RoofCover.of(scene).single()
        for (p in corners(batch)) {
            val plane = ownPlane(planes, p)
            assertNotNull("tile vertex $p lies over no roof plane", plane)
            val offset = (p - plane!!.origin) dot plane.normal
            assertTrue("a tile vertex $offset m off the roof", offset >= spec.lift * 0.5 - 1e-4 && offset <= spec.maximumOffset + 1e-4)
        }
    }

    @Test
    fun `every tile triangle faces out of the roof, the skirts down its slope`() {
        val scene = gableScene()
        val planes = RoofCover.planesOf(scene.objectById("roof-a")!!)
        val batch = RoofCover.of(scene).single()
        val points = corners(batch)
        for (t in 0 until batch.triangleCount) {
            val v = (0 until 3).map { i -> points[batch.indices[t * 3 + i]] }
            val n = ((v[1] - v[0]) cross (v[2] - v[0])).normalized()
            val plane = ownPlane(planes, (v[0] + v[1] + v[2]) * (1.0 / 3.0)) ?: error("triangle $t over no plane")
            assertTrue("triangle $t faces into the roof", (n dot plane.normal) > -0.05)
            // Each tile's vertices are its tail row, its head row, then the skirt's foot.
            val skirt = (0 until 3).any { i -> batch.indices[t * 3 + i] % RoofCover.VERTICES_PER_TILE >= 2 * RoofCover.VERTICES_ACROSS }
            if (skirt) {
                assertTrue("a skirt faces down the slope", (n dot plane.up) < 0.05)
            } else {
                assertTrue("a tile top faces up out of the plane", (n dot plane.normal) >= 0.8 - 1e-9)
            }
        }
        // And the shading normals agree with the winding.
        for (v in 0 until batch.vertexCount) {
            val q = floatArrayOf(batch.tangents[v * 4], batch.tangents[v * 4 + 1], batch.tangents[v * 4 + 2], batch.tangents[v * 4 + 3])
            val n = TangentFrames.rotate(q, Vec3(0.0, 0.0, 1.0))
            assertTrue(abs(n.length - 1.0) < 1e-3)
            assertTrue("a shading normal points into the roof", planes.any { (n dot it.normal) > 0.1 })
        }
    }

    @Test
    fun `the covering stays on the roof surface`() {
        val scene = gableScene()
        val planes = RoofCover.planesOf(scene.objectById("roof-a")!!)
        val batch = RoofCover.of(scene).single()
        for (p in corners(batch)) assertNotNull("tile vertex $p is off the roof", ownPlane(planes, p))
    }

    @Test
    fun `a hole the model cut is respected, not tiled over`() {
        // One pitched plane with a rectangular opening, triangulated around it.
        val pitch = Math.toRadians(35.0)
        fun onPlane(x: Double, t: Double): Vec3 = Vec3(x, 3.0 + t * kotlin.math.sin(pitch), 6.0 - t * kotlin.math.cos(pitch))
        val xs = doubleArrayOf(0.0, 4.0, 5.2, 10.0)
        val ts = doubleArrayOf(0.0, 1.5, 2.7, 5.0)
        val tris = Tris()
        for (i in 0 until 3) for (j in 0 until 3) {
            if (i == 1 && j == 1) continue // the opening
            tris.quad(onPlane(xs[i], ts[j]), onPlane(xs[i + 1], ts[j]), onPlane(xs[i + 1], ts[j + 1]), onPlane(xs[i], ts[j + 1]))
        }
        val scene = PresentationFixtures.scene("fixture-hole", listOf(Mesh("roof-h", "roof", "ROOF", tris, levelId = null, semanticGroup = "ROOF_MAIN")))
        val plane = RoofCover.planesOf(scene.objectById("roof-h")!!).single()
        val batch = RoofCover.of(scene).single()
        assertTrue(batch.tileCount > 100)
        assertTrue("tiles next to the opening are cut to it", batch.cutCount > 0)
        // No tile vertex over the opening (with its own relief the tile sits
        // above the plane, so project back onto it).
        val hole = listOf(onPlane(4.0, 1.5), onPlane(5.2, 2.7)).map { it - plane.origin }
        val sLo = minOf(hole[0] dot plane.across, hole[1] dot plane.across)
        val sHi = maxOf(hole[0] dot plane.across, hole[1] dot plane.across)
        val tLo = minOf(hole[0] dot plane.up, hole[1] dot plane.up)
        val tHi = maxOf(hole[0] dot plane.up, hole[1] dot plane.up)
        for (p in corners(batch)) {
            val d = p - plane.origin
            val s = d dot plane.across
            val t = d dot plane.up
            assertTrue("tile vertex s=$s t=$t over the opening", !(s > sLo + 1e-3 && s < sHi - 1e-3 && t > tLo + 1e-3 && t < tHi - 1e-3))
        }
    }

    @Test
    fun `a chimney through an uncut roof keeps the tiles off its footprint`() {
        val chimney = Tris().box(Vec3(4.0, 2.5, 3.0), Vec3(4.6, 8.5, 3.6))
        val scene = gableScene(extra = listOf(Mesh("stack-a", "chimney", "CHIMNEY", chimney, levelId = null, semanticGroup = "CHIMNEY")))
        val batch = RoofCover.of(scene).single()
        assertTrue("tiles round the stack are cut to it", batch.cutCount > 0)
        val m = spec.blockerMargin
        // The render frame of the fixture puts the plan centre at the origin; the chimney box is where it was written.
        val blocker = RoofCover.blockersOf(scene).single()
        for (p in corners(batch)) {
            val inside = p.x > blocker.min.x - m + 1e-3 && p.x < blocker.max.x + m - 1e-3 && p.z > blocker.min.z - m + 1e-3 && p.z < blocker.max.z + m - 1e-3
            assertTrue("tile vertex $p inside the chimney's footprint", !inside)
        }
        // A chimney standing well clear of the roof blocks nothing.
        val far = Tris().box(Vec3(40.0, 0.0, 40.0), Vec3(40.6, 9.0, 40.6))
        val clear = RoofCover.of(gableScene(extra = listOf(Mesh("stack-far", "chimney", "CHIMNEY", far, levelId = null, semanticGroup = "CHIMNEY")))).single()
        assertEquals(0, clear.dropped.getValue(TileDrop.BLOCKED))
    }

    @Test
    fun `a triangular hip facet is trimmed to its sloping edges`() {
        val apex = Vec3(5.0, 6.0, 3.0)
        val tris = Tris().tri(Vec3(0.0, 3.0, 6.0), Vec3(10.0, 3.0, 6.0), apex)
        val scene = PresentationFixtures.scene("fixture-hip", listOf(Mesh("roof-hip", "roof", "ROOF", tris, levelId = null, semanticGroup = "ROOF_MAIN")))
        val plane = RoofCover.planesOf(scene.objectById("roof-hip")!!).single()
        val batch = RoofCover.of(scene).single()
        assertTrue(batch.tileCount > 50)
        assertTrue(batch.cutCount > 0)
        for (p in corners(batch)) {
            val d = p - plane.origin
            val s = d dot plane.across
            val t = d dot plane.up
            val span = plane.coverage(t.coerceIn(plane.tMin + 1e-5, plane.tMax - 1e-5))
            assertTrue("vertex s=$s t=$t outside the triangle", span.any { s >= it[0] - 1e-3 && s <= it[1] + 1e-3 })
        }
    }

    @Test
    fun `the covering does not depend on how the roof is turned`() {
        val counts = listOf(0.0, 30.0, 90.0, 217.0).map { yaw -> RoofCover.of(gableScene(yawDeg = yaw)).single().tileCount }
        assertTrue("tile counts $counts", counts.all { it == counts.first() })
    }

    @Test
    fun `the covering is deterministic`() {
        for (scene in listOf(TestScenes.autoCandidateV3, gableScene(yawDeg = 30.0))) {
            val a = RoofCover.of(scene)
            val b = RoofCover.of(scene)
            assertEquals(a.size, b.size)
            for (i in a.indices) {
                assertTrue(a[i].positions.contentEquals(b[i].positions))
                assertTrue(a[i].tangents.contentEquals(b[i].tangents))
                assertTrue(a[i].indices.contentEquals(b[i].indices))
            }
        }
    }

    @Test
    fun `a batch answers with the roof it covers, one per roof object`() {
        for (scene in TestScenes.all) {
            val batches = RoofCover.of(scene)
            assertEquals(batches.map { it.objectId }.distinct(), batches.map { it.objectId })
            for (b in batches) {
                val obj = scene.objectById(b.objectId)
                assertNotNull(obj)
                assertTrue("${scene.key}: ${b.objectId} has no roof surface", obj!!.parts.any { it.part in RoofCover.COVERED_PARTS })
            }
        }
    }

    @Test
    fun `the covering of the shipped scenes stays within a phone's budget`() {
        for (scene in TestScenes.all) {
            val batches = RoofCover.of(scene)
            val planes = scene.objects.flatMap { RoofCover.planesOf(it) }
            val tiles = batches.sumOf { it.tileCount }
            val triangles = batches.sumOf { it.triangleCount }
            // No plane holds more tiles than its own extent in courses and columns at the default module (a larger
            // module, taken for the triangle budget, holds fewer). A fractional last course is a whole course of
            // trimmed tiles, so the area at the module is not an upper bound: a plain 15.1 m gable of 5.68 m slopes
            // lays 51 × 18 tiles a side, 5.9 % over its area. A tile laid twice would double the count.
            val fit = planes.sumOf { p -> (ceil((p.sMax - p.sMin) / spec.moduleWidth) + 1) * (ceil((p.tMax - p.tMin) / spec.exposure) + 1) }
            assertTrue("${scene.key}: $tiles tiles on ${planes.size} planes that hold at most $fit", tiles <= fit)
            assertTrue("${scene.key}: $triangles covering triangles", triangles <= 40_000)
            // The renderables a covering adds: one per covered roof object and never one per tile. A roof system
            // states every plane as its own named object (three hip roofs = twelve planes), so the bound is the
            // number of covered roof objects, not a fixed count taken from scenes with one object per roof.
            val covered = scene.objects.count { RoofCover.planesOf(it).isNotEmpty() }
            assertTrue("${scene.key}: ${batches.size} batches for $covered covered roof objects", batches.size <= covered)
        }
    }

    @Test
    fun `a roof past the phone budget takes a uniformly larger module and one within it is laid exactly at the spec`() {
        val small = gableScene()
        assertEquals(spec, RoofCover.withinBudget(small, spec))
        val big = PresentationFixtures.scene(
            "fixture-big-gable",
            listOf(Mesh("roof-a", "roof", "ROOF", PresentationFixtures.gableRoof(span = 11.0, length = 30.0, pitchDeg = 35.0, eaveY = 3.0, yawDeg = 0.0), levelId = null, semanticGroup = "ROOF_MAIN")),
        )
        val laid = RoofCover.withinBudget(big, spec)
        assertTrue(laid.moduleWidth > spec.moduleWidth)
        assertEquals(laid.moduleWidth / spec.moduleWidth, laid.exposure / spec.exposure, 1e-9)
        assertEquals(laid.moduleWidth / spec.moduleWidth, laid.moduleLength / spec.moduleLength, 1e-9)
        assertEquals(spec.camber, laid.camber, 0.0)
        val triangles = RoofCover.of(big).sumOf { it.triangleCount }
        assertTrue("$triangles covering triangles", triangles in 1..RoofCover.TRIANGLE_BUDGET)
    }

    @Test
    fun `the dormer fixture tiles its dormer roofs and leaves the cut under them bare`() {
        val scene = TestScenes.fixture("roof-dormer-gable")
        val batches = RoofCover.of(scene).associateBy { it.objectId }
        assertNotNull("the dormer's own roof is covered", batches["dormer-front-roof-l"])
        assertNotNull(batches["dormer-front-roof-r"])
        val main = batches.getValue("roof-main-plane-front")
        assertTrue(main.cutCount > 0)
        // The cut's reveal is not a blocker: nothing on this fixture is blocked.
        assertEquals(0, batches.values.sumOf { it.dropped.getValue(TileDrop.BLOCKED) })
        val cut = scene.objectById("dormer-front-cut")!!
        assertTrue(cut.parts.all { it.part == GeometryPart.ROOF_REVEAL })
        val plane: CoverPlane = RoofCover.planesOf(scene.objectById("roof-main-plane-front")!!).single()
        // The hole the cut left in the main plane follows the dormer's valleys
        // (it narrows towards the ridge), so it is read from the plane itself:
        // every main-roof tile vertex projects onto roof surface, none into the hole.
        val cutSt = (0 until cut.vertexCount).map { v -> stOf(plane, Vec3(cut.positions[v * 3].toDouble(), cut.positions[v * 3 + 1].toDouble(), cut.positions[v * 3 + 2].toDouble())) }
        val holeMid = (cutSt.minOf { it.first } + cutSt.maxOf { it.first }) / 2.0 to (cutSt.minOf { it.second } + cutSt.maxOf { it.second }) / 2.0
        assertTrue("the fixture's cut is a hole in the main plane", plane.coverage(holeMid.second).none { holeMid.first > it[0] && holeMid.first < it[1] })
        for (p in corners(main)) assertNotNull("main-roof tile vertex $p over the dormer cut", ownPlane(listOf(plane), p))
    }

    @Test
    fun `specs that cannot lap are refused`() {
        val refused = runCatching { RoofCoverSpec(moduleLength = 0.3, exposure = 0.3) }
        assertNull(refused.getOrNull())
        assertNotNull(runCatching { RoofCoverSpec(tailRound = 0.2) }.exceptionOrNull())
        assertNotNull(runCatching { RoofCoverSpec(lift = 0.0) }.exceptionOrNull())
    }

    /**
     * A developer's aid, never run by the build: with BUILDPLAN_COVER_DUMP set, the showcase's covering — its tiles
     * and its battens — as JSON at that path, in the scenery dump's layout for the check renderer. With
     * BUILDPLAN_COVER_ASSEMBLE (the front's place, metres) the tiles stand as the `pieces` material brings them in, and
     * with BUILDPLAN_COVER_FLASHING the flashings are in it.
     */
    @Test
    fun `dump for the check renderer`() {
        val path = System.getenv("BUILDPLAN_COVER_DUMP") ?: return
        val assemble = System.getenv("BUILDPLAN_COVER_ASSEMBLE")?.toDouble()
        // stage R: BUILDPLAN_COVER_SCENE names another shipped scene (its key) or a bundle file outside the assets
        val named = System.getenv("BUILDPLAN_COVER_SCENE")
        val scene = when {
            named == null -> TestScenes.scene(OpeningMotionTest.SHOWCASE)
            java.io.File(named).isFile -> when (val r = com.buildplan.preview.scene.BundleParser.parse(java.io.File(named).readText())) {
                is com.buildplan.preview.scene.BundleResult.Ok -> ModelScene.from(r.bundle, "dump", "dump", "dump")
                is com.buildplan.preview.scene.BundleResult.Failure -> error("$named did not parse: ${r.message}")
            }
            else -> TestScenes.scene(named)
        }
        val summary = System.getenv("BUILDPLAN_COVER_SUMMARY")?.let { StringBuilder() }
        fun thash(n: Double): Double { val v = kotlin.math.sin(n * 91.3458) * 47453.5453; return v - kotlin.math.floor(v) }
        val out = StringBuilder("[")
        fun item(tone: String, linear: String, positions: List<Float>) {
            if (out.length > 1) out.append(',')
            out.append("{\"tone\":\"$tone\",\"linear\":[$linear],\"positions\":[").append(positions.joinToString(",")).append("]}")
        }
        for (batch in RoofCover.of(scene)) {
            summary?.append("${batch.objectId} planes=${batch.planeCount} tiles=${batch.tileCount} dropped=${batch.dropped} rafters=${batch.structure?.rafterCount ?: 0} battens=${batch.structure?.battenCount ?: 0} flashings=${batch.flashing?.pieceCount ?: 0}\n")
            val along = batch.bounds.max.z - batch.bounds.min.z > batch.bounds.max.x - batch.bounds.min.x
            val tiles = ArrayList<Float>()
            for (i in batch.indices) {
                val d = batch.tileData
                val o = i * 8
                var p = Vec3(batch.positions[i * 3].toDouble(), batch.positions[i * 3 + 1].toDouble(), batch.positions[i * 3 + 2].toDouble())
                val c = if (along) d[o + 1].toDouble() else d[o].toDouble()
                val number = d[o + 3].toDouble()
                val up = Vec3(d[o + 4].toDouble(), d[o + 5].toDouble(), d[o + 6].toDouble())
                if (assemble != null) {
                    // as the `pieces` material brings a tile in: grown in the first quarter, carried over the crest
                    val x = (assemble + (number - 0.5) * 0.7 - c) / 2.4
                    if (x < 1.0) {
                        val k = x.coerceIn(0.0, 1.0)
                        val g = (k * 4).coerceIn(0.0, 1.0)
                        val sm = g * g * (3 - 2 * g)
                        val crest = kotlin.math.sin(Math.PI * k).let { it * it }
                        val rise = 0.22 * crest * (0.65 + 0.7 * thash(number + 0.37))
                        val centre = Vec3(d[o].toDouble(), d[o + 7].toDouble(), d[o + 1].toDouble())
                        p = centre + (p - centre) * sm + up * (rise + rise * d[o + 2] * (0.5 + thash(number + 0.71)))
                    }
                }
                tiles.add(p.x.toFloat()); tiles.add(p.y.toFloat()); tiles.add(p.z.toFloat())
            }
            item("TILES", "0.10,0.12,0.16", tiles)
            batch.structure?.let { st -> item("BATTENS", "0.57,0.32,0.12", st.indices.flatMap { i -> listOf(st.positions[i * 3], st.positions[i * 3 + 1], st.positions[i * 3 + 2]) }) }
            if (System.getenv("BUILDPLAN_COVER_FLASHING") != null) batch.flashing?.let { f -> item("FLASHING", "0.05,0.06,0.08", f.indices.flatMap { i -> listOf(f.positions[i * 3], f.positions[i * 3 + 1], f.positions[i * 3 + 2]) }) }
        }
        java.io.File(path).writeText(out.append("]").toString())
        summary?.let { java.io.File(System.getenv("BUILDPLAN_COVER_SUMMARY")).writeText(it.toString()) }
    }
}
