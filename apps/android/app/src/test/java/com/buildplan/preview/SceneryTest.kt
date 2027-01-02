package com.buildplan.preview

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.Plot
import com.buildplan.preview.presentation.PathAxis
import com.buildplan.preview.presentation.PlantKind
import com.buildplan.preview.presentation.Terrain
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.Brow
import com.buildplan.preview.presentation.PlotShape
import com.buildplan.preview.presentation.Scenery
import com.buildplan.preview.presentation.SceneryItem
import com.buildplan.preview.presentation.SceneryKind
import com.buildplan.preview.presentation.SceneryMotion
import com.buildplan.preview.presentation.SceneryPalette
import com.buildplan.preview.presentation.SceneryPlacement
import com.buildplan.preview.presentation.SceneryShapes
import com.buildplan.preview.presentation.SceneryTone
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * v3.57.0 (OWNER: the model on its base, with trees and little people): the scenery as arithmetic — a base under the
 * whole house, a path from the entrance to the rim, trees clear of the house, the path and one another, a resident
 * who stays on the terrace, a dog that stays on the lawn, shapes that are closed and face outward, and the same on
 * every run. It is support for the presentation: it names no object of the model.
 */
class SceneryTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)
    private val scenery = Scenery.of(scene)!!

    private fun of(kind: SceneryKind) = scenery.items.filter { it.kind == kind }

    @Test
    fun `the base lies under the whole house, at the ground the looks always laid`() {
        val b = scene.bounds
        assertEquals(Plot.grade(scene), scenery.groundY, 0.0)
        for (corner in b.corners()) {
            assertTrue("the house's corner is on the base, with lawn to spare", hypot(corner.x - scenery.centreX, corner.z - scenery.centreZ) < scenery.radius - 1.0)
        }
        assertTrue("foundation buried below the entrance", scenery.groundY > b.min.y)
        assertEquals(1, of(SceneryKind.BASE).size)
        val base = of(SceneryKind.BASE).single()
        assertEquals(setOf(SceneryTone.GRASS, SceneryTone.SOIL), base.meshes.map { it.tone }.toSet())
        // the lawn's top is the origin's height, but for a trace of unevenness (1423); only blades of grass beyond the fence stand over it
        val grass = base.meshes.first { it.tone == SceneryTone.GRASS }.positions
        for (v in grass.indices step 3) assertTrue(grass[v + 1] <= Terrain.TRACE + Terrain.SWELL + 0.02 || grass[v + 1] < 0.3f && !scenery.plot!!.inside(grass[v].toDouble(), grass[v + 2].toDouble()))
        // 1417: only as deep as the turf hangs; the earth below it is the island's
        assertTrue(base.meshes.first { it.tone == SceneryTone.SOIL }.positions.filterIndexed { i, _ -> i % 3 == 1 }.min() in -0.6f..-0.15f)
    }

    @Test
    fun `the showcase has its path, its trees, its bushes and its three inhabitants`() {
        assertEquals(1, of(SceneryKind.PATH).size)
        assertEquals(Scenery.TREES, scenery.planting.plants.count { it.kind.tree })
        assertEquals(Scenery.BUSHES, scenery.planting.plants.count { it.kind == PlantKind.SHRUB })
        assertEquals(1, of(SceneryKind.RESIDENT).size)
        assertEquals(1, of(SceneryKind.DOG).size)
        assertEquals(1, of(SceneryKind.CAT).size)
        // the same on every run: nothing is drawn by lot
        val again = Scenery.of(scene)!!
        // (the mower's way is told apart by what it is: it is laid when the lawn is known)
        fun still(s: Scenery) = s.items.filter { it.kind != SceneryKind.MOWER && it.kind != SceneryKind.DOCK }.map { it.kind to it.motion }
        assertEquals(still(scenery), still(again))
        assertEquals(1, of(SceneryKind.MOWER).size)
        assertEquals(1, of(SceneryKind.DOCK).size)
        assertEquals(scenery.planting, again.planting)
    }

    @Test
    fun `trees and bushes stand on the lawn, clear of the house, of the dog's run and of one another`() {
        val b = scene.bounds
        val plants = scenery.planting.plants.map { Vec3(scenery.centreX + it.x, scenery.groundY, scenery.centreZ + it.z) }
        for (p in plants) {
            assertTrue("on the base", scenery.plot!!.inside(p.x - scenery.centreX, p.z - scenery.centreZ, 0.5))
            val outside = p.x < b.min.x - 1.5 || p.x > b.max.x + 1.5 || p.z < b.min.z - 1.5 || p.z > b.max.z + 1.5
            assertTrue("clear of the house: (${p.x}, ${p.z})", outside)
        }
        val dog = of(SceneryKind.DOG).single().motion as SceneryMotion.Loop
        for (p in plants) {
            val e = ((p.x - dog.cx) / dog.rx).let { it * it } + ((p.z - dog.cz) / dog.rz).let { it * it }
            assertTrue("outside the dog's run", e > 1.0)
        }
        for (i in plants.indices) for (j in i + 1 until plants.size) {
            assertTrue("two plants ${i} and ${j} apart", hypot(plants[i].x - plants[j].x, plants[i].z - plants[j].z) >= 1.5)
        }
    }

    @Test
    fun `a path leaves the way the door faces, however near the terrace's side lies to the house's`() {
        // a terrace across a corner: its side is 7 mm from the house's side, its front 15 mm from the house's front
        val house = Bounds(Vec3(0.0, 0.0, -0.015), Vec3(12.0575, 6.0, 9.0))
        val terrace = Bounds(Vec3(2.0, 0.0, 0.0), Vec3(12.05, 0.15, 2.0))
        val door = Bounds(Vec3(4.2, 0.15, 2.0), Vec3(5.2, 2.3, 2.1))
        val axis = PathAxis.from(house, terrace, door, 6.0, 4.5, 14.0)!!
        assertEquals(4.7, axis.startX, 1e-9)
        assertEquals(0.0, axis.startZ, 1e-9)
        assertEquals(-1.0, axis.dirZ, 1e-9)
        // a door in the side wall leaves by the side
        val side = PathAxis.from(house, terrace, Bounds(Vec3(11.9, 0.15, 0.5), Vec3(12.0, 2.3, 1.5)), 6.0, 4.5, 14.0)!!
        assertEquals(1.0, side.dirX, 1e-9)
        assertEquals(12.05, side.startX, 1e-9)
        // a balcony drawn out over the front (1437) hangs above the way and does not send it round the house
        val wider = house.copy(min = Vec3(0.0, 0.0, -1.0))
        val under = PathAxis.from(wider, terrace, door, 6.0, 4.5, 14.0) { _, _ -> 3.0 }!!
        assertEquals(4.7, under.startX, 1e-9)
        assertEquals(-1.0, under.dirZ, 1e-9)
        // OWNER (1442): a post or a frame that stands out beside the way does not send it round the house either
        val beside = PathAxis.from(wider, terrace, door, 6.0, 4.5, 14.0) { x, _ -> maxOf(0.0, x - 0.6) }!!
        assertEquals(4.7, beside.startX, 1e-9)
        assertEquals(0.0, beside.startZ, 1e-9)
        assertEquals(-1.0, beside.dirZ, 1e-9)
        // what stands right before the door does
        val closed = PathAxis.from(wider, terrace, door, 6.0, 4.5, 14.0) { _, z -> maxOf(0.0, z + 0.8) }!!
        assertEquals(1.0, closed.dirX, 1e-9)
    }

    @Test
    fun `the path leaves the paving at the entrance and ends inside the rim`() {
        val path = of(SceneryKind.PATH).single().motion as SceneryMotion.Still
        val terrace = scene.objects.first { it.id == "terrace-front-66" }.bounds
        val door = scene.objects.first { it.id == "opening-0-front-0-1-leaf" }.bounds
        assertEquals("opposite the door's middle", (door.min.x + door.max.x) / 2.0, path.x, 1e-6)
        assertTrue("at the paving's outer edge", abs(path.z - terrace.min.z) < 1e-6 || abs(path.z - terrace.max.z) < 1e-6)
        val axis = PathAxis.from(scene.bounds, terrace, door, scenery.centreX, scenery.centreZ, scenery.radius)!!
        val endX = axis.startX + axis.dirX * axis.length
        val endZ = axis.startZ + axis.dirZ * axis.length
        assertEquals("0.4 m inside the rim", scenery.radius - 0.4, hypot(endX - scenery.centreX, endZ - scenery.centreZ), 1e-6)
        assertTrue("it leads away from the house", hypot(endX - scenery.centreX, endZ - scenery.centreZ) > hypot(axis.startX - scenery.centreX, axis.startZ - scenery.centreZ))
        for (plant in scenery.planting.plants) {
            assertTrue("no plant on the path", axis.distanceTo(scenery.centreX + plant.x, scenery.centreZ + plant.z) > Scenery.PATH_WIDTH_M / 2.0 + 1.0)
        }
        // the cat sits on the paving, beside the door
        val cat = of(SceneryKind.CAT).single().motion as SceneryMotion.Sit
        assertTrue(cat.x in terrace.min.x..terrace.max.x && cat.z in terrace.min.z..terrace.max.z)
        assertEquals(terrace.max.y, cat.y, 1e-9)
        assertTrue("beside the door, not in it", abs(cat.x - (door.min.x + door.max.x) / 2.0) > 0.5)
    }

    @Test
    fun `the resident walks the deck to and fro and never leaves it`() {
        val deck = scene.objects.first { it.id == "terrace-rear-66" }.bounds
        val item = of(SceneryKind.RESIDENT).single()
        val walk = item.motion as SceneryMotion.Walk
        assertEquals(deck.max.y, walk.y, 1e-9)
        var t = 0L
        var farthest = 0.0
        val start = Scenery.placementAt(item, 0)
        val headings = HashSet<Long>()
        while (t < 120_000L) {
            val p = Scenery.placementAt(item, t)
            assertTrue("on the deck at $t", p.x in deck.min.x..deck.max.x && p.z in deck.min.z..deck.max.z)
            assertTrue("feet on the boards, or a little hop", p.y >= walk.y && p.y <= walk.y + 0.06)
            farthest = maxOf(farthest, hypot(p.x - start.x, p.z - start.z))
            headings.add(Math.round(p.yawDeg / 90.0))
            t += 100
        }
        assertTrue("it walks the deck's length", farthest > 3.0)
        assertTrue("it turns round at the ends", headings.size >= 2)
    }

    @Test
    fun `the dog runs round the house on the lawn, facing the way it goes`() {
        val item = of(SceneryKind.DOG).single()
        val b = scene.bounds
        var t = 0L
        var previous: SceneryPlacement? = null
        val quadrants = HashSet<Int>()
        while (t < 90_000L) {
            val p = Scenery.placementAt(item, t)
            assertTrue("on the base", hypot(p.x - scenery.centreX, p.z - scenery.centreZ) < scenery.radius - 1.0)
            assertFalse("never through the house", p.x > b.min.x && p.x < b.max.x && p.z > b.min.z && p.z < b.max.z)
            previous?.let { q ->
                val dx = p.x - q.x; val dz = p.z - q.z
                val fx = kotlin.math.sin(Math.toRadians(p.yawDeg)); val fz = kotlin.math.cos(Math.toRadians(p.yawDeg))
                assertTrue("it faces the way it runs", dx * fx + dz * fz > 0.0)
                assertTrue("at a dog's pace", hypot(dx, dz) / 0.2 in 0.8..3.0)
            }
            quadrants.add((if (p.x > scenery.centreX) 1 else 0) + (if (p.z > scenery.centreZ) 2 else 0))
            previous = p
            t += 200
        }
        assertEquals("all the way round", 4, quadrants.size)
    }

    @Test
    fun `every shape is closed and faces outward`() {
        val shapes = mapOf(
            "base" to SceneryShapes.base(Brow.of(Plot(PlotShape.ROUND, 12.0, 12.0, 12.0, 12.0))), "resident" to SceneryShapes.resident(), "dog" to SceneryShapes.dog(), "cat" to SceneryShapes.cat(), "path" to SceneryShapes.path(6.0),
        )
        for ((name, meshes) in shapes) for (mesh in meshes) {
            assertTrue("$name ${mesh.tone}", mesh.triangleCount > 0)
            assertEquals(mesh.positions.size, mesh.normals.size)
            var volume = 0.0
            for (t in 0 until mesh.triangleCount) {
                val p = mesh.positions; val i = t * 9
                // a unit normal per vertex, on the side the triangle faces
                val ux = p[i + 3] - p[i]; val uy = p[i + 4] - p[i + 1]; val uz = p[i + 5] - p[i + 2]
                val vx = p[i + 6] - p[i]; val vy = p[i + 7] - p[i + 1]; val vz = p[i + 8] - p[i + 2]
                val gx = uy * vz - uz * vy; val gy = uz * vx - ux * vz; val gz = ux * vy - uy * vx
                var agree = 0f
                for (v in 0 until 3) {
                    val nx = mesh.normals[i + v * 3]; val ny = mesh.normals[i + v * 3 + 1]; val nz = mesh.normals[i + v * 3 + 2]
                    assertEquals("$name: unit normal", 1f, sqrt(nx * nx + ny * ny + nz * nz), 1e-4f)
                    agree += gx * nx + gy * ny + gz * nz
                }
                assertTrue("$name ${mesh.tone}: triangle $t faces its normals", agree > 0f)
                // signed volume: a closed, outward-facing solid has a positive one
                volume += (p[i] * (p[i + 4] * p[i + 8] - p[i + 5] * p[i + 7]) - p[i + 1] * (p[i + 3] * p[i + 8] - p[i + 5] * p[i + 6]) + p[i + 2] * (p[i + 3] * p[i + 7] - p[i + 4] * p[i + 6])) / 6.0
            }
            // the base's lawn is an open cap (its soil closes it); every other mesh is a set of closed solids
            if (!(name == "base")) assertTrue("$name ${mesh.tone}: outward (volume $volume)", volume > 0.0)
        }
        // the resident is half head: the manner the owner asked for
        val resident = SceneryShapes.resident()
        val top = resident.flatMap { m -> m.positions.filterIndexed { i, _ -> i % 3 == 1 } }.max()
        val head = resident.first { it.tone == SceneryTone.SKIN }.positions.filterIndexed { i, _ -> i % 3 == 1 }
        assertTrue("about 1.4 m tall", top in 1.3f..1.5f)
        assertTrue("half of it head", (head.max() - 0.68f) / top > 0.45f)
    }

    @Test
    fun `a placement is a rigid move, and an item grows in from nothing`() {
        fun apply(m: FloatArray, x: Float, y: Float, z: Float) = floatArrayOf(m[0] * x + m[4] * y + m[8] * z + m[12], m[1] * x + m[5] * y + m[9] * z + m[13], m[2] * x + m[6] * y + m[10] * z + m[14])
        val still = Scenery.matrix(SceneryPlacement(3.0, 1.0, -2.0, 0.0))
        assertArrayEquals(floatArrayOf(3f, 1f, -1f), apply(still, 0f, 0f, 1f), 1e-6f)
        // facing 90 degrees: the item's +z points along +x
        val turned = Scenery.matrix(SceneryPlacement(0.0, 0.0, 0.0, 90.0))
        assertArrayEquals(floatArrayOf(1f, 0f, 0f), apply(turned, 0f, 0f, 1f), 1e-6f)
        // a lean keeps the foot where it is and moves the top
        val leant = Scenery.matrix(SceneryPlacement(5.0, 0.0, 5.0, 0.0, leanDeg = 3.0))
        assertArrayEquals(floatArrayOf(5f, 0f, 5f), apply(leant, 0f, 0f, 0f), 1e-6f)
        val top = apply(leant, 0f, 4f, 0f)
        assertTrue(abs(top[2] - 5f) > 0.15f && abs(top[1] - 4f) < 0.02f)
        // grown in: nothing at 0, half size at 0.5 about its foot
        assertArrayEquals(floatArrayOf(3f, 1f, -2f), apply(Scenery.matrix(SceneryPlacement(3.0, 1.0, -2.0, 0.0), 0.0), 1f, 2f, 3f), 1e-6f)
        assertArrayEquals(floatArrayOf(3.5f, 2f, -0.5f), apply(Scenery.matrix(SceneryPlacement(3.0, 1.0, -2.0, 0.0), 0.5), 1f, 2f, 3f), 1e-6f)
        assertFalse(of(SceneryKind.BASE).single().moves)
    }

    @Test
    fun `the lawn is the look's own ground, and the storybook look repaints the rest`() {
        val ground = floatArrayOf(0.2f, 0.4f, 0.1f)
        for (mode in PresentationMode.entries) assertArrayEquals(ground, SceneryPalette.colourOf(SceneryTone.GRASS, mode, ground), 0f)
        for (tone in SceneryTone.entries) for (mode in PresentationMode.entries) {
            val c = SceneryPalette.colourOf(tone, mode, ground)
            assertTrue("$tone $mode", c.size == 3 && c.all { it in 0f..1f })
        }
        val leaf = SceneryPalette.colourOf(SceneryTone.LEAF, PresentationMode.REALISTIC, ground)
        assertTrue("leaves are green", leaf[1] > leaf[0] && leaf[1] > leaf[2])
        assertFalse(SceneryPalette.colourOf(SceneryTone.SHIRT, PresentationMode.FAIRYTALE, ground).contentEquals(SceneryPalette.colourOf(SceneryTone.SHIRT, PresentationMode.REALISTIC, ground)))
        assertArrayEquals(SceneryPalette.colourOf(SceneryTone.DARK, PresentationMode.FAIRYTALE, ground), SceneryPalette.colourOf(SceneryTone.DARK, PresentationMode.REALISTIC, ground), 0f)
    }

    @Test
    fun `every scene of the build gets a base, and none an item off it`() {
        for (s in TestScenes.all) {
            val made = Scenery.of(s)
            if (s.objects.none { it.hasGeometry }) continue
            assertNotNull(s.key, made)
            made!!
            assertEquals(s.key, 1, made.items.count { it.kind == SceneryKind.BASE })
            for (item in made.items) for (t in listOf(0L, 7_000L, 31_000L)) {
                val p = Scenery.placementAt(item, t)
                assertTrue("${s.key} ${item.kind} on the base", made.plot!!.inside(p.x - made.centreX, p.z - made.centreZ))
                assertTrue(p.x.isFinite() && p.y.isFinite() && p.z.isFinite() && p.yawDeg.isFinite())
            }
        }
    }

    @Test
    fun `the scenery belongs to the home looks, and to nothing in the model`() {
        for (mode in PresentationMode.entries) assertEquals("$mode", mode.family == com.buildplan.preview.presentation.LookFamily.HOME, mode.showsScenery)
        // MODEL, the working look, lays no ground: the renderer shows no scenery there
        assertEquals(null, PresentationMode.MODEL.look(com.buildplan.preview.render.RenderStyle.CONSTRUCTION).ground)
        for (mode in listOf(PresentationMode.REALISTIC, PresentationMode.DETAILED, PresentationMode.FAIRYTALE, PresentationMode.COZY, PresentationMode.DUSK)) {
            assertNotNull("$mode lays a ground for the base", mode.look(com.buildplan.preview.render.RenderStyle.CONSTRUCTION).ground)
        }
        // support for the presentation: no item carries an object's id, so none can be picked or hidden as an element
        assertTrue(SceneryKind.entries.none { kind -> scene.objects.any { it.kind.equals(kind.name, ignoreCase = true) } })
    }

    /** A developer's aid, never run by the build: with BUILDPLAN_SCENERY_DUMP set, the showcase's scenery as JSON at that path. */
    @Test
    fun `dump for the check renderer`() {
        val path = System.getenv("BUILDPLAN_SCENERY_DUMP") ?: return
        val clock = (System.getenv("BUILDPLAN_SCENERY_CLOCK") ?: "9000").toLong()
        val ground = floatArrayOf(0.20f, 0.25f, 0.11f)
        val out = StringBuilder("[")
        fun dump(item: SceneryItem) {
            val m = Scenery.matrix(Scenery.placementAt(item, clock))
            for (mesh in item.meshes) {
                val c = SceneryPalette.colourOf(mesh.tone, PresentationMode.REALISTIC, ground)
                if (out.length > 1) out.append(',')
                out.append("{\"tone\":\"${mesh.tone}\",\"linear\":[${c.joinToString(",")}],\"positions\":[")
                val p = mesh.positions
                val world = FloatArray(p.size)
                for (i in p.indices step 3) {
                    world[i] = m[0] * p[i] + m[4] * p[i + 1] + m[8] * p[i + 2] + m[12]
                    world[i + 1] = m[1] * p[i] + m[5] * p[i + 1] + m[9] * p[i + 2] + m[13]
                    world[i + 2] = m[2] * p[i] + m[6] * p[i + 1] + m[10] * p[i + 2] + m[14]
                }
                out.append(world.joinToString(",")).append("]}")
            }
        }
        scenery.items.forEach(::dump)
        File(path).writeText(out.append("]").toString())
    }
}
