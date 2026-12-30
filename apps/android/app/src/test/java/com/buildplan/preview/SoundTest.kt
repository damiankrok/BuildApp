package com.buildplan.preview

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.*
import com.buildplan.preview.progress.BuildEvidence
import com.buildplan.preview.progress.BuildPhase
import com.buildplan.preview.progress.BuildState
import com.buildplan.preview.sound.*
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is heard, how loud and how often; when nothing is; and that the loops have no seam. */
class SoundTest {
    private class Heard(val sound: Sfx, val variant: Int, val gain: Float, val pan: Float, val at: Long)
    private class Tape : Speaker {
        val all = ArrayList<Heard>()
        val stopped = ArrayList<Int>()
        var now = 0L
        override fun play(sound: Sfx, variant: Int, gain: Float, pan: Float, rate: Float): Int { all += Heard(sound, variant, gain, pan, now); return all.size }
        override fun stop(playing: Int) { if (playing != 0) stopped += playing }
        fun of(sound: Sfx) = all.filter { it.sound == sound }
    }

    private val house = TestScenes.scene("marcowki-c-v35501")
    private fun ear(x: Double = 20.0, y: Double = 13.0, z: Double = 25.0) = Ear().also { it.follow(Vec3(x, y, z), Vec3.ZERO, 0.0, 38.0, 8.0) }
    private fun mix(o: Outdoors, ear: Ear = ear(), falls: FloatArray = floatArrayOf(0f, -3f, 19f), covered: Boolean = false) =
        WorldLevels().also { WorldAir.mix(o, ear, falls, 18f, covered, it) }
    private operator fun WorldLevels.get(b: Bed) = gain[b.ordinal]

    // ---- the world ------------------------------------------------------------------------------------------------

    @Test
    fun `wind follows the wind, and is thin and high only out at the edge`() {
        val calm = mix(Outdoors(wind = 0.05f)); val gale = mix(Outdoors(wind = 1f))
        assertTrue(gale[Bed.WIND] > 2 * calm[Bed.WIND])
        val out = mix(Outdoors(wind = 0.5f), ear(50.0, 30.0, 50.0)); val near = mix(Outdoors(wind = 0.5f), ear(8.0, 4.0, 10.0))
        assertTrue(out[Bed.EDGE] > 4 * near[Bed.EDGE])
        assertTrue(out[Bed.WIND] < near[Bed.WIND])
    }

    @Test
    fun `snow muffles, and while it falls there is hardly anything`() {
        val o = Outdoors(cover = 20f, snowfall = 0.6f)
        val m = mix(o)
        assertTrue(m.lid[Bed.WIND.ordinal] < 1_500f)
        assertEquals(0f, m[Bed.RAIN], 0f)
        assertTrue(m[Bed.SHOWER] in 0.01f..0.1f && m.lid[Bed.SHOWER.ordinal] < 1_500f)
        assertEquals(0f, m[Bed.CRICKETS], 0f)
    }

    @Test
    fun `rain is drops near the house and a hiss far from it`() {
        val near = mix(Outdoors(rain = 0.5f), ear(8.0, 4.0, 10.0)); val far = mix(Outdoors(rain = 0.5f), ear(60.0, 30.0, 60.0))
        assertTrue(near[Bed.RAIN] > 2 * far[Bed.RAIN] && far[Bed.SHOWER] >= near[Bed.SHOWER])
        assertTrue(mix(Outdoors(rain = 1f))[Bed.RAIN] > mix(Outdoors(rain = 0.2f))[Bed.RAIN])
        assertEquals(0f, mix(Outdoors())[Bed.RAIN], 0f)
    }

    @Test
    fun `a waterfall grows as the camera comes to the edge`() {
        val steps = listOf(60.0, 40.0, 28.0, 22.0, 19.5).map { mix(Outdoors(), ear(0.0, 3.0, it))[Bed.FALLS] }
        assertEquals(steps.sorted(), steps)
        assertTrue(steps.last() > 5 * steps.first())
        assertEquals(0f, mix(Outdoors(), falls = FloatArray(0))[Bed.FALLS], 0f)
    }

    @Test
    fun `crickets sing on warm dry nights without snow and never otherwise`() {
        val night = Outdoors(phase = SunPhase.NIGHT)
        assertTrue(mix(night)[Bed.CRICKETS] > 0.1f)
        val silent = listOf(Outdoors(), night.copy(cover = 0.5f), night.copy(snowfall = 0.3f), night.copy(rain = 0.1f), night.copy(wind = 1f),
            night.copy(signs = LifeSigns(live = true, celsius = 5f, month = 7)), night.copy(signs = LifeSigns(live = true, celsius = null, month = 12)),
            night.copy(signs = LifeSigns(live = true, celsius = 15f, month = 12)))
        for (o in silent) assertEquals("$o", 0f, mix(o)[Bed.CRICKETS], 0f)
        assertTrue(mix(night.copy(signs = LifeSigns(live = true, celsius = 18f, month = 8)))[Bed.CRICKETS] > 0.1f)
        // Without a step through the evening.
        val evening = (0..120).map { mix(Outdoors(sun = 6.0 - it * 0.15))[Bed.CRICKETS] }
        for ((a, b) in evening.zipWithNext()) assertTrue(b >= a && b - a < 0.02f)
    }

    @Test
    fun `birds sing by day, less in rain and winter, and an owl at night`() {
        assertTrue(BirdVoice.often(Outdoors()) > 2 * BirdVoice.often(Outdoors(cover = 10f)))
        assertTrue(BirdVoice.often(Outdoors()) > BirdVoice.often(Outdoors(rain = 0.6f)))
        assertEquals(0f, BirdVoice.often(Outdoors(rain = 1f)), 0f)
        assertEquals(setOf(BirdVoice.OWL), BirdVoice.singing(Outdoors(phase = SunPhase.NIGHT)).keys)
        val winter = BirdVoice.singing(Outdoors(cover = 10f)).keys
        assertTrue(BirdVoice.CROW in winter && BirdVoice.SWALLOW !in winter && BirdVoice.BLACKBIRD !in winter)
        val chorus = Chorus()
        val e = ear()
        val songs = (0 until 60 * 60 * 4).mapNotNull { chorus.step(Outdoors(), e, 18f, 250) }
        assertEquals(60f * BirdVoice.often(Outdoors()), songs.size.toFloat(), 60f)
        assertTrue(songs.all { it.gain in 0.01f..0.7f && abs(it.pan) <= 0.85f })
        for ((a, b) in songs.zipWithNext()) assertFalse(a.voice == b.voice && a.variant == b.variant)
    }

    private class At(override var x: Float, override var y: Float, override var z: Float) : com.buildplan.preview.presentation.Place

    @Test
    fun `a bird close by is loud and clear, one far off faint, and its song flies with it`() {
        val e = ear()
        val bird = At(e.x + 4f, e.y, e.z)
        val chorus = Chorus()
        val song = generateSequence { chorus.step(Outdoors(), e, 18f, 250) { bird } ?: chorus.heard(Song(BirdVoice.WINGS, 0, 0f, 0f, 0f, 1f), e) }.first { it.place === bird }
        val near = chorus.heard(song, e)
        bird.x = e.x + 40f
        val far = chorus.heard(song, e)
        assertTrue("${near.gain} ${far.gain}", near.gain > 6 * far.gain && near.lid > 1.5f * far.lid)
        val side = far.pan
        bird.x = e.x - 40f; bird.z = e.z + (e.z - bird.z)
        assertTrue("$side ${chorus.heard(song, e).pan}", abs(side - chorus.heard(song, e).pan) > 0.5f)
        // Beside the ear they sing more often than from across the garden.
        fun songs(d: Float) = Chorus().let { c -> val b = At(e.x + d, e.y, e.z); (0 until 4 * 60 * 60).count { c.step(Outdoors(), e, 18f, 250) { b } != null } }
        assertTrue("${songs(4f)} ${songs(60f)}", songs(4f) > 1.4 * songs(60f))
        // What the house does is heard from where the camera hangs too.
        assertTrue(ear(3.0, 4.0, 9.0).near(0f, 3f, 0f) > 2.5f * ear(20.0, 25.0, 40.0).near(0f, 3f, 0f))
    }

    @Test
    fun `a song under way glides to its new place without a click`() {
        val m = WorldMixer()
        m.volume = 1f
        val song = Song(BirdVoice.CROW, 0, 0.8f, -0.8f, WorldLevels.OPEN, 1f, null, 3)
        m.sing(hum(4), song)
        val block = ShortArray(WorldMixer.BLOCK * 2)
        fun sides(): Pair<Double, Double> { m.render(block, WorldMixer.BLOCK); return rms(ShortArray(WorldMixer.BLOCK) { block[it * 2] }) to rms(ShortArray(WorldMixer.BLOCK) { block[it * 2 + 1] }) }
        repeat(20) { sides() }
        val (l, r) = sides()
        assertTrue(l > 2 * r)
        m.aim(song.copy(pan = 0.8f))
        var last = block[(WorldMixer.BLOCK - 1) * 2].toInt()
        sides()
        for (i in 0 until WorldMixer.BLOCK) { val v = block[i * 2].toInt(); assertTrue(abs(v - last) < 1_800); last = v }
        val (a, b) = sides()
        assertTrue("$a $b", b > 2 * a)
    }

    @Test
    fun `the boards of a terrace sound under the crest that a touch sends`() {
        val tape = Tape(); val w = works(tape)
        val deck = house.objects.first { com.buildplan.preview.presentation.Pieces.countOf(it) > 0 }
        val wave = com.buildplan.preview.presentation.DeckRipple(deck)
        wave.tap(0)
        for (ms in 0L..wave.durationMs + 500 step 16) { tape.now = ms; w.deck(wave.takeUnless { it.still(ms) }?.heard(ms), false, ms) }
        val all = tape.of(Sfx.BOARDS)
        assertTrue("${all.size}", all.size in 4..20)
        assertTrue(all.all { it.at < wave.durationMs })
        assertTrue(wave.still(wave.durationMs) && wave.durationMs in 900..4_000)
        // Quick touches are waves of their own, and no more of them than are drawn.
        repeat(9) { wave.tap(10_000) }
        assertTrue((0 until 5).map { wave.front(it, 10_000 + 4 * 280 + 1) }.toSet().size == 5)
    }

    @Test
    fun `under a sheet the world steps back`() {
        val o = Outdoors(rain = 0.5f)
        assertTrue(mix(o, covered = true)[Bed.RAIN] < 0.5f * mix(o)[Bed.RAIN])
    }

    // ---- the mixer ------------------------------------------------------------------------------------------------

    private fun hum(seconds: Int, hz: Int = 400) = ShortArray(seconds * SOUND_RATE) { (8_000 * kotlin.math.sin(2 * Math.PI * hz * it / SOUND_RATE)).toInt().toShort() }
    private fun rms(a: ShortArray) = kotlin.math.sqrt(a.sumOf { it.toDouble() * it } / a.size)

    @Test
    fun `levels cross over in seconds, without a click, and the stream may sleep when all is quiet`() {
        val m = WorldMixer()
        m.put(Bed.WIND, hum(2)); m.put(Bed.RAIN, hum(3, 700))
        assertTrue(m.idle)
        m.target.gain[Bed.WIND.ordinal] = 0.8f
        assertFalse(m.idle)
        val block = ShortArray(WorldMixer.BLOCK * 2)
        val loud = ArrayList<Double>()
        var last = 0
        fun run(n: Int) = repeat(n) {
            m.render(block, WorldMixer.BLOCK)
            for (i in 0 until WorldMixer.BLOCK) { val v = block[i * 2].toInt(); assertTrue("a step of ${v - last}", abs(v - last) < 1_800); last = v }
            loud += rms(block)
        }
        run(80)
        assertTrue("it comes up over seconds", loud[3] < 0.35 * loud.last())
        m.target.gain[Bed.WIND.ordinal] = 0f; m.target.gain[Bed.RAIN.ordinal] = 0.5f
        run(100)
        assertEquals(0f, m.level(Bed.WIND), 0f)
        assertTrue(m.level(Bed.RAIN) > 0.45f)
        m.audible = false
        run(30)
        assertTrue(m.idle)
        assertEquals(0.0, loud.last(), 0.0)
        m.audible = true
        run(20)
        m.cut()
        m.audible = false
        m.render(block, WorldMixer.BLOCK)
        assertTrue("a call is not waited for", rms(block) < 1.0 && m.idle)
    }

    @Test
    fun `a loop closes on itself wherever the codec has moved it`() {
        val turn = 8 * SOUND_RATE
        val tone = { i: Int -> (9_000 * kotlin.math.sin(2 * Math.PI * 25 * i / turn * 32)).toInt().toShort() }
        for (shift in listOf(0, 128, 577)) {
            val cut = requireNotNull(turnOf(ShortArray(turn + 4096) { tone(it + shift) }, turn))
            assertEquals(turn, cut.size)
            val step = (0 until turn - 1).maxOf { abs(cut[it + 1] - cut[it]) }
            assertTrue(abs(cut[0] - cut[turn - 1]) <= step + 1)
        }
        assertNull("a file cut short is no loop", turnOf(ShortArray(100), turn))
    }

    // ---- manners --------------------------------------------------------------------------------------------------

    @Test
    fun `silent, called, away or switched off it says nothing`() {
        val c = SoundChoice(true, 60, 60)
        val here = Around(inFront = true)
        for (side in SoundSide.entries) {
            assertTrue(SoundManners.volume(side, c, here) > 0f)
            for (a in listOf(here.copy(ringer = false), here.copy(call = true), here.copy(inFront = false), here.copy(loud = false))) assertEquals(0f, SoundManners.volume(side, c, a), 0f)
            assertEquals(0f, SoundManners.volume(side, c.copy(on = false), here), 0f)
        }
        assertTrue(SoundManners.atOnce(here.copy(call = true)) && SoundManners.atOnce(here.copy(inFront = false)) && !SoundManners.atOnce(here.copy(music = true)))
    }

    @Test
    fun `with somebody's music only the touches stay`() {
        val a = Around(inFront = true, music = true)
        assertEquals(0f, SoundManners.volume(SoundSide.WORLD, SoundChoice(), a), 0f)
        assertTrue(SoundManners.volume(SoundSide.TOUCH, SoundChoice(), a) > 0f)
        val talk = Around(inFront = true, speech = true)
        assertTrue(SoundManners.volume(SoundSide.WORLD, SoundChoice(), talk) < 0.5f * SoundManners.volume(SoundSide.WORLD, SoundChoice(), Around(inFront = true)))
        assertTrue("on, and low", SoundChoice().on && SoundManners.curve(SoundChoice().world) in 0.3f..0.6f)
    }

    // ---- the house ------------------------------------------------------------------------------------------------

    private fun works(tape: Tape) = WorkSounds(Thinner(tape), ear()).also { it.open(house, 0.0) }

    @Test
    fun `a window is heard once a way, turns round with the finger, and airs itself quietly`() {
        val tape = Tape(); val w = works(tape)
        val id = house.objects.first { o -> o.parts.any { it.part == com.buildplan.preview.scene.GeometryPart.WINDOW_GLASS && it.motion != null } }.id
        fun at(t: Float?, now: Long, hand: Boolean = true) { tape.now = now; w.openings(if (t == null) emptyMap() else mapOf(id to t), false, now) { hand } }
        for (i in 1..20) at(i / 20f, i * 40L)
        at(1f, 900)
        assertEquals(listOf(Sfx.WINDOW_OPEN), tape.all.map { it.sound })
        for (i in 19 downTo 10) at(i / 20f, 2_000 + (20 - i) * 40L)
        assertEquals(Sfx.WINDOW_CLOSE, tape.all.last().sound)
        for (i in 11..14) at(i / 20f, 2_500 + i * 40L)
        assertEquals(3, tape.all.size)
        assertTrue("the shutting stops when it opens again", 2 in tape.stopped)
        for (i in 13 downTo 1) at(i / 20f, 3_500 + (14 - i) * 40L)
        at(null, 4_200)
        assertEquals(4, tape.all.size)
        // By itself: every third time only, and far quieter.
        val own = Tape(); val v = works(own)
        repeat(6) { k -> for (t in listOf(0.2f, 0.5f, 0.3f)) v.openings(mapOf(id to t), false, k * 6_000L + (t * 1000).toLong()) { false }; v.openings(emptyMap(), false, k * 6_000L + 2_000) { false } }
        assertEquals(2, own.of(Sfx.WINDOW_OPEN).size)
        assertTrue(own.all.maxOf { it.gain } < 0.5f * tape.all.minOf { it.gain })
    }

    @Test
    fun `with animations off a door only clicks`() {
        val tape = Tape(); val w = works(tape)
        val id = house.objects.first { o -> o.parts.any { it.motion != null } }.id
        w.openings(mapOf(id to 1f), true, 100) { true }
        w.openings(emptyMap(), true, 900) { true }
        assertEquals(listOf(Sfx.LATCH, Sfx.LATCH), tape.all.map { it.sound })
    }

    private fun roof() = house.objects.filter { o -> o.parts.any { it.part == com.buildplan.preview.scene.GeometryPart.ROOF || it.part == com.buildplan.preview.scene.GeometryPart.ROOF_PLANE } }.maxBy { it.bounds.size.x * it.bounds.size.z }

    @Test
    fun `the rattle runs with the crest, each kind of weather its own`() {
        fun wave(snow: Boolean, wet: Boolean, hand: Boolean = true): Tape {
            val tape = Tape(); val w = works(tape)
            for (ms in 0L..5_000L step 16) { tape.now = ms; w.waves(if (ms < RoofRipple.DURATION_MS) roof() else roof(), if (ms < RoofRipple.DURATION_MS) floatArrayOf(ms.toFloat()) else FloatArray(0), hand, snow, wet, ms) }
            return tape
        }
        val dry = wave(false, false)
        val r = dry.of(Sfx.TILES)
        assertTrue("${r.size} handfuls", r.size in 12..30)
        assertEquals(dry.all.size, r.size)
        val b = roof().bounds
        // Nothing before the first tile rises, nothing after the last lies down.
        val onRoof = { t: Long -> RoofRipple.front(b, RoofRipple.manual(t)).let { f -> val x = b.size.x > b.size.z; f > (if (x) b.min.x else b.min.z) - 1.7 && f < (if (x) b.max.x else b.max.z) + 1.7 } }
        assertTrue(r.all { onRoof(it.at) })
        assertTrue("it moves across", abs(r.last().pan - r.first().pan) > 0.05f)
        for ((p, q) in r.zipWithNext()) assertTrue(p.variant != q.variant && q.at - p.at >= Sfx.TILES.gapMs)
        assertTrue(wave(true, false).let { it.of(Sfx.TILES).isEmpty() && it.of(Sfx.TILES_SNOW).isNotEmpty() && it.of(Sfx.SLUMP).size == 2 })
        assertTrue(wave(false, true).let { it.of(Sfx.TILES_WET).isNotEmpty() && it.of(Sfx.SPLASH).size == 2 })
        assertTrue(wave(false, false, hand = false).all.maxOf { it.gain } < 0.6f * dry.all.maxOf { it.gain })
    }

    @Test
    fun `a whole house going up sounds like work, not like noise`() {
        val tape = Tape(); val w = works(tape)
        val all = house.objects.filter { it.hasGeometry }
        val roofId = roof().id
        for (ms in 0L..9_000L step 16) {
            tape.now = ms
            val lifts = HashMap<String, Lift>()
            for ((i, o) in all.withIndex()) ObjectLift.at(ObjectLift.kindOf(o.parts.map { it.part }), ms - i * 6_000L / all.size)?.let { lifts[o.id] = it }
            w.lifts(lifts, ms)
            val f = RoofBuild.at(roof().bounds, ms - 4_000)
            w.pieces(emptyMap(), if (f == null) emptyMap() else mapOf(roofId to f), ms)
        }
        assertTrue("${tape.all.size} for ${all.size} elements and a roof", tape.all.size in 40..180)
        for (k in tape.all.indices) assertTrue(tape.all.count { it.at in tape.all[k].at until tape.all[k].at + 1_000 } <= 19)
        assertTrue(listOf(Sfx.BLOCK, Sfx.PANE, Sfx.TIMBER, Sfx.BATTEN, Sfx.TILE_LAID).all { tape.of(it).isNotEmpty() })
        assertTrue(tape.of(Sfx.TIMBER).last().at < tape.of(Sfx.TILE_LAID).last().at)
        assertTrue(tape.all.all { it.gain in 0f..1f && abs(it.pan) <= 0.75f })
    }

    @Test
    fun `walls are heard block after block, and the coat over them`() {
        val tape = Tape(); val w = works(tape)
        val bricks = com.buildplan.preview.presentation.WallBricks.of(house, com.buildplan.preview.presentation.StagePlan(house))
        val end = com.buildplan.preview.presentation.WallBricks.DURATION_MS
        for (ms in 0L..end + 1_500 step 16) {
            tape.now = ms
            val laid = bricks.byId.filterValues { ms / 1000f < it.end }.mapValues { ms / 1000f }
            w.walls(com.buildplan.preview.presentation.WallBricks.Frame(laid, if (ms < end) 0f else ((ms - end) / 850f).takeIf { it < 1 }), bricks, ms)
            w.finishes(null, ms)
        }
        assertTrue("${tape.of(Sfx.BLOCK).size}", tape.of(Sfx.BLOCK).size in 12..24)
        assertTrue(tape.of(Sfx.BLOCK).last().at <= end)
        assertEquals(2, tape.of(Sfx.PLASTER).size)
    }

    private fun stage(p: BuildPhase) = requireNotNull(BuildState.of(BuildEvidence(p)))

    @Test
    fun `the ground works each once, and going back is silent`() {
        val tape = Tape(); val w = works(tape); val m = SiteMotion()
        fun play(state: BuildState?, from: Long, ms: Long) { for (t in from..from + ms step 16) { tape.now = t; w.ground(m.step(state, 16, instant = false, entering = false), t) } }
        m.settle(stage(BuildPhase.SITE)); w.ground(m.frame, 0)
        play(stage(BuildPhase.BASE_SLAB), 16, 4_000)
        // The trenches dug, the footings poured in one go behind their boards (1433), the earth put back.
        assertEquals(listOf(Sfx.DIGGING, Sfx.POURING, Sfx.FILLING), tape.all.map { it.sound }.filter { it != Sfx.BOARD })
        assertTrue("boards knocked together ${tape.of(Sfx.BOARD).size}", tape.of(Sfx.BOARD).size in 3..9)
        assertTrue("nothing is laid of blocks under the ground", tape.of(Sfx.BLOCK).isEmpty())
        val before = tape.all.size
        play(stage(BuildPhase.SITE), 5_000, 2_000)
        assertEquals(before, tape.all.size)
    }

    @Test
    fun `the plot is heard being levelled once, with its garden`() {
        val tape = Tape(); val w = works(tape); val m = SiteMotion()
        m.settle(stage(BuildPhase.BASE_SLAB)); w.ground(m.frame, 0)
        for (t in 16L..4_000L step 16) { tape.now = t; w.ground(m.step(null, 16, instant = false, entering = false), t) }
        assertEquals(1, tape.of(Sfx.DIGGING).size)
        assertTrue(m.frame.garden)
    }

    @Test
    fun `at rest nothing is played`() {
        val tape = Tape(); val w = works(tape)
        val site = SiteFrame(SiteFrame.BACK, 1f)
        for (ms in 0L..20_000L step 16) { w.openings(emptyMap(), false, ms) { false }; w.lifts(emptyMap(), ms); w.pieces(emptyMap(), emptyMap(), ms); w.ground(site, ms); w.finishes(null, ms); w.fence(false, ms) }
        assertTrue(tape.all.isEmpty())
    }

    @Test
    fun `hands in the garden and at the fence`() {
        val tape = Tape(); val g = GardenSounds(Thinner(tape))
        val a = Any(); val b = Any(); val c = Any()
        g.garden(true, null, a, 5, 0); g.garden(true, 7, a, 5, 500); g.garden(true, 7, a, 5, 600); g.garden(true, null, b, 5, 1_500); g.garden(true, null, c, 4, 3_000)
        assertEquals(listOf(Sfx.PLANT_LIFT, Sfx.PLANT_DOWN, Sfx.PLANT_GONE), tape.all.map { it.sound })
        tape.all.clear()
        g.plot(true, a, a, 5_000)
        for (i in 0..60) g.plot(true, Any(), a, 5_100 + i * 8L)
        assertTrue("a drag ticks, it does not buzz", tape.of(Sfx.RATCHET).size in 4..7)
        g.plot(true, b, b, 6_000)
        assertEquals(Sfx.RAIL, tape.all.last().sound)
    }

    // ---- the files ------------------------------------------------------------------------------------------------

    private val folder = sequenceOf("src/main/assets", "app/src/main/assets", "apps/android/app/src/main/assets").map(::File).first { it.isDirectory }

    /** Samples in an Ogg file: the last page says. */
    private fun samples(f: File): Long {
        val b = f.readBytes()
        val at = (b.size - 27 downTo 0).first { b[it] == 'O'.code.toByte() && b[it + 1] == 'g'.code.toByte() && b[it + 2] == 'g'.code.toByte() && b[it + 3] == 'S'.code.toByte() }
        return (0..7).fold(0L) { sum, i -> sum or ((b[at + 6 + i].toLong() and 255) shl (8 * i)) }
    }

    @Test
    fun `every sound that can be asked for is there, and nothing else`() {
        val wanted = Sfx.entries.flatMap { s -> (0 until s.variants).map(s::path) } + Bed.entries.map { it.path } + BirdVoice.entries.flatMap { v -> (0 until v.variants).map { v.path(it) } }
        assertEquals(wanted.toSortedSet(), File(folder, "sound").listFiles().orEmpty().map { "sound/${it.name}" }.toSortedSet())
        assertTrue(wanted.sumOf { File(folder, it).length() } < 2_500_000)
        for (b in Bed.entries) assertEquals(b.name, b.seconds * SOUND_RATE + 4096L, samples(File(folder, b.path)))
        for (s in listOf(Sfx.WINDOW_CLOSE, Sfx.DOOR_CLOSE, Sfx.GARAGE_CLOSE)) assertTrue("${s.name} ends as the leaf arrives", samples(File(folder, s.path(0))) in (0.95 * SOUND_RATE).toLong()..(1.4 * SOUND_RATE).toLong())
        assertNotEquals(File(folder, Sfx.TILES.path(0)).readBytes().toList(), File(folder, Sfx.TILES.path(1)).readBytes().toList())
    }
}
