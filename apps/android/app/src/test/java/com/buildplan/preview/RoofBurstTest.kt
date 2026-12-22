package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.ViewerState
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

/** What the tiles' wave throws off a roof: where it starts, when, where it goes and how much of it there is. */
class RoofBurstTest {
    private val scenes = listOf("marcowki-c-v35501", "anna-v35421", "lyon-v35421", "bakopy-g2e-v3620", "demo").map(TestScenes::scene)

    private class Case(val scene: com.buildplan.preview.scene.ModelScene, val tiles: RoofCoverBatch, val ground: Double, val snow: List<RoofBurst.Cloud>, val rain: List<RoofBurst.Cloud>) {
        val roof = requireNotNull(scene.objectById(tiles.objectId))
        val planes = RoofCover.planesOf(roof)
        /** How far [p] stands off the nearest slope it is over, square to the slope, or null past every edge. */
        fun over(p: Vec3) = planes.filter { q -> val d = p - q.origin; listOf(-0.25, 0.0, 0.25).any { t -> q.coverage((d dot q.up) + t).any { (d dot q.across) in it[0] - 0.25..it[1] + 0.25 } } }
            .minOfOrNull { q -> abs((p - q.origin) dot q.normal) }
    }

    private val cases by lazy {
        scenes.mapNotNull { s ->
            val tiles = RoofCover.of(s).maxByOrNull { it.tileCount } ?: return@mapNotNull null
            val ground = Plot.grade(s)
            fun make(snow: Boolean) = RoofBurst.of(s, tiles.objectId, tiles, ground, snow).map { it.cloud }
            Case(s, tiles, ground, make(true), make(false))
        }
    }

    @Test fun everythingLeavesTheRoofWhereAndWhenTheCrestIs() {
        for (c in cases) for (cloud in c.snow + c.rain) for (i in 0 until cloud.count) {
            // A cloud that starts where a piece goes over the eaves or lands is not born on the slope.
            if (cloud.kind == RoofBurst.Kind.POWDER && cloud.field(i, 12) > 0.1f) continue
            val born = cloud.field(i, RoofBurst.BORN)
            val p = cloud.at(i, born)
            val over = c.over(p)
            assertNotNull("${c.scene.key} ${cloud.kind} $i starts beside the roof", over)
            assertTrue("${c.scene.key} ${cloud.kind} $i starts $over m off the slope", over!! < 0.45)
            val front = RoofRipple.front(c.roof.bounds, born * 1000f / RoofRipple.DURATION_MS)
            val away = RoofRipple.crest(c.roof.bounds, p.x, p.z, front.toDouble())
            assertTrue("${c.scene.key} ${cloud.kind} $i leaves $away m from the crest", abs(away) < 1.93)
            assertTrue(born in 0f..RoofRipple.DURATION_MS / 1000f)
        }
    }

    @Test fun everyWayIsFiniteAndEndsBelowItsRoof() {
        for (c in cases) for (cloud in c.snow + c.rain) {
            assertTrue(cloud.pieces.all { it.isFinite() })
            assertTrue("${cloud.lasts}", cloud.lasts < 9f)
            var hanging = 0
            for (i in 0 until cloud.count) {
                val born = cloud.field(i, RoofBurst.BORN)
                val end = cloud.field(i, RoofBurst.END)
                for (s in 0..20) assertTrue(cloud.at(i, born + end * s / 20f).isFinite())
                if (cloud.kind != RoofBurst.Kind.CHUNKS) continue
                val last = cloud.at(i, born + end)
                assertTrue("${c.scene.key} $i goes under the lawn: ${last.y - c.ground}", last.y > c.ground - 0.35)
                val on = c.over(last)
                val eaves = c.roof.bounds.min.y
                if (!(on != null && on < 0.6 || last.y < eaves + 0.4 || last.y < cloud.at(i, born).y)) hanging++
            }
            // On a roof of many dormers a few run into the side of one, or into a stack.
            assertTrue("${c.scene.key} $hanging of ${cloud.count} end in the air", hanging <= cloud.count / 25)
        }
    }

    @Test fun mostOfItGoesOverTheEavesAndDownToTheGround() {
        val c = cases.first()
        val chunks = c.snow.first { it.kind == RoofBurst.Kind.CHUNKS }
        val down = (0 until chunks.count).count { chunks.at(it, 99f).y < c.roof.bounds.min.y - 0.5 }
        assertTrue("$down of ${chunks.count}", down > chunks.count * 0.5)
    }

    @Test fun aSlideNeverJumps() {
        for (c in cases) for (cloud in c.snow) if (cloud.kind == RoofBurst.Kind.CHUNKS) for (i in 0 until cloud.count step 7) {
            var last = cloud.at(i, cloud.field(i, RoofBurst.BORN))
            for (s in 1..200) {
                val now = cloud.at(i, cloud.field(i, RoofBurst.BORN) + cloud.field(i, RoofBurst.END) * s / 200f)
                assertTrue("${c.scene.key} $i ${(now - last).length}", (now - last).length < 0.45)
                last = now
            }
        }
    }

    @Test fun itStaysWithinItsBudgetAndKeepsAHeavyTail() {
        for (c in cases) {
            val chunks = c.snow.first { it.kind == RoofBurst.Kind.CHUNKS }
            val sizes = (0 until chunks.count).map { chunks.field(it, RoofBurst.SIZE) }
            val solid = sizes.filter { it > RoofBurst.CRUMB }
            assertTrue(solid.size <= RoofBurst.MOST_PIECES)
            assertTrue(sizes.size - solid.size <= RoofBurst.MOST_CRUMBS)
            assertTrue(chunks.vertexCount <= 65535)
            assertTrue("${c.scene.key} ${chunks.indexCount / 3}", chunks.indexCount / 3 <= 40_000)
            assertTrue(c.snow.first { it.kind == RoofBurst.Kind.POWDER }.count <= RoofBurst.MOST_VEILS)
            assertTrue(c.rain.single().count <= RoofBurst.MOST_DROPS + RoofBurst.MOST_VEILS)
            // Not confetti: the median piece is small, the largest many times larger.
            val sorted = solid.sorted()
            assertTrue(sorted.last() > 3f * sorted[sorted.size / 2])
        }
    }

    @Test fun theSameRoofThrowsTheSame() {
        val c = cases.last()
        val again = RoofBurst.of(c.scene, c.tiles.objectId, c.tiles, c.ground, true).map { it.cloud }
        for ((a, b) in c.snow.zip(again)) { assertArrayEquals(a.pieces, b.pieces, 0f); assertEquals(a.vertices, b.vertices); assertEquals(a.indices, b.indices) }
    }

    @Test fun moreSnowAndHarderRainThrowMore() {
        fun snow(cm: Float, touched: Boolean = true) = RoofBurst.dose(HouseWeather(sky = SkyCondition.CLEAR, cover = cm), 0f, touched)
        assertNull("a dry roof", snow(0f))
        assertNull("a trace", snow(0.1f))
        val doses = listOf(1f, 3f, 10f, 20f, 60f).map { requireNotNull(snow(it)) }
        assertEquals(doses.sortedBy { it.solid }, doses)
        assertEquals(doses.sortedBy { it.size }, doses)
        assertTrue("a dusting is powder", doses[0].solid < 0.1f && doses[0].soft > 0.3f)
        assertTrue(doses.all { it.snow && it.solid in 0f..1f && it.soft in 0f..1f })
        val own = snow(20f, false)!!
        assertTrue("the house's own wave: a little powder and a few small lumps", own.solid < 0.15f && own.soft < 0.35f && own.size < 0.7f * snow(20f)!!.size && own.solid > 0.05f)
        assertNull("nothing before the snow lies on the roof", RoofBurst.dose(HouseWeather(sky = SkyCondition.SNOW, cover = 20f), 0f, true, 0f))
        assertNull("no water from under snow", RoofBurst.dose(HouseWeather(sky = SkyCondition.RAIN, cover = 20f), 1f, true, 0f))
        assertTrue("rain on lying snow throws snow", RoofBurst.dose(HouseWeather(sky = SkyCondition.RAIN, cover = 20f), 1f, true)!!.snow)

        fun rain(fall: Float, wet: Float) = RoofBurst.dose(HouseWeather(sky = SkyCondition.RAIN, fall = fall), wet, true)
        assertTrue(rain(1f, 1f)!!.soft > rain(0.3f, 1f)!!.soft)
        assertNull("the first drops have not wetted it yet", rain(0.5f, 0f))
        assertEquals("no pieces in the rain", 0f, rain(1f, 1f)!!.solid)
        assertNull("dried", RoofBurst.dose(HouseWeather(sky = SkyCondition.CLOUD), 0f, true))
    }

    @Test fun thinningDrawsWholePieces() {
        val cloud = cases.first().snow.first()
        assertEquals(0, cloud.drawn(0f))
        assertEquals(cloud.indexCount, cloud.drawn(1f))
        assertTrue(cloud.drawn(0.4f) in cloud.starts)
    }

    @Test fun everyWaveThrowsOnceAndAStillRoofNever() {
        val waves = BurstWaves()
        // The roof's own wave: one burst from its start, none from a roof that may not throw.
        assertTrue(waves.follow("roof", RoofRipple.REST, null, 1_000).isEmpty())
        val own = waves.follow("roof", RoofRipple.manual(16), null, 1_016).single()
        assertEquals(1_000.0, own.startMs.toDouble(), 2.0)
        assertFalse(own.touched)
        for (t in 32L..3_000L step 16) assertTrue(waves.follow("roof", RoofRipple.manual(t), null, 1_000 + t).isEmpty())
        waves.follow("roof", RoofRipple.REST, null, 1_000 + RoofRipple.DURATION_MS)
        assertEquals("run to its end", BurstWaves.NEVER, own.untilS)
        assertTrue(waves.follow(null, RoofRipple.manual(10), null, 9_000).isEmpty())
        assertTrue("and not half way through once it may", waves.follow("roof", RoofRipple.manual(1_200), null, 10_190).isEmpty())

        // Five quick taps: five bursts, each from its own crest.
        val touched = RoofWaves()
        repeat(5) { touched.tap(20_000) }
        val seen = ArrayList<BurstWaves.Wave>()
        for (now in 20_000L..23_000L step 8) { touched.advance(now); seen += waves.follow("roof", touched.advance(now), touched, now) }
        assertEquals(listOf(20_000L, 20_300L, 20_600L, 20_900L, 21_200L), seen.map { it.startMs })
        assertTrue(seen.all { it.touched })
    }

    @Test fun aWaveCutShortStopsThrowing() {
        val waves = BurstWaves()
        val w = waves.follow("roof", RoofRipple.manual(8), null, 8).single()
        waves.follow("roof", RoofRipple.REST, null, 1_208)
        assertEquals(1.2f, w.untilS, 0.02f)
    }

    @Test fun nothingIsThrownFromAHiddenOrUnfinishedRoof() {
        val whole = ViewerState(presentation = PresentationMode.CINEMATIC)
        fun stands(state: ViewerState = whole, plot: Boolean = true, visible: Set<String> = setOf("roof"), building: Set<String> = emptySet()) = BurstWaves.stands(state, plot, visible, building, "roof")
        assertTrue(stands())
        assertFalse(stands(visible = emptySet()))
        assertFalse(stands(building = setOf("roof")))
        assertFalse(stands(plot = false))
        for (mode in PresentationMode.entries) if (mode != PresentationMode.CINEMATIC) assertFalse(stands(whole.copy(presentation = mode)))
        assertFalse(stands(whole.copy(isolatedObjectId = "roof")))
    }
}
