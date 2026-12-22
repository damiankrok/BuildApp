package com.buildplan.preview

import com.buildplan.preview.presentation.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** The models of the plants: sound meshes, the size their rules say, cheap enough for a full garden. */
class PlantShapesTest {
    private val all by lazy { PlantKind.entries.flatMap { k -> (0 until PlantShapes.VARIANTS).map { Triple(k, it, PlantShapes.of(k, it)) } } }

    @Test fun everyModelIsSoundAndStandsOnTheLawn() {
        for ((kind, v, m) in all) {
            val name = "$kind $v"
            assertTrue(name, m.positions.all { it.isFinite() } && m.colours.all { it in 0f..1f } && m.light.all { it in 0f..1f })
            assertTrue(name, m.indices.all { (it.toInt() and 0xffff) < m.vertexCount } && m.vertexCount < 65536)
            for (i in 0 until m.vertexCount) {
                val n = m.normals
                assertEquals(name, 1f, sqrt(n[i * 3] * n[i * 3] + n[i * 3 + 1] * n[i * 3 + 1] + n[i * 3 + 2] * n[i * 3 + 2]), 1e-3f)
            }
            assertTrue("$name foot at ${m.low[1]}", m.low[1] in -0.20f..0.05f)
            assertEquals("$name height", kind.height, m.high[1].toDouble(), kind.height * 0.14)
            val wide = max(max(m.high[0], -m.low[0]), max(m.high[2], -m.low[2]))
            assertEquals("$name spread", kind.spread, wide.toDouble(), kind.spread * 0.35)
            assertEquals(m.vertexCount * PlantMesh.STRIDE, m.packed.capacity())
        }
    }

    @Test fun aFullGardenStaysLight() {
        for ((kind, v, m) in all) assertTrue("$kind $v: ${m.triangleCount}", m.triangleCount <= 3900)
        val mean = all.sumOf { it.third.triangleCount } / all.size
        assertTrue("$mean", mean <= 2500)
        // One draw a plant, and at most three models of a kind on the GPU however many are planted.
        val bytes = all.sumOf { it.third.packed.capacity() + it.third.order.capacity() }
        assertTrue("$bytes", bytes < 7_000_000)
    }

    @Test fun theSameOnEveryStartAndNeverTwiceTheSameInOneKind() {
        for (kind in PlantKind.entries) {
            val again = PlantShapes.fresh(kind, 1)
            assertArrayEquals(kind.name, PlantShapes.of(kind, 1).positions, again.positions, 0f)
            if (kind != PlantKind.BENCH) assertFalse(kind.name, PlantShapes.of(kind, 0).run { positions.contentEquals(again.positions) && colours.contentEquals(again.colours) })
        }
        assertEquals(setOf(0, 1, 2), (1..40).map(PlantShapes::variantOf).toSet())
    }

    @Test fun theWindMovesTheTopAndNeverTheFoot() {
        for ((kind, _, m) in all) {
            for (i in 0 until m.vertexCount) if (abs(m.positions[i * 3 + 1]) < 0.03f) assertTrue(kind.name, m.sway[i * 2] < 0.002f)
            if (kind.sway == 0.0) assertTrue(kind.name, m.sway.all { it == 0f }) else assertEquals(kind.sway, m.sway.filterIndexed { i, _ -> i % 2 == 0 }.max().toDouble(), kind.sway * 0.2)
        }
    }

    @Test fun thePaletteShowsEachPlantWholeOnAClearGround() {
        for (kind in PlantKind.entries) {
            val size = 48
            val px = PlantPicture.draw(PlantShapes.of(kind, 0), size)
            val drawn = px.count { it ushr 24 > 128 }
            assertTrue("$kind $drawn", drawn in size * size / 14..size * size * 9 / 10)
            for (i in 0 until size) assertEquals("$kind keeps off the corners", 0, px[i] ushr 24 and if (i < 3 || i > size - 4) 255 else 0)
            for (p in px) for (s in listOf(16, 8, 0)) assertTrue("premultiplied", (p shr s and 255) <= (p ushr 24) + 1)
        }
    }
}
