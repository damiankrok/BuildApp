package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.GeometryPart
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class GardenTest {
    private val scene = TestScenes.scene("marcowki-c-v35501")

    private val line = FenceLine(scene)

    @Test fun changingOneBoundaryPreservesOtherThreeAndSurvivesReload() {
        val b = scene.bounds
        val rect = Plot.preset(b, PlotShape.RECTANGLE)
        for (i in 0..3) {
            val p = line.move(rect,i, 2.5)
            assertEquals(PlotShape.CUSTOM, p.shape)
            assertEquals(p, line.decode(p.encode()))
            assertEquals(2.5, (p.width+p.depth)-(rect.width+rect.depth), 0.051)
            val limit = line.move(p,i,-1000.0)
            // It stops at the wall, or before it at a terrace.
            val reached = line.clearance(limit,i)
            if (reached > 1e-6) assertEquals(PlotLimit.TERRACE,line.moveSide(limit,i,-0.3).limit)
            assertEquals(reached+1.0,line.clearance(line.move(limit,i,1.0),i),1e-3)
        }
        assertEquals(Plot.preset(b),line.decode("CUSTOM|NaN|4|5|6"))
    }

    @Test fun roundToCustomPreservesEveryUntouchedRadiusAcrossReloads() {
        val b = scene.bounds
        val circle = Plot.preset(b, PlotShape.ROUND)
        for (i in 0..3) {
            val shape = line.move(circle,i,-2.0)
            var restored = shape
            repeat(3) { restored = line.decode(restored.encode()) }
            assertEquals(shape,restored)
            assertEquals(3,listOf(restored.west,restored.east,restored.rear,restored.front).count { it == circle.east })
        }
    }

    @Test fun boundaryStopsAtTheCornersAndNeverFencesAcrossTheWall() {
        val preset = Plot.preset(scene.bounds, PlotShape.RECTANGLE)
        for (edges in (0..3).map { listOf(it) } + listOf((0..3).toList())) {
            // As an older version let it be drawn, terraces or no.
            val tight = Plots.tight(line).let { t -> line.decode("CUSTOM|" + listOf(2,0,3,1).joinToString("|") { i -> listOf(if (i in edges) t else preset).first().let { p -> when (i) { 0 -> p.east; 1 -> p.front; 2 -> p.west; else -> p.rear } }.toString() }) }
            val metre = line.decode("CUSTOM|" + listOf(2,0,3,1).joinToString("|") { i -> (if (i in edges) Plots.tight(line) else preset).let { p -> when (i) { 0 -> p.east; 1 -> p.front; 2 -> p.west; else -> p.rear } }.let { if (i in edges) it + 1.0 else it }.toString() })
            assertEquals(tight,line.decode(tight.encode()))
            assertTrue(line.anchors(metre,0.0).isEmpty())
            for (edge in edges) assertEquals(1.0,line.clearance(metre,edge),1e-5)
            val lot = Garden.build(scene,tight)!!
            // The garage is recessed behind a projecting pier. Even at zero
            // front setback it retains a gate which slides away from the pier.
            assertTrue(lot.gate.isNotEmpty())
            assertTrue(lot.slide.length > 2.75)
            val runs = line.anchors(tight,Plot.grade(scene))
            assertTrue(runs.size >= edges.size)
            for ((a,b) in runs) {
                for (corner in listOf(a,b)) assertTrue(lot.posts.any { (it-corner).length < 0.002 })
                val dir = (b-a).normalized()
                assertFalse(lot.posts.any { p ->
                    val t = (p-a) dot dir
                    t > 0.002 && t < (b-a).length-0.002 && (p-a-dir*t).length < 0.002
                })
                if ((b-a).length > 0.35) {
                    val mid = (a+b)*0.5
                    assertFalse(lot.panels.any { v -> hypot(v.x-mid.x,v.z-mid.z) < 0.10 })
                }
            }
        }
    }

    @Test fun theGarageDeckCapsTheRoomAndTheWallFinishIsFlush() {
        val joins = RoofJunctions(scene)
        assertTrue(joins.decks.isNotEmpty())
        assertTrue(joins.aligned.isNotEmpty())
        for ((key,points) in joins.aligned) {
            val original = scene.objectById(key)!!.positions
            assertNotSame(points,original)
            assertTrue(points.indices.any { points[it] != original[it] })
            assertTrue(points.indices.all { abs(points[it]-original[it]) < 0.046f })
        }
        val field = RoomIrradiance.bake(scene,RoomLight.candidates(scene),joins)!!
        assertTrue((field.cells.indices step 4).any { i ->
            field.cells[i+1].toInt()!=0 && (field.cells[i+3].toInt() and 255) in 60..172
        })
    }

    @Test fun drivewayAndLightCapsReachFenceForEachShape() {
        for (shape in PlotShape.entries) {
            val plot = Plot.preset(scene.bounds,shape)
            val lot = Garden.build(scene,plot)!!
            val c = scene.bounds.center
            assertTrue(lot.gate.isNotEmpty() && lot.slide.length > 2.9)
            assertTrue(lot.inlays.isNotEmpty() && lot.paving.isNotEmpty())
            assertTrue(lot.posts.size > 10)
            assertEquals(36*lot.posts.size,lot.caps.size)
            val m = FloatArray(16).apply { this[0]=1f; this[10]=1f }
            for (u in listOf(0f,0.5f,1f)) {
                lot.placeGate(u,m)
                for (v in lot.gate) {
                    val x = m[0]*v.x + m[8]*v.z + m[12] - c.x
                    val z = m[2]*v.x + m[10]*v.z + m[14] - c.z
                    if (plot.round) assertTrue(hypot(x,z) < plot.east)
                    else assertTrue(x in -plot.west..plot.east && z in -plot.rear..plot.front)
                }
            }
            for (p in lot.posts) {
                val x = p.x-c.x
                val z = p.z-c.z
                val distance = if (plot.round) plot.east - hypot(x,z)
                    else minOf(plot.west+x,plot.east-x,plot.rear+z,plot.front-z)
                assertEquals(0.31,distance,1e-5)
                assertEquals(Plot.grade(scene)+lot.scenery.terrain.at(p.x,p.z),p.y,1e-5)
            }
        }
    }

    @Test fun theWicketFillsItsGapAndOpensIntoThePlot() {
        for (shape in PlotShape.entries) {
            val plot = Plot.preset(scene.bounds,shape)
            val lot = Garden.build(scene,plot)!!
            val c = scene.bounds.center
            assertTrue("$shape", lot.wicket.isNotEmpty())
            val m = FloatArray(16).apply { this[0]=1f; this[5]=1f; this[10]=1f; this[15]=1f }
            fun placed(u: Float): List<Pair<Double, Double>> {
                lot.placeWicket(u,m)
                return lot.wicket.map { m[0]*it.x + m[8]*it.z + m[12] to m[2]*it.x + m[10]*it.z + m[14] }
            }
            val shut = placed(0f)
            for ((p,q) in lot.wicket.zip(shut)) assertTrue(hypot(p.x-q.first,p.z-q.second) < 1e-4)
            // Between its two posts there is nothing but the leaf.
            val ends = lot.posts.sortedBy { p -> shut.minOf { hypot(p.x-it.first,p.z-it.second) } }.take(2)
            val width = (ends[0]-ends[1]).length
            assertTrue("$shape $width", width in 0.8..1.5)
            fun room(x: Double, z: Double) = if (plot.round) plot.east - hypot(x-c.x,z-c.z)
                else minOf(plot.west+x-c.x,plot.east-x+c.x,plot.rear+z-c.z,plot.front-z+c.z)
            for (u in listOf(0.2f,0.5f,1f)) for ((x,z) in placed(u)) assertTrue("$shape $u", room(x,z) > 0.2)
            // Open, it stands clear of the way in.
            assertTrue("$shape", placed(1f).maxOf { room(it.first,it.second) } > 0.31 + width*0.8)
        }
    }

    @Test fun interiorLightingAndOutsideRevealsDoNotShareTexels() {
        for (model in listOf(scene,TestScenes.scene("bakopy-g2e-v3620"))) {
            val field = RoomIrradiance.bake(model, RoomLight.candidates(model))!!
            assertEquals(field.levels.size*160*160*4,field.cells.size)
            var room = 0
            var outside = 0
            for (i in field.cells.indices step 4) {
                val inside = field.cells[i+1].toInt()!=0
                if (field.cells[i].toInt()!=0) {
                    room++
                    assertTrue(inside)
                }
                if (field.cells[i+2].toInt()!=0) {
                    outside++
                    assertFalse(inside)
                }
            }
            assertTrue(room>0 && outside>0)
        }
    }

    @Test fun guardBelongsToTheUpperSlab() {
        val details = SeasonalDetails(scene)
        assertTrue(details.guards.isNotEmpty())
        for ((key, points) in details.guards) {
            val owner = scene.objectById(key)!!
            assertTrue(owner.parts.any { it.part == GeometryPart.SLAB })
            assertTrue(points.isNotEmpty())
            assertTrue(abs(points.maxOf { it.y } - owner.bounds.max.y - 1.073) < 0.03)
        }
    }

    /** OWNER (1412): nothing under the island is painted into the sky; the sky box is the analytic sky alone. */
    @Test fun skyBoxHoldsNoPaintedCloudsOrRidges() {
        val sky = CinematicLook.BACKDROP
        val face = sky.cubemap(32, 1, gain = 1.9f).single()
        val dir = FloatArray(3)
        val rgb = FloatArray(3)
        var o = 0
        for (f in 0 until 6) for (y in 0 until 32) for (x in 0 until 32) {
            ProceduralSky.faceDirection(f, x, y, 32, dir)
            sky.radiance(dir[0], dir[1], dir[2], rgb)
            for (c in 0..2) assertEquals(rgb[c] * 1.9f, face[o + c], 1e-6f)
            o += 4
        }
    }
}
