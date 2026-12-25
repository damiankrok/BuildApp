package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.PlaneClip
import com.buildplan.preview.presentation.RoofCover
import com.buildplan.preview.scene.Visibility
import com.buildplan.preview.scene.VisibilityMode
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Stage H7: a dormer is ONE insert of the ONE roof. The synthetic fixture `h7-dormer-one-roof` is a 10 × 8 m storey
 * under a 40° gable restated as its two planes, with a gable dormer cut in the front slope (the analysis service's
 * ADD_DORMER path, compiled and bundled by the current code).
 */
class DormerRoofTest {

    private val scene = TestScenes.fixture("h7-dormer-one-roof")

    @Test
    fun `the dormer's own roof is the roof's - one roof object, its planes covered with the rest`() {
        val roofs = scene.objects.filter { it.kind == "roof" }
        assertEquals(listOf("roof"), roofs.map { it.id })
        val batches = RoofCover.of(scene)
        assertEquals("one batch for the one roof", listOf("roof"), batches.map { it.objectId })
        // two slopes and the dormer's two planes
        assertEquals(4, batches.single().planeCount)
        assertTrue(batches.single().tileCount > 0)
    }

    @Test
    fun `Bez dachu takes the dormer with the roof - its front, cheeks, opening and window go, the storey stays`() {
        val all = Visibility.visibleObjectIds(scene, VisibilityMode.ALL)
        val off = Visibility.visibleObjectIds(scene, VisibilityMode.ROOF_OFF)
        for (id in listOf("dormer-a-front", "dormer-a-cheek-l", "dormer-a-cheek-r", "dormer-a-window", "dormer-a-cut", "roof")) {
            assertTrue("$id is drawn with the roof on", id in all)
            assertFalse("$id goes with the roof", id in off)
        }
        for (id in listOf("g-w0", "g-w1", "g-w2", "g-w3")) assertTrue("$id is the storey's, not the roof's", id in off)
    }

    /**
     * v1423 (OWNER: "połączenia jaskółek są słabe … powinny być jak prawdziwe połączenia"): the tiles reach every line the
     * roof has. Wherever the roof's surface is — but for the valleys' channels and the strip a stack or a window takes —
     * a tile lies over it: no hole at a valley's foot, no missing tile in a corner, no torn edge.
     */
    @Test
    fun `tiles cover the roof up to its valleys, its corners and its ridge, without a hole`() {
        val roof = scene.objects.single { it.kind == "roof" }
        val planes = RoofCover.planesOf(roof)
        val batch = RoofCover.of(scene).single()
        assertTrue("tiles are cut at the valleys", batch.cutCount > 20)
        val keep = RoofCover.blockersOf(scene)
        var asked = 0
        for (plane in planes) {
            // the plane's tiles in its own (s, t): tops only
            val tops = (0 until batch.triangleCount).mapNotNull { k ->
                val p = (0 until 3).map { v -> val i = batch.indices[k * 3 + v]; Vec3(batch.positions[i * 3].toDouble(), batch.positions[i * 3 + 1].toDouble(), batch.positions[i * 3 + 2].toDouble()) - plane.origin }
                if (p.any { (it dot plane.normal) !in -0.01..0.1 }) return@mapNotNull null
                val n = ((p[1] - p[0]) cross (p[2] - p[0])).normalized()
                if ((n dot plane.normal) < 0.8) null else PlaneClip.counterClockwise(p.flatMap { listOf(it dot plane.across, it dot plane.up) }.toDoubleArray())
            }
            val valleys = plane.valleysWith(planes)
            var s = plane.sMin + 0.03
            while (s < plane.sMax) {
                var t = plane.tMin + 0.05
                while (t < plane.tMax) {
                    val near = valleys.any { v -> toSegment(s, t, v) < RoofCover.VALLEY_CLEAR_M + 0.015 }
                    val at = plane.at(s, t, 0.0)
                    val stack = keep.any { b -> at.x > b.min.x - 0.1 && at.x < b.max.x + 0.1 && at.z > b.min.z - 0.2 && at.z < b.max.z + 0.2 }
                    if (!near && !stack && listOf(-0.01, 0.01).all { plane.isOn(s + it, t) && plane.isOn(s, t + it) }) {
                        asked++
                        assertTrue("no tile over ($s, $t) of a plane at ${plane.pitchDeg}°", tops.any { PlaneClip.contains(it, s, t) })
                    }
                    t += 0.083
                }
                s += 0.071
            }
        }
        assertTrue("$asked places asked", asked > 5000)
    }

    @Test
    fun `no tile lies in a valley's channel and none hangs over the dormer's hole`() {
        val planes = RoofCover.planesOf(scene.objects.single { it.kind == "roof" })
        val batch = RoofCover.of(scene).single()
        assertEquals("the slope it stands in and both of its own", 3, planes.count { it.valleysWith(planes).isNotEmpty() })
        for (i in 0 until batch.vertexCount) {
            val p = Vec3(batch.positions[i * 3].toDouble(), batch.positions[i * 3 + 1].toDouble(), batch.positions[i * 3 + 2].toDouble())
            val normal = Vec3(batch.tileData[i * 8 + 4].toDouble(), batch.tileData[i * 8 + 5].toDouble(), batch.tileData[i * 8 + 6].toDouble())
            val own = planes.filter { (it.normal dot normal) > 0.9999 }.single { abs((p - it.origin) dot it.normal) < 0.1 }
            val s = (p - own.origin) dot own.across
            val t = (p - own.origin) dot own.up
            // beside the crease; past its foot the tiles run on down the cheek
            for (v in own.valleysWith(planes)) if (along(s, t, v) in 0.0..1.0) assertTrue("a tile's corner stands in the valley at $p", toSegment(s, t, v) > RoofCover.VALLEY_CLEAR_M * 0.98)
            assertTrue("a tile's corner at $p is off its slope", listOf(0.0, 2e-3, -2e-3).any { d -> own.isOn(s + d, t) || own.isOn(s, t + d) })
        }
    }

    private fun along(s: Double, t: Double, v: DoubleArray): Double {
        val ds = v[2] - v[0]; val dt = v[3] - v[1]
        return ((s - v[0]) * ds + (t - v[1]) * dt) / (ds * ds + dt * dt)
    }

    private fun toSegment(s: Double, t: Double, v: DoubleArray): Double {
        val k = along(s, t, v).coerceIn(0.0, 1.0)
        return kotlin.math.hypot(s - v[0] - (v[2] - v[0]) * k, t - v[1] - (v[3] - v[1]) * k)
    }
}
