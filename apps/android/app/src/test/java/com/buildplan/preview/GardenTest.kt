package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.GeometryPart
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class GardenTest {
    private val scene = TestScenes.scene("marcowki-c-v35501")

    @Test fun changingOneBoundaryPreservesOtherThreeAndSurvivesReload() {
        val b = scene.bounds
        val rect = Plot.preset(b, PlotShape.RECTANGLE)
        for (i in 0..3) {
            val p = rect.move(i, 2.56, b)
            assertEquals(PlotShape.CUSTOM, p.shape)
            assertEquals(p, Plot.decode(b,p.encode()))
            assertEquals(2.5, (p.width+p.depth)-(rect.width+rect.depth), 0.001)
            val limit = p.move(i,-1000.0,b)
            assertTrue(limit.west > b.size.x/2 && limit.east > b.size.x/2)
            assertTrue(limit.rear > b.size.z/2 && limit.front > b.size.z/2)
        }
        assertEquals(Plot.preset(b),Plot.decode(b,"CUSTOM|NaN|4|5|6"))
    }

    @Test fun roundToCustomPreservesEveryUntouchedRadiusAcrossReloads() {
        val b = scene.bounds
        val circle = Plot.preset(b)
        for (i in 0..3) {
            val shape = circle.move(i,-2.0,b)
            var restored = shape
            repeat(3) { restored = Plot.decode(b,restored.encode()) }
            assertEquals(shape,restored)
            assertEquals(3,listOf(restored.west,restored.east,restored.rear,restored.front).count { it == circle.east })
        }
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
                assertEquals(Plot.grade(scene),p.y,1e-5)
            }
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

    @Test fun snowCapsBelongToTheirRoofAndGuardBelongsToTheUpperSlab() {
        val details = SeasonalDetails(scene)
        val roofs = scene.objects.filter { o -> o.parts.any { it.part in RoofCover.COVERED_PARTS } }
        assertTrue(roofs.isNotEmpty())
        assertTrue(roofs.any { o -> (details.snow[o.id]?.maxOf { it.y } ?: 0.0) > o.bounds.max.y + 0.045 })
        assertTrue(details.guards.isNotEmpty())
        for ((key, points) in details.guards) {
            val owner = scene.objectById(key)!!
            assertTrue(owner.parts.any { it.part == GeometryPart.SLAB })
            assertTrue(points.isNotEmpty())
            assertTrue(abs(points.maxOf { it.y } - owner.bounds.max.y - 1.073) < 0.03)
        }
    }

    @Test fun mountainsAffectOnlyTheHorizon() {
        val sky = CinematicLook.SKY
        val plain = sky.cubemap(32,1).single()
        val landscape = sky.cubemap(32,1, landscape=true).single()
        assertFalse(plain.contentEquals(landscape))
        assertArrayEquals(plain.copyOfRange(8192,16384),landscape.copyOfRange(8192,16384),0f)
        assertTrue(landscape.all { it.isFinite() && it >= 0f })
    }
}
