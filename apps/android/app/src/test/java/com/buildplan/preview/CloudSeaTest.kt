package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.render.textureRows
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** OWNER (1412): the clouds under the island are opaque, modelled and fixed in the world; spires stand out of them. */
class CloudSeaTest {
    private val scene = TestScenes.scene(OpeningMotionTest.SHOWCASE)

    @Test fun deckIsOneOpaqueSheetFarBeyondSightWithinBudget() {
        val m = CloudSea.clouds
        assertSame(m, CloudSea.clouds)
        assertTrue("${m.triangleCount}", m.triangleCount in 90_000..125_000)
        assertTrue(m.vertexCount <= 65535)
        assertEquals(m.indices.size, CloudSea.slices.last())
        assertEquals(CloudSea.SLICES + 1, CloudSea.slices.size)
        assertTrue(CloudSea.RADIUS >= 100)
        // Seen from above the whole circle is covered: a ray down at any place meets the cloud.
        val p = m.positions
        val lit = HashSet<Long>()
        var far = 0.0
        for (t in m.indices.indices step 3) {
            val a = m.indices[t] * 3; val b = m.indices[t + 1] * 3; val c = m.indices[t + 2] * 3
            val x = (p[a] + p[b] + p[c]) / 3; val z = (p[a + 2] + p[b + 2] + p[c + 2]) / 3
            val r = hypot(x, z).toDouble()
            far = max(far, r)
            if (r > 0.2) lit += (ln(r) * 12).roundToInt() * 1000L + ((atan2(z, x) / (2 * PI) + 1) % 1.0 * 60).toInt()
        }
        assertTrue("$far", far > 0.97 * CloudSea.RADIUS)
        for (k in (ln(0.25) * 12).toInt()..(ln(100.0) * 12).toInt()) for (a in 0 until 60) assertTrue("a hole at ${exp(k / 12.0)} spans, $a", k * 1000L + a in lit)
        for (v in 0 until m.vertexCount) {
            val y = p[v * 3 + 1]
            val rho = hypot(p[v * 3].toDouble(), p[v * 3 + 2].toDouble())
            assertTrue(y.isFinite() && abs(y) < 3 * CloudSea.cell(rho))
            val n = m.normals
            assertEquals(1.0, sqrt((n[v * 3] * n[v * 3] + n[v * 3 + 1] * n[v * 3 + 1] + n[v * 3 + 2] * n[v * 3 + 2]).toDouble()), 1e-4)
        }
        // Heaped heads, not a sheet: a good share leans more than 30° and some of it bulges over its own foot.
        // Heaped where the camera can look into it; far off the heaps are rounded on purpose, but it is no plain either.
        val near = (0 until m.vertexCount).filter { hypot(m.positions[it * 3], m.positions[it * 3 + 2]) < 10f }
        fun steep(of: Iterable<Int>) = of.count { m.normals[it * 3 + 1] < 0.87f }
        assertTrue("${steep(near)} of ${near.size}", steep(near) > near.size / 4)
        assertTrue("${steep(0 until m.vertexCount)} of ${m.vertexCount}", steep(0 until m.vertexCount) > m.vertexCount / 6)
        assertTrue((0 until m.vertexCount).count { m.normals[it * 3 + 1] < -0.02f } > m.vertexCount / 200)
    }

    @Test fun rocksStandInTheCloudNearMiddleAndFarAndStayBelowTheCamera() {
        val sites = Massifs.sites
        assertTrue(sites.count { it.kind == Massifs.Kind.NEAR } >= 4)
        assertTrue(sites.count { it.kind == Massifs.Kind.RANGE } >= 8)
        assertEquals(2, sites.count { it.kind == Massifs.Kind.ISLAND })
        assertTrue(sites.maxOf { it.distance } > 50)
        val all = Massifs.all
        assertSame(all, Massifs.all)
        assertTrue("${all.rock.triangleCount}", all.rock.triangleCount < 90_000)
        assertTrue("${all.leaves.triangleCount}", all.leaves.triangleCount < 36_000)
        assertEquals(all.rock.indices.size, all.rockStarts.last())
        assertEquals(all.leaves.indices.size, all.leafStarts.last())
        assertEquals(all.clear.size + 1, all.rockStarts.size)
        // Within the camera's reach every rock, trees included, stays under the camera's lowest eye.
        for (m in listOf(all.rock, all.leaves)) for (v in 0 until m.vertexCount) {
            val r = hypot(m.positions[v * 3], m.positions[v * 3 + 2])
            if (r < CloudSea.CAMERA_REACH) assertTrue("$r ${m.positions[v * 3 + 1]}", m.positions[v * 3 + 1] < CloudSea.CAMERA_CLEARANCE - 0.05)
        }
        // Each part keeps the distance it promises.
        for (k in all.clear.indices) for (i in all.rockStarts[k] until all.rockStarts[k + 1]) {
            val v = all.rock.indices[i]
            assertTrue(hypot(all.rock.positions[v * 3], all.rock.positions[v * 3 + 2]) > all.clear[k] - 0.15)
        }
    }

    /** The mist is measured from the cloud beside the rock, so that height must be the drawn cloud's. */
    @Test fun heightOfTheCloudFollowsTheDrawnDeck() {
        val m = CloudSea.clouds
        var off = 0
        var n = 0
        for (v in 0 until m.vertexCount step 7) {
            val x = m.positions[v * 3]; val z = m.positions[v * 3 + 2]; val r = hypot(x, z)
            if (r !in 1f..12f || m.normals[v * 3 + 1] < 0.8f) continue
            n++
            if (abs(CloudSea.heightAt(x, z) - m.positions[v * 3 + 1]) > 0.35 * CloudSea.cell(r.toDouble())) off++
        }
        assertTrue("$off of $n", n > 300 && off < n / 12)
    }

    @Test fun thePicturesRepeatWithoutASeamAndKeepTheirCoverageFarAway() {
        for (p in listOf(WorldTextures.stone(), WorldTextures.billows(), WorldTextures.water())) {
            val a = p.levels[0]; val n = p.size
            fun at(x: Int, y: Int, c: Int) = a[(y * n + x) * 4 + c].toInt() and 255
            for (c in 0..3) {
                // As rough as the lines right beside it: a crack may run along the edge, a seam would stand alone.
                fun rows(m: Int) = (0 until n).sumOf { abs(at(it, m % n, c) - at(it, (m + n - 1) % n, c)) }
                fun columns(m: Int) = (0 until n).sumOf { abs(at(m % n, it, c) - at((m + n - 1) % n, it, c)) }
                assertTrue("rows of $n, $c", rows(0) < 2.5 * listOf(1, 2, n - 1, n - 2).maxOf { rows(it) } + 2 * n)
                assertTrue("columns of $n, $c", columns(0) < 2.5 * listOf(1, 2, n - 1, n - 2).maxOf { columns(it) } + 2 * n)
            }
            assertEquals(n * n * 4, p.levels.single().size)
        }
        val leaves = WorldTextures.leaves()
        fun covered(l: ByteArray) = (3 until l.size step 4).count { (l[it].toInt() and 255) > 127 } * 4.0 / l.size
        assertEquals(covered(leaves.levels[0]), covered(leaves.levels[4]), 0.12)
        assertEquals(1, leaves.levels.last().size / 4)
    }

    /** The engine's Android binding sizes the pixels by the height shifted once more by the level; every region must survive that. */
    @Test fun everyLevelIsUploadedInRowsTheBindingCountsRight() {
        for (level in 0..9) {
            val side = 512 shr level
            var next = 0
            textureRows(level, side) { y, height ->
                assertEquals(next, y)
                assertEquals(height, max(1, height shr level))
                next += height
            }
            assertEquals(side, next)
        }
    }

    @Test fun theWorldsLightFollowsTheLook() {
        fun light(phase: SunPhase, sky: SkyCover = SkyCover.CLEAR, falls: Falling = Falling.NOTHING) = CinematicLook.look(EffectsQuality.FULL, HouseWeather(phase, sky, falls = falls)).let { WorldLight.of(it, snow = if (falls == Falling.SNOW) 1f else 0f) }
        val day = light(SunPhase.DAY); val dusk = light(SunPhase.DUSK); val night = light(SunPhase.NIGHT)
        assertTrue(day.sun.sum() > 4 * dusk.sun.sum() && dusk.sun[0] > dusk.sun[2])
        assertTrue(day.sun.sum() > 5 * night.sun.sum() && night.above[2] > night.above[0])
        assertTrue(light(SunPhase.DAY, SkyCover.OVERCAST, Falling.RAIN).sun.sum() < 0.5 * day.sun.sum())
        assertEquals(1f, light(SunPhase.DAY, SkyCover.OVERCAST, Falling.SNOW).snow, 0f)
        assertTrue(day.toSun[1] > 0.4f)
        // The looks without a sky picture light the rock too, never black in its shade.
        for (mode in PresentationMode.entries) if (mode.showsScenery && mode != PresentationMode.CINEMATIC) {
            val l = WorldLight.of(mode.look(com.buildplan.preview.render.RenderStyle.CONSTRUCTION, EffectsQuality.FULL))
            for (c in 0..2) assertTrue("$mode", l.above[c] > l.below[c] && l.below[c] > 0.03f && l.above[c] < 1.5f)
        }
        val turned = WorldLight.of(CinematicLook.look(EffectsQuality.FULL), floatArrayOf(0f, -1f, 0f))
        assertArrayEquals(floatArrayOf(0f, 1f, 0f), turned.toSun, 1e-6f)
    }

    @Test fun theEyeStaysAboveTheDeckAndEverythingWithinReachStaysBelowIt() {
        val span = 20.0
        val deck = -35.0
        // The farthest orbit (14 house radii, at most ~11 spans) at the lowest pitch would sink into the deck.
        val far = CloudSea.minimumPitch(4.0, 11 * span, deck, span)!!
        assertTrue(far > -10.0)
        val eye = 4.0 + 11 * span * sin(Math.toRadians(far))
        assertEquals(deck + CloudSea.CAMERA_CLEARANCE * span, eye, 1e-6)
        // Close to the house every pitch the orbit allows (down to −10°) stays free.
        assertTrue((CloudSea.minimumPitch(4.0, 10.0, deck, span) ?: -90.0) < -10.0)
        assertNull(CloudSea.minimumPitch(4.0, 2.0, deck, span))
        // The deck's crests stay below the lowest eye everywhere the camera can go.
        val m = CloudSea.clouds
        for (v in 0 until m.vertexCount) {
            val rho = hypot(m.positions[v * 3].toDouble(), m.positions[v * 3 + 2].toDouble())
            if (rho < CloudSea.CAMERA_REACH) assertTrue("$rho ${m.positions[v * 3 + 1]}", m.positions[v * 3 + 1] < CloudSea.CAMERA_CLEARANCE - 0.3)
        }
    }

    @Test fun anchorFollowsThePlotNotTheCamera() {
        val plot = Plot.preset(scene.bounds)
        val garden = Garden.build(scene, plot)!!
        val span = IslandSky.span(plot, scene.bounds.radius).toDouble()
        val y = garden.scenery.groundY + CloudSea.level(plot)
        val m = CloudSea.anchor(3.0, y, -2.0, span)
        // The deck's centre lands under the island's axis at the deck level; one unit is one span.
        assertArrayEquals(floatArrayOf(3f, y.toFloat(), -2f, 1f), m.copyOfRange(12, 16), 1e-5f)
        for (k in listOf(0, 5, 10)) assertEquals(span, m[k].toDouble(), 1e-5)
        // The rock's tip is in the cloud, its body above it.
        assertTrue(CloudSea.level(plot) < -Scenery.BASE_THICK_M - 0.8 * FloatingIsland.depth(plot))
        assertTrue(CloudSea.level(plot) > -Scenery.BASE_THICK_M - FloatingIsland.depth(plot))
        // A plot change moves the same bytes; it never regenerates the deck.
        val other = Plot(PlotShape.CUSTOM, 7.3, 18.6, 9.0, 14.2)
        assertSame(CloudSea.clouds, CloudSea.clouds)
        assertNotEquals(CloudSea.level(plot), CloudSea.level(other), 1e-6)
    }
}
