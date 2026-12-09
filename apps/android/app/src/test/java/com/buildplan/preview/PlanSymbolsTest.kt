package com.buildplan.preview

import com.buildplan.preview.costs.DoorSymbol
import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.costs.PlanBounds
import com.buildplan.preview.costs.PlanDoorway
import com.buildplan.preview.costs.PlanPoint
import com.buildplan.preview.costs.PlanRegion
import com.buildplan.preview.costs.PlanSegment
import com.buildplan.preview.costs.PlanSymbols
import com.buildplan.preview.costs.PlanWall
import com.buildplan.preview.costs.PlanWindow
import com.buildplan.preview.costs.StoreyPlan
import com.buildplan.preview.scene.GeometryPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * K1.8: the plan's door swings and window lines. The swing and the hinge are a DISPLAY ASSUMPTION — one deterministic
 * rule (into a room, not into a passage; into the house; hinged by the nearer wall) — and these cases pin that rule on
 * small synthetic storeys; the shipped houses check that every symbol sits on a real gap of the scene.
 */
class PlanSymbolsTest {
    private fun rect(x0: Double, z0: Double, x1: Double, z1: Double) =
        listOf(PlanPoint(x0, z0), PlanPoint(x1, z0), PlanPoint(x1, z1), PlanPoint(x0, z1))

    private fun region(id: String, x0: Double, z0: Double, x1: Double, z1: Double, usage: String? = null): PlanRegion {
        val tris = doubleArrayOf(x0, z0, x1, z1, x1, z0, x0, z0, x0, z1, x1, z1)
        val pts = rect(x0, z0, x1, z1)
        val edges = pts.indices.map { PlanSegment(pts[it], pts[(it + 1) % 4]) }
        return PlanRegion(id, "L0", tris, edges, (x1 - x0) * (z1 - z0), usage, PlanPoint((x0 + x1) / 2, (z0 + z1) / 2), PlanBounds(x0, z0, x1, z1))
    }

    /**
     * A 6 × 4 m house, walls 0.2 m thick; a partition 0.12 m thick at x = 3 with a door gap from z = [gapFrom] to
     * [gapTo]; left room [leftUsage], right room [rightUsage]; [leftTo] moves the partition's room edge (area).
     */
    private fun house(gapFrom: Double, gapTo: Double, leftUsage: String?, rightUsage: String?, partitionX: Double = 3.0, extraDoors: List<PlanDoorway> = emptyList(), windows: List<PlanWindow> = emptyList()): StoreyPlan {
        val exterior = PlanWall("ext", true, listOf(rect(0.0, 0.0, 6.0, 4.0), rect(0.2, 0.2, 5.8, 3.8)))
        val p0 = partitionX - 0.06
        val p1 = partitionX + 0.06
        val partition = PlanWall("part", false, listOf(rect(p0, 0.2, p1, gapFrom), rect(p0, gapTo, p1, 3.8)))
        val regions = listOf(region("left", 0.2, 0.2, p0, 3.8, leftUsage), region("right", p1, 0.2, 5.8, 3.8, rightUsage))
        val doors = listOf(PlanDoorway("door", PlanPoint(partitionX, gapFrom), PlanPoint(partitionX, gapTo), hinged = true)) + extraDoors
        return StoreyPlan("L0", 0, "", regions, listOf(exterior, partition), windows, PlanBounds(0.0, 0.0, 6.0, 4.0), doors)
    }

    private fun near(a: PlanPoint, b: PlanPoint, tol: Double = 1e-6) = hypot(a.x - b.x, a.z - b.z) <= tol

    @Test
    fun `a door between a corridor and a room opens into the room, on the jamb nearer a wall`() {
        val s = house(1.0, 1.9, leftUsage = "Korytarz", rightUsage = null)
        val d = PlanSymbols.doors(s).single { it.objectId == "door" }
        assertEquals(DoorSymbol.SWING, d.symbol)
        val leaf = d.leaves.single()
        // into the right room: the open leaf stands at x > 3
        assertTrue(leaf.open.x > 3.0 + 0.5)
        // the jamb at z = 1.0 is 0.8 m from the wall at z = 0.2; the one at z = 1.9 is 1.9 m from z = 3.8
        assertEquals(1.0, leaf.hinge.z, 1e-6)
        // the hinge stands on the partition's face on the swing side
        assertEquals(3.06, leaf.hinge.x, 1e-6)
        // a leaf as wide as the gap, open at right angles
        assertEquals(0.9, leaf.radius, 1e-6)
        assertEquals(leaf.hinge.z, leaf.open.z, 1e-6)
        assertTrue(near(leaf.shut, PlanPoint(3.06, 1.9)))
    }

    @Test
    fun `the hinge follows the nearer wall, the swing follows the passage`() {
        val s = house(2.6, 3.5, leftUsage = null, rightUsage = "hall")
        val leaf = PlanSymbols.doors(s).single().leaves.single()
        assertTrue("into the left room", leaf.open.x < 3.0 - 0.5)
        assertEquals("the jamb by the wall at z = 3.8", 3.5, leaf.hinge.z, 1e-6)
        assertEquals(2.94, leaf.hinge.x, 1e-6)
    }

    @Test
    fun `between two rooms the leaf opens into the larger one`() {
        val s = house(1.0, 1.9, leftUsage = null, rightUsage = null, partitionX = 2.0)
        val leaf = PlanSymbols.doors(s).single().leaves.single()
        assertTrue("the right room is larger", leaf.open.x > 2.5)
        val t = house(1.0, 1.9, leftUsage = null, rightUsage = null, partitionX = 4.0)
        assertTrue("the left room is larger", PlanSymbols.doors(t).single().leaves.single().open.x < 3.5)
    }

    @Test
    fun `an exterior door opens into the house`() {
        val front = PlanDoorway("front", PlanPoint(4.2, 4.0 - 0.1), PlanPoint(5.2, 4.0 - 0.1), hinged = true)
        val s = house(1.0, 1.9, null, null, extraDoors = listOf(front))
        val leaf = PlanSymbols.doors(s).single { it.objectId == "front" }.leaves.single()
        assertTrue("inside, above the front wall", leaf.open.z < 3.8)
        assertEquals("on the wall's inner face", 3.8, leaf.hinge.z, 1e-6)
        // the right end, 0.6 m from the wall at x = 5.8, beats the left end, 4.0 m from x = 0.2 (past the search)
        assertEquals(5.2, leaf.hinge.x, 1e-6)
    }

    @Test
    fun `a wide door is two leaves, a wider one or a door without a leaf is drawn plain`() {
        val double = house(1.0, 2.6, null, null)
        val d = PlanSymbols.doors(double).single()
        assertEquals(2, d.leaves.size)
        assertEquals(0.8, d.leaves[0].radius, 1e-6)
        assertTrue(near(d.leaves[0].shut, d.leaves[1].shut))
        val wide = PlanDoorway("glass", PlanPoint(1.0, 3.9), PlanPoint(3.6, 3.9), hinged = true)
        val sectional = PlanDoorway("garage", PlanPoint(3.5, 0.1), PlanPoint(5.5, 0.1), hinged = false)
        val s = house(1.0, 1.9, null, null, extraDoors = listOf(wide, sectional))
        assertEquals(DoorSymbol.PLAIN, PlanSymbols.doors(s).single { it.objectId == "glass" }.symbol)
        assertEquals(DoorSymbol.PLAIN, PlanSymbols.doors(s).single { it.objectId == "garage" }.symbol)
        assertTrue(PlanSymbols.doors(s).single { it.objectId == "garage" }.leaves.isEmpty())
    }

    @Test
    fun `the rule is deterministic`() {
        val a = PlanSymbols.doors(house(1.0, 1.9, "hall", null)).single().leaves.single()
        val b = PlanSymbols.doors(house(1.0, 1.9, "hall", null)).single().leaves.single()
        assertTrue(near(a.hinge, b.hinge) && near(a.open, b.open) && near(a.shut, b.shut))
    }

    @Test
    fun `a window is drawn across its wall's faces`() {
        val window = PlanWindow("w", PlanSegment(PlanPoint(1.0, 0.08), PlanPoint(2.0, 0.08)))
        val s = house(1.0, 1.9, null, null, windows = listOf(window))
        val w = PlanSymbols.windows(s).single()
        assertEquals(0.2, w.outer + w.inner, 1e-6)
        // the glazing stands 0.08 from the outer face and 0.12 from the inner one
        assertEquals(0.08, minOf(w.outer, w.inner), 1e-6)
    }

    @Test
    fun `on the shipped houses every door symbol sits on a real gap of the scene`() {
        val shipped = TestScenes.index.filter { it.showcase != null }.map { it.key }
        var swings = 0
        for (key in shipped) {
            val scene = TestScenes.scene(key)
            for (s in FloorPlans.of(scene)) {
                val leafDoors = scene.objects.filter { it.kind == "door" && it.levelId == s.levelId }
                val symbols = PlanSymbols.doors(s)
                assertEquals("$key ${s.levelId}: one symbol per door", leafDoors.size, symbols.size)
                for (d in symbols) {
                    val obj = scene.objectById(d.objectId) ?: error("${d.objectId} is not in the scene")
                    if (obj.parts.none { it.part == GeometryPart.DOOR_LEAF }) assertEquals(DoorSymbol.PLAIN, d.symbol)
                    for (leaf in d.leaves) {
                        swings++
                        assertTrue("$key ${d.objectId}: hinged at a jamb", near(leaf.hinge, d.faceA, 1e-6) || near(leaf.hinge, d.faceB, 1e-6))
                        // the open leaf is no wider than the gap and stands within the house's frame (plus a leaf)
                        assertTrue(leaf.radius <= hypot(d.faceB.x - d.faceA.x, d.faceB.z - d.faceA.z) + 1e-6)
                        val b = s.bounds
                        assertTrue("$key ${d.objectId}", leaf.open.x in b.minX - 1.3..b.maxX + 1.3 && leaf.open.z in b.minZ - 1.3..b.maxZ + 1.3)
                    }
                }
                for (w in PlanSymbols.windows(s)) assertTrue("$key ${w.objectId}: a wall's thickness", w.outer + w.inner in 0.05..0.9)
            }
        }
        assertTrue("the houses have swinging doors: $swings", swings >= 20)
    }

    @Test
    fun `on the showcase every interior door opens into a room`() {
        val scene = TestScenes.scene(TestScenes.index.first { it.showcase != null }.key)
        for (s in FloorPlans.of(scene)) for (d in PlanSymbols.doors(s)) {
            if (!d.objectId.contains("idoor")) continue
            val leaf = d.leaves.single()
            // the middle of the swept quarter: inside a room of this storey
            val mid = PlanPoint(
                leaf.hinge.x + ((leaf.open.x - leaf.hinge.x) + (leaf.shut.x - leaf.hinge.x)) * 0.35,
                leaf.hinge.z + ((leaf.open.z - leaf.hinge.z) + (leaf.shut.z - leaf.hinge.z)) * 0.35,
            )
            assertTrue("${d.objectId} opens into a room", s.regions.any { it.contains(mid) })
        }
    }
}
