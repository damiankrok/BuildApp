package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.RoofCover
import com.buildplan.preview.presentation.RoofCoverBatch
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SemanticGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** OWNER (1436): "dach nie zmienia materiału po wybraniu tylko kolor, a powinien zmienić materiał i animacje wtedy". */
class RoofCoveringsTest {
    private val tiles = listOf(null, "TILE_FLAT", "TILE_PROFILED")
    private val sheets = listOf("STANDING_SEAM", "METAL", "MEMBRANE")

    /** [scene] with every roof finished in [finish]. */
    private fun clad(scene: ModelScene, finish: String?): ModelScene {
        val worn = scene.objects.mapNotNull { RoofCover.materialOf(it, scene)?.id }.toSet()
        return ModelScene(scene.key, scene.title, scene.subtitle, scene.bundle, scene.objects, scene.levels, scene.bounds,
            scene.materials.mapValues { (id, m) -> if (id in worn) m.copy(finishClass = finish) else m })
    }

    private fun at(b: RoofCoverBatch, i: Int) = Vec3(b.positions[i * 3].toDouble(), b.positions[i * 3 + 1].toDouble(), b.positions[i * 3 + 2].toDouble())

    @Test
    fun `every covering lies on the whole of every roof, in its own shape and within the budget`() {
        for (key in TestScenes.houses) {
            val house = TestScenes.scene(key)
            val made = (tiles + sheets).associateWith { f -> clad(house, f).let { it to RoofCover.of(it) } }
            for ((finish, of) in made) {
                val (scene, batches) = of
                val name = "$key in $finish"
                assertTrue(name, batches.isNotEmpty())
                assertTrue("$name: ${batches.sumOf { it.triangleCount }} triangles", batches.sumOf { it.triangleCount } <= RoofCover.TRIANGLE_BUDGET)
                for (b in batches) {
                    val obj = scene.objectById(b.objectId)!!
                    val spec = RoofCover.laidOn(obj, scene, RoofCover.withinBudget(scene))
                    val planes = RoofCover.planesOf(obj, spec)
                    val covered = DoubleArray(planes.size)
                    for (t in 0 until b.triangleCount) {
                        val p = List(3) { at(b, b.indices[t * 3 + it]) }
                        val up = Vec3(b.tileData[b.indices[t * 3] * 8 + 4].toDouble(), b.tileData[b.indices[t * 3] * 8 + 5].toDouble(), b.tileData[b.indices[t * 3] * 8 + 6].toDouble())
                        val i = planes.indices.filter { (planes[it].normal dot up) > 0.9999 }.minByOrNull { k -> kotlin.math.abs((p[0] - planes[k].origin) dot planes[k].normal) }
                        assertTrue("$name ${b.objectId}: a piece of no slope", i != null)
                        for (q in p) {
                            val off = (q - planes[i!!].origin) dot planes[i].normal
                            assertTrue("$name ${b.objectId}: $off off the roof", off > 0.002 && off < spec.maximumOffset * 1.4 + 0.02)
                        }
                        // Seen along the slope's own normal: its folds count once.
                        val face = ((p[1] - p[0]) cross (p[2] - p[0])) dot planes[i!!].normal
                        if (face > 0 && !skirt(b, t, up)) covered[i] += face / 2
                    }
                    for ((i, plane) in planes.withIndex()) if (plane.area > 2.0) {
                        val share = covered[i] / plane.area
                        // Tiles lie over one another by their lap; a chimney, a rooflight and a valley's channel take their part.
                        val most = if (spec.sheet) 1.001 else 1.1 * spec.moduleLength / spec.exposure
                        val least = if (spec.sheet) 0.9 else 1.1
                        assertTrue("$name ${b.objectId}: ${"%.2f".format(share)} of ${"%.1f".format(plane.area)} m²", share > least && share < most)
                    }
                }
            }
            val shapes = made.values.map { (_, b) -> b.map { it.positions.toList() } }
            assertEquals("$key: a covering that looks like another", shapes.size, shapes.toSet().size)
        }
    }

    /** The face down from the tail of a piece, which looks out of the slope a little. */
    private fun skirt(b: RoofCoverBatch, t: Int, up: Vec3): Boolean {
        val p = List(3) { at(b, b.indices[t * 3 + it]) }
        val n = ((p[1] - p[0]) cross (p[2] - p[0])).normalized()
        return (n dot up) < 0.02
    }

    @Test
    fun `a sheet is one piece as long as its slope and says so, a tile is a tile`() {
        val house = TestScenes.scene(TestScenes.houses.first())
        for (finish in tiles + sheets) for (b in clad(house, finish).let(RoofCover::of)) {
            val said = (0 until b.vertexCount).map { b.tileData[it * 8 + 2] }
            if (finish in sheets) {
                assertTrue("$finish", said.all { it > 2.2f && it < 12f })
                assertTrue("$finish: ${b.tileCount}", b.tileCount < 90)
            } else assertTrue("$finish", said.all { it in 0f..1f })
        }
    }

    @Test
    fun `a flat roof takes a sheet or a felt and no tiles`() {
        val house = TestScenes.scene(TestScenes.houses.first())
        val flat = house.objects.filter { o -> o.parts.any { it.part in RoofCover.COVERED_PARTS && it.semanticGroup == SemanticGroup.FLAT_ROOF } }.map { it.id }
        assertTrue(flat.isNotEmpty())
        for (finish in tiles) assertTrue(RoofCover.of(clad(house, finish)).none { it.objectId in flat })
        for (finish in sheets) assertTrue(RoofCover.of(clad(house, finish)).map { it.objectId }.containsAll(flat))
    }
}
