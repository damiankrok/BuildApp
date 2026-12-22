package com.buildplan.preview

import com.buildplan.preview.presentation.MountainRange
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** OWNER (1415): "za mało szczegółowe góry". The ranges are worn fields of heights with crests, gullies and three belts of ground. */
class MountainRangeTest {
    private fun range(seed: Int) = MountainRange(50f, 34f, seed, fine = true).mesh(10.0, -20.0, 0.7f, 0.1f, 0f) { _, _ -> 0f }

    @Test fun aRangeHasPeaksAndGulliesAndNoNeedles() {
        for (seed in listOf(3, 41, 77)) {
            val m = range(seed)
            assertTrue("$seed ${m.triangleCount}", m.triangleCount in 3_000..13_000)
            val y = FloatArray(m.vertexCount) { m.positions[it * 3 + 1] }
            assertTrue(y.all { it.isFinite() })
            assertEquals("as high as it was asked for", 3.4f, y.max(), 0.25f)
            // Broken ground: neighbouring faces look different ways, far more than on a smooth dome.
            var bent = 0; var faces = 0
            for (t in m.indices.indices step 3) {
                val a = m.indices[t] * 3; val b = m.indices[t + 1] * 3
                val dot = (0..2).sumOf { (m.normals[a + it] * m.normals[b + it]).toDouble() }
                faces++; if (dot < 0.97) bent++
            }
            assertTrue("$seed $bent of $faces", bent > faces / 4)
            for (v in 0 until m.vertexCount) assertEquals(1.0, sqrt((0..2).sumOf { (m.normals[v * 3 + it] * m.normals[v * 3 + it]).toDouble() }), 1e-3)
        }
    }

    @Test fun greenBelowSnowAboveAndNothingLiesUnderTheCloud() {
        val m = range(3)
        fun colour(v: Int, c: Int) = m.colours[v * 4 + c]
        val top = (0 until m.vertexCount).filter { m.positions[it * 3 + 1] > 2.4f }; val foot = (0 until m.vertexCount).filter { m.positions[it * 3 + 1] in 0f..0.6f }
        assertTrue(top.count { colour(it, 0) > 0.6f } > top.size / 8)
        assertTrue(foot.count { colour(it, 1) > colour(it, 0) + 0.02f } > foot.size / 3)
        assertTrue(foot.none { colour(it, 0) > 0.8f })
        assertTrue((0 until m.vertexCount).all { m.positions[it * 3 + 1] > -1.2f })
    }

    @Test fun theSameRangeEveryTime() {
        val a = range(8); val b = range(8)
        assertArrayEquals(a.positions, b.positions, 0f)
        assertArrayEquals(a.indices, b.indices)
        assertTrue(abs(a.positions[4] - range(9).positions[4]) > 0f)
    }
}
