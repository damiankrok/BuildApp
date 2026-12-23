package com.buildplan.preview

import com.buildplan.preview.presentation.*
import com.buildplan.preview.scene.GeometryPart
import com.buildplan.preview.scene.ModelScene
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ten minutes of birds round real houses, step by step: where they may not be, and what no bird can do. */
class BirdsTest {
    private class House(key: String) {
        val scene: ModelScene = TestScenes.scene(key)
        val plot = Plot.preset(scene.bounds)
        val garden = requireNotNull(Garden.build(scene, plot, requireNotNull(Scenery.of(scene, plot))))
        val covers = RoofCover.of(scene, RoofCoverSpec.DEFAULT)
        val air = BirdAir.of(scene, garden, garden.plants, covers)

        private val half = 40.0
        private val cell = 0.2
        private val n = (2 * half / cell).toInt()
        /** What stands there, looked at by another way than the birds' own table: every triangle from straight above. */
        val tops = FloatArray(n * n) { -1e9f }

        init {
            val s = garden.scenery
            for (o in scene.objects) for (p in o.parts) if (p.part != GeometryPart.ROOM_FLOOR)
                cover(p.count / 3) { t, c, a -> o.positions[(p.first + t * 3 + c) * 3 + a] - (if (a == 0) s.centreX else if (a == 1) s.groundY else s.centreZ) }
            for (b in covers) cover(b.indices.size / 3) { t, c, a -> b.positions[b.indices[t * 3 + c] * 3 + a] - (if (a == 0) s.centreX else if (a == 1) s.groundY else s.centreZ) }
            val island = FloatingIsland.build(plot, IslandSky.span(plot, scene.bounds.radius)).rock
            cover(island.triangleCount) { t, c, a -> island.positions[island.indices[t * 3 + c] * 3 + a].toDouble() }
        }

        private fun cover(count: Int, at: (Int, Int, Int) -> Double) {
            for (t in 0 until count) {
                val x = DoubleArray(3) { at(t, it, 0) }; val y = DoubleArray(3) { at(t, it, 1) }; val z = DoubleArray(3) { at(t, it, 2) }
                val area = (x[1] - x[0]) * (z[2] - z[0]) - (x[2] - x[0]) * (z[1] - z[0])
                if (abs(area) < 1e-9) continue
                for (j in max(0, ceil((z.min() + half) / cell).toInt())..min(n - 1, floor((z.max() + half) / cell).toInt()))
                    for (i in max(0, ceil((x.min() + half) / cell).toInt())..min(n - 1, floor((x.max() + half) / cell).toInt())) {
                        val px = i * cell - half; val pz = j * cell - half
                        val b = ((px - x[0]) * (z[2] - z[0]) - (x[2] - x[0]) * (pz - z[0])) / area
                        val c = ((x[1] - x[0]) * (pz - z[0]) - (px - x[0]) * (z[1] - z[0])) / area
                        if (b < 0 || c < 0 || b + c > 1) continue
                        val h = (y[0] + b * (y[1] - y[0]) + c * (y[2] - y[0])).toFloat()
                        if (h > tops[j * n + i]) tops[j * n + i] = h
                    }
            }
        }

        fun top(x: Float, z: Float): Float {
            val i = Math.round((x + half) / cell).toInt(); val j = Math.round((z + half) / cell).toInt()
            return if (i in 0 until n && j in 0 until n) tops[j * n + i] else -1e9f
        }
    }

    private val summer = Outdoors()
    private val winter = Outdoors(cover = 20f)
    private val night = Outdoors(phase = SunPhase.NIGHT)

    @Test
    fun `no bird is ever inside the house or the rock, and none jumps`() {
        for (key in listOf("marcowki-c-v35501", "werbenach-v3630", "demo")) {
            val house = House(key)
            for ((name, o) in listOf("summer" to summer, "winter" to winter, "night" to night)) {
                val birds = Birds().also { it.open(house.air) }
                val was = birds.flocks.map { it.data.copyOf() }
                birds.update(0, o, true, true)
                var seen = 0; var sat = 0; var flew = 0
                val dt = Birds.STEP_MS / 1000f
                for (step in 1..18_000) {
                    birds.update(step * Birds.STEP_MS, o, true, true)
                    for ((k, f) in birds.flocks.withIndex()) for (b in 0 until f.kind.most) {
                        val a = b * Birds.FLOATS
                        val d = f.data; val e = was[k]
                        val size = d[a + 3]
                        assertTrue("$key $name ${f.kind} is a number", (0 until Birds.FLOATS).all { d[a + it].isFinite() })
                        if (size > 0f && e[a + 3] > 0f) {
                            seen++
                            val way = sqrt((d[a] - e[a]).let { it * it } + (d[a + 1] - e[a + 1]).let { it * it } + (d[a + 2] - e[a + 2]).let { it * it })
                            assertTrue("$key $name ${f.kind} $b step $step goes $way m in a step", way < 2.1f * f.kind.speed * dt)
                            fun angle(i: Int): Float { var t = abs(d[a + i] - e[a + i]); if (t > PI) t = (2 * PI - t).toFloat(); return t }
                            assertTrue("$key $name ${f.kind} $b step $step turns ${angle(4)}", angle(4) < 0.75f)
                            assertTrue("$key $name ${f.kind} $b step $step tips ${angle(5)} ${angle(6)}", angle(5) < 0.32f && angle(6) < 0.32f)
                        }
                        if (size > 0f) {
                            val top = house.top(d[a], d[a + 2])
                            val folded = d[a + 7] > 0.9f
                            if (folded) {
                                sat++
                                assertEquals("$key $name ${f.kind} $b sits on something at ${d[a]}, ${d[a + 2]}", house.air.perches.minOf { p -> hypot(p.x - d[a], p.z - d[a + 2]) }, 0f, 0.01f)
                            } else flew++
                            assertTrue("$key $name ${f.kind} $b step $step at ${d[a]}, ${d[a + 1]}, ${d[a + 2]} is under $top", d[a + 1] > top - 0.03f)
                        }
                        d.copyInto(e, a, a, a + Birds.FLOATS)
                    }
                }
                assertTrue("$key $name: birds are there ($seen)", seen > 2_000)
                assertTrue("$key $name: they fly ($flew)", flew > 1_000)
                if (name != "night") assertTrue("$key $name: some sit down ($sat)", sat > 300)
            }
        }
    }

    @Test
    fun `a perch is on top of something, with room to come in`() {
        val house = House("marcowki-c-v35501")
        assertTrue(house.air.ridge.size > 4)
        assertTrue(house.air.small.size > 8)
        for (p in house.air.ridge) {
            val around = (-2..2).maxOf { i -> (-2..2).maxOf { j -> house.top(p.x + i * 0.1f, p.z + j * 0.1f) } }
            assertEquals("ridge at ${p.x}, ${p.z}", around, p.y, 0.13f)
        }
    }

    @Test
    fun `the same clock brings the same birds`() {
        val house = House("demo")
        fun run() = Birds().also { b -> b.open(house.air); for (s in 0..3_000) b.update(s * 33L, summer, true, true) }.flocks.flatMap { it.data.toList() }
        assertEquals(run(), run())
    }

    @Test
    fun `whoever is touched flies up, and nobody stays on a roof that moves`() {
        val house = House("marcowki-c-v35501")
        val birds = Birds().also { it.open(house.air) }
        var t = 0L
        fun on(ms: Long, ridge: Boolean = true) { val end = t + ms; while (t < end) { t += 33; birds.update(t, winter, true, ridge) } }
        var guard = 0
        while (birds.seats().isEmpty() && guard++ < 600) on(500)
        val seat = birds.seats().first()
        val before = birds.flushed
        assertTrue(birds.startle(seat.x, seat.z, 1f))
        on(900)
        assertFalse(seat in birds.seats())
        assertTrue(birds.flushed > before)
        guard = 0
        while (birds.seats().none { it.kind == Perch.Kind.RIDGE } && guard++ < 1_200) on(500)
        assertTrue(birds.seats().any { it.kind == Perch.Kind.RIDGE })
        on(1_500, ridge = false)
        assertTrue(birds.seats().none { it.kind == Perch.Kind.RIDGE })
    }

    @Test
    fun `they leave when they are not welcome, and rest costs no frame`() {
        val house = House("demo")
        val birds = Birds().also { it.open(house.air) }
        var t = 0L
        while (t < 30_000) { t += 33; birds.update(t, summer, true, true) }
        assertTrue(birds.any)
        while (t < 60_000) { t += 33; birds.update(t, summer, false, true) }
        assertFalse(birds.any)
        t += 33
        assertFalse(birds.update(t, summer, false, true))
        assertFalse("a clock that stands draws nothing", birds.update(t, summer, true, true))
    }

    @Test
    fun `each season and hour has its own`() {
        fun out(o: Outdoors) = BirdKind.entries.filter { BirdKind.wanted(it, o) > 0 }.toSet()
        assertTrue(BirdKind.SWALLOW in out(summer))
        assertFalse(BirdKind.SWALLOW in out(winter))
        assertTrue(BirdKind.CROW in out(winter) && BirdKind.TIT in out(winter))
        assertEquals(setOf(BirdKind.OWL, BirdKind.BAT), out(night))
        assertEquals(setOf(BirdKind.OWL), out(night.copy(cover = 5f)))
        assertEquals(emptySet<BirdKind>(), out(summer.copy(rain = 0.9f)))
        assertFalse(BirdKind.SWALLOW in out(Outdoors(signs = LifeSigns(live = true, celsius = 11f, month = 12))))
    }

    @Test
    fun `a bird is whole, spread and folded`() {
        for (kind in BirdKind.entries) {
            val s = BirdShape.of(kind)
            assertTrue(s.indices.size / 3 in 300..900)
            val wide = (0 until s.vertexCount).maxOf { s.positions[it * 3] } - (0 until s.vertexCount).minOf { s.positions[it * 3] }
            assertEquals("$kind from tip to tip", 1f, wide, 0.02f)
            val sat = (0 until s.vertexCount).maxOf { abs(s.folded[it * 3]) }
            assertTrue("$kind folds its wings to $sat", sat < 0.16f)
            assertEquals(s.vertexCount * BirdShape.STRIDE, s.packed.capacity())
            assertTrue(s.indices.all { it in 0 until s.vertexCount })
            assertNotNull(s.shoulder)
        }
    }
}
