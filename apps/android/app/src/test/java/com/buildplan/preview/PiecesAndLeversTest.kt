package com.buildplan.preview

import com.buildplan.preview.presentation.OpeningMotion
import com.buildplan.preview.presentation.PieceAssembly
import com.buildplan.preview.presentation.Pieces
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.RoofCover
import com.buildplan.preview.presentation.RoofCoverSpec
import com.buildplan.preview.presentation.LookPalette
import com.buildplan.preview.render.RenderStyle
import com.buildplan.preview.scene.BundleMaterial
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.SemanticGroup
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * v3.58.0 (OWNER, APK 1375): the small things that move as themselves — a handle's lever before its leaf or sash, a
 * roof's tiles and a terrace's boards piece by piece — and what is under the tiles when they lift. All of it
 * arithmetic over the shipped showcase: what the renderer is handed, not a picture.
 */
class PiecesAndLeversTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val motions = OpeningMotion.allOf(scene)

    @Test
    fun `a door's lever is pressed before the leaf swings and let go on the way`() {
        val entrance = motions.getValue("opening-0-front-0-1-leaf")
        val group = entrance.groups.single()
        val lever = group.levers.single()
        // the lever's parts are the object's own handle parts, and no longer the group's
        val obj = scene.objects.first { it.id == "opening-0-front-0-1-leaf" }
        assertTrue(lever.parts.all { obj.parts[it].part == GeometryPart.DOOR_HANDLE })
        assertTrue(lever.parts.none { it in group.parts })
        assertTrue(entrance.movingParts.containsAll(lever.parts.toList()))
        val share = OpeningMotion.LEVER_SHARE.toFloat()
        assertEquals(0.0, lever.turnAt(0f), 1e-9)
        assertEquals("pressed home before the leaf moves", 1.0, lever.turnAt(share), 1e-6)
        assertEquals("the leaf has not moved yet", 0f, group.travelAt(share), 1e-6f)
        assertArrayEquals(group.transformAt(0f), group.transformAt(share), 1e-6f)
        assertEquals("let go while the leaf swings on", 0.0, lever.turnAt(1f), 1e-9)
        assertEquals("the leaf opens all the way", 1f, group.travelAt(1f), 1e-6f)
        assertTrue("its turn only grows while pressed", lever.turnAt(share * 0.25f) < lever.turnAt(share * 0.75f))
        // at rest the lever is where the model put it
        val rest = lever.transformAt(0f)
        for (i in 0 until 16) assertEquals(if (i % 5 == 0) 1f else 0f, rest[i], 1e-6f)
    }

    @Test
    fun `a window's handle turns before the sash and stays turned, twice as far for a tilt`() {
        val withLevers = motions.filter { (_, m) -> m.groups.any { g -> g.levers.isNotEmpty() } }
        val windows = withLevers.filterKeys { id -> scene.objects.first { it.id == id }.parts.any { it.part == GeometryPart.WINDOW_HANDLE } }
        assertTrue("the showcase's opening sashes carry handles", windows.size >= 3)
        var turnTilt = 0
        for ((id, m) in windows) for (g in m.groups) for (lever in g.levers) {
            assertEquals(id, 0.0, lever.turnAt(0f), 1e-9)
            assertTrue("$id: stays turned while the sash is open", lever.turnAt(1f) >= 1.0 - 1e-9)
            if (g.alternateOperation != null) {
                turnTilt++
                assertEquals("$id: a quarter for the turn, a half for the tilt", setOf(1.0, 2.0), setOf(lever.turnAt(1f), lever.turnAt(-1f)))
                val tilt = if (g.operation == "TILT") 1f else -1f
                assertEquals(id, 2.0, lever.turnAt(tilt), 1e-9)
            }
        }
        assertTrue("a turn-tilt sash is among them", turnTilt > 0)
        // an element with no lever opens exactly as it did
        val plain = motions.values.flatMap { it.groups }.first { it.levers.isEmpty() }
        assertEquals(0.4f, plain.travelAt(0.4f), 0f)
    }

    @Test
    fun `a deck's boards are told apart, each one piece`() {
        for (id in listOf("terrace-rear-66", "terrace-front-66")) {
            val obj = scene.objects.first { it.id == id }
            val cover = obj.parts.single { it.part == GeometryPart.TERRACE_COVER }
            val data = Pieces.dataOf(obj) ?: error("$id has no pieces")
            assertEquals(obj.vertexCount * Pieces.STRIDE, data.size)
            // a board or a slab is a box: twelve triangles
            assertEquals(id, cover.count / 36, Pieces.countOf(obj))
            val centres = HashSet<Pair<Float, Float>>()
            for (v in 0 until obj.vertexCount) {
                val o = v * Pieces.STRIDE
                val inCover = v >= cover.first && v < cover.first + cover.count
                if (!inCover) { for (k in 0 until Pieces.STRIDE) assertEquals(0f, data[o + k], 0f); continue }
                centres.add(data[o] to data[o + 1])
                assertEquals(1f, data[o + 5], 0f)
                assertTrue("a piece's number", data[o + 3] >= 0f && data[o + 3] < 1f)
                // the piece's centre lies in the element, at the piece's own height
                assertTrue(data[o] >= obj.bounds.min.x - 1e-3 && data[o] <= obj.bounds.max.x + 1e-3)
                assertTrue(data[o + 7] >= obj.bounds.min.y - 1e-3 && data[o + 7] <= obj.bounds.max.y + 1e-3)
                // and within the piece: no further from this vertex than a piece is long
                assertTrue(abs(obj.positions[v * 3] - data[o]) <= 3.1f && abs(obj.positions[v * 3 + 2] - data[o + 1]) <= 3.1f)
            }
            assertEquals(id, Pieces.countOf(obj), centres.size)
        }
        assertNull("a wall is not laid as pieces", Pieces.dataOf(scene.objects.first { o -> o.parts.any { it.part == GeometryPart.WALL } }))
    }

    @Test
    fun `the assembly's front leaves nothing before it starts and everything when it ends`() {
        val roof = scene.objects.first { it.id == "roof-main" }
        val b = roof.bounds
        val a = PieceAssembly
        val start = a.params(b, 0L) ?: error("running at its start")
        val along = if (start[0] > 0.5f) b.min.x to b.max.x else b.min.z to b.max.z
        assertEquals(a.DROP_M.toFloat(), start[3], 0f)
        // the material: a piece at c is not there while (front + spread − c) / band ≤ 0, and in place from 1 on
        assertTrue("nothing lies at the start", start[2] + a.SPREAD_M <= along.first + 1e-4)
        val end = a.params(b, a.DURATION_MS - 1) ?: error("running until its end")
        assertTrue("everything lies at the end", (end[2] - a.SPREAD_M - along.second) / a.BAND_M >= 0.995)
        assertNull(a.params(b, a.DURATION_MS))
        var last = Float.NEGATIVE_INFINITY
        for (t in 0 until a.DURATION_MS step 50) { val f = a.params(b, t)!![2]; assertTrue(f >= last); last = f }
        assertTrue("an element on its way has none of its pieces", a.PENDING[2] < -1e5f && a.PENDING[3] > 0f)
        // a wave runs at its own band
        val wave = a.params(b, a.DURATION_MS - 1, asWave = true) ?: error("running until its end")
        assertTrue((wave[2] - a.SPREAD_M - along.second) / a.WAVE_BAND_M >= 0.995)
        assertEquals(-a.WAVE_HEIGHT_M.toFloat(), wave[3], 0f)
    }

    @Test
    fun `every tile says which tile it is, and stands over the battens`() {
        val spec = RoofCoverSpec.DEFAULT
        assertTrue("the tiles hang over their battens", spec.lift > RoofCover.BATTEN_HEIGHT)
        val batches = RoofCover.of(scene)
        assertTrue(batches.isNotEmpty())
        for (batch in batches) {
            assertEquals(batch.vertexCount * Pieces.STRIDE, batch.tileData.size)
            // the whole tiles come first, each in its own block; a cut one keeps the same data on every piece of it
            for (tile in 0 until batch.tileCount - batch.cutCount) {
                val first = tile * RoofCover.VERTICES_PER_TILE * Pieces.STRIDE
                for (v in 1 until RoofCover.VERTICES_PER_TILE) for (k in listOf(0, 1, 3, 4, 5, 6, 7)) {
                    assertEquals("tile $tile of ${batch.objectId}, field $k", batch.tileData[first + k], batch.tileData[first + v * Pieces.STRIDE + k], 0f)
                }
                val n = Triple(batch.tileData[first + 4], batch.tileData[first + 5], batch.tileData[first + 6])
                assertEquals(1.0, Math.sqrt((n.first * n.first + n.second * n.second + n.third * n.third).toDouble()), 1e-4)
                assertTrue("the plane faces up", n.second > 0.2f)
                // head rows are 0 down the tile, tails further
                val heads = (RoofCover.VERTICES_ACROSS until 2 * RoofCover.VERTICES_ACROSS).map { batch.tileData[first + it * Pieces.STRIDE + 2] }
                val tails = (0 until RoofCover.VERTICES_ACROSS).map { batch.tileData[first + it * Pieces.STRIDE + 2] }
                assertTrue(heads.max() <= tails.min() + 1e-6f)
            }
            // v3.60.0: the timber and the sheet metal are the roof MODULE's, laid by the compiler and read from the scene
            val roof = scene.objects.first { it.id == batch.objectId }
            assertTrue("the module's members are not among the roof's own surfaces", roof.parts.none { it.part.isRoofModule })
            assertEquals(setOf(GeometryPart.ROOF_RAFTER, GeometryPart.ROOF_BATTEN, GeometryPart.ROOF_FLASHING), roof.moduleParts.map { it.part }.toSet())
            val structure = batch.structure ?: error("${batch.objectId} has no timber")
            assertTrue("a batten under every course", structure.battenCount >= 10)
            assertTrue("rafters up the slope", structure.rafterCount >= 4)
            assertEquals(0, structure.indices.size % 3)
            assertTrue(structure.indices.all { it in 0 until structure.vertexCount })
            assertEquals(structure.vertexCount * Pieces.STRIDE, structure.pieceData.size)
            // a member is a closed box of its own — 12 triangles, 36 vertices as compiled — and every vertex says which
            assertEquals((structure.battenCount + structure.rafterCount) * 36, structure.vertexCount)
            assertEquals(structure.rafterCount * 36, structure.rafterIndexCount)
            for (m in 0 until structure.vertexCount / 36) for (v in 1 until 36) for (k in listOf(0, 1, 3, 7)) {
                assertEquals(structure.pieceData[m * 36 * Pieces.STRIDE + k], structure.pieceData[(m * 36 + v) * Pieces.STRIDE + k], 0f)
            }
            // rafters stop at the rooflights and a trimmer stands above and below each: more members than bays
            assertTrue(structure.rafterCount > 2 * 18)
            // the sheet metal that closes the covering: this gable roof has four verge flashings and two ridge cappings;
            // the two slopes' meet in the ridge's own plane, so they are three runs of sheet — one over each gable, one
            // along the ridge — and v1423: one under the tiles' ends at each eave and one round each stack
            val flashing = batch.flashing ?: error("${batch.objectId} has no flashing")
            assertEquals(batch.objectId, 3 + 2 + scene.objects.count { o -> o.parts.any { it.part == GeometryPart.CHIMNEY } }, flashing.pieceCount)
            // … each verge flashing's end at the eave is PLUMB: its lowest vertices stand in one vertical plane with
            // the ones above them (the roof's eaves run along z here, so the plane is x = const)
            val xs = (0 until flashing.vertexCount).map { flashing.positions[it * 3] }
            val low = (0 until flashing.vertexCount).filter { flashing.positions[it * 3] < xs.min() + 0.002f }
            assertTrue("the eave end is a plane's worth of vertices at more than one height", low.map { flashing.positions[it * 3 + 1] }.let { ys -> ys.max() - ys.min() > 0.15f })
            // the roof's own box is its plate's, not its flashings'
            assertTrue((0 until flashing.vertexCount).any { flashing.positions[it * 3] < roof.bounds.min.x.toFloat() - 0.005f })
            assertTrue(flashing.indices.all { it in 0 until flashing.vertexCount })
        }
    }

    @Test
    fun `tiles are cut square to a rooflight, up to its collar and not over it`() {
        val batches = RoofCover.of(scene)
        val units = scene.objects.filter { o -> o.parts.any { it.part == GeometryPart.ROOFLIGHT_FRAME } }
        assertTrue(units.size >= 3)
        val planes = scene.objects.flatMap { RoofCover.planesOf(it) }
        for (unit in units) {
            // the unit's fixed frame on the plane it lies in: the rectangle of (s, t) its own vertices make
            val frame = unit.parts.first { it.part == GeometryPart.ROOFLIGHT_FRAME && it.motion == null }
            fun at(positions: FloatArray, v: Int) = com.buildplan.preview.math.Vec3(positions[v * 3].toDouble(), positions[v * 3 + 1].toDouble(), positions[v * 3 + 2].toDouble())
            val points = (frame.first until frame.first + frame.count).map { at(unit.positions, it) }
            val plane = planes.minByOrNull { pl -> points.minOf { abs((it - pl.origin) dot pl.normal) } } ?: error("no plane")
            val ss = points.map { (it - plane.origin) dot plane.across }
            val ts = points.map { (it - plane.origin) dot plane.up }
            var over = 0
            var beside = 0
            for (batch in batches) for (v in 0 until batch.vertexCount) {
                val d = at(batch.positions, v) - plane.origin
                val off = d dot plane.normal
                if (off < -0.01 || off > RoofCoverSpec.DEFAULT.maximumOffset + 0.01) continue
                val sv = d dot plane.across
                val tv = d dot plane.up
                if (sv > ss.min() + 0.01 && sv < ss.max() - 0.01 && tv > ts.min() + 0.01 && tv < ts.max() - 0.01) over++
                if (sv > ss.min() - 0.15 && sv < ss.max() + 0.15 && tv > ts.min() - 0.15 && tv < ts.max() + 0.15) beside++
            }
            assertEquals("${unit.id}: no tile over the unit", 0, over)
            assertTrue("${unit.id}: tiles run up to the unit ($beside)", beside > 40)
        }
    }

    @Test
    fun `the storybook paints one dark under the tiles - the roof's body, its trim and the facade alike`() {
        val dark = BundleMaterial(id = "r", name = "Roof", color = "#3b3e42")
        val roof = LookPalette.fairytaleOf(GeometryPart.ROOF, SemanticGroup.ROOF_MAIN, dark)
        val trim = LookPalette.fairytaleOf(GeometryPart.ROOF_TRIM, SemanticGroup.ROOF_TRIM, dark)
        val facade = LookPalette.fairytaleOf(GeometryPart.SURFACE_REGION, SemanticGroup.WALL_MAIN, dark)
        for (other in listOf(trim, facade)) { assertEquals(roof.red, other.red, 0f); assertEquals(roof.green, other.green, 0f); assertEquals(roof.blue, other.blue, 0f) }
        // the tiles alone are the roof's colour
        val tiles = LookPalette.fairytaleCover(dark)
        assertTrue(abs(tiles.blue - roof.blue) > 0.005f || abs(tiles.red - roof.red) > 0.005f)
        // and the battens under the tiles are timber in a home look
        val battens = PresentationMode.REALISTIC.battenAppearance()
        assertTrue(battens.red > battens.green && battens.green > battens.blue)
        assertEquals(RenderStyle.srgbToLinear(RenderStyle.parseHexColor(com.buildplan.preview.presentation.BATTEN_TIMBER)[0]), battens.red, 1e-6f)
    }

    @Test
    fun `in clay a facade frame is one surface with its wall, and flashings are the covering a step darker`() {
        val study = com.buildplan.preview.presentation.StudyPalette
        val frame = study.appearanceOf(PresentationMode.CLAY, GeometryPart.WALL_PANEL, SemanticGroup.FACADE_FRAME)
        val wall = study.appearanceOf(PresentationMode.CLAY, GeometryPart.WALL, SemanticGroup.WALL_MAIN)
        assertEquals(wall.red, frame.red, 0f); assertEquals(wall.green, frame.green, 0f); assertEquals(wall.blue, frame.blue, 0f)
        for (mode in PresentationMode.entries.filter { it.showsRoofCover }) {
            val cover = mode.coverAppearance(null)
            val metal = mode.flashingAppearance(null)
            assertEquals("$mode", cover.red * com.buildplan.preview.presentation.FLASHING_SHADE, metal.red, 1e-6f)
            assertTrue("$mode: metal is smoother than tile", metal.roughness <= cover.roughness)
        }
    }
}
