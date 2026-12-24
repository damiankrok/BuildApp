package com.buildplan.preview.sound

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.BirdVoice
import com.buildplan.preview.presentation.Outdoors
import com.buildplan.preview.presentation.Place
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/** Where the ear is. It hangs where the camera does. Filled anew by [follow], never replaced. */
internal class Ear {
    /** The eye in the frame of the plot: metres from the middle of the house, height over the lawn. */
    var x = 0f; private set
    var y = 0f; private set
    var z = 0f; private set
    /** The camera's right-hand side in plan. */
    private var rightX = 1f
    private var rightZ = 0f
    /** The house's own radius, metres. */
    private var radius = 8f

    fun follow(eye: Vec3, middle: Vec3, ground: Double, yawDeg: Double, houseRadius: Double) {
        x = (eye.x - middle.x).toFloat(); y = (eye.y - ground).toFloat(); z = (eye.z - middle.z).toFloat()
        val a = Math.toRadians(yawDeg)
        rightX = kotlin.math.cos(a).toFloat(); rightZ = -kotlin.math.sin(a).toFloat()
        radius = houseRadius.toFloat().coerceAtLeast(3f)
    }

    /** -1 left … 1 right, never wholly to one side: a phone's two speakers are a hand apart. */
    fun pan(px: Float, pz: Float): Float {
        val dx = px - x; val dz = pz - z
        val side = dx * rightX + dz * rightZ
        return (side / sqrt(dx * dx + dz * dz + 4f)).coerceIn(-1f, 1f) * 0.85f
    }

    /** 1 at the distance the whole house is looked at from, more close by, less far off. */
    fun near(px: Float, py: Float, pz: Float): Float {
        return (2.6f * radius / far(px, py, pz).coerceAtLeast(0.4f * radius)).coerceIn(0.16f, 1.9f)
    }

    /** Metres from the ear. */
    fun far(px: Float, py: Float, pz: Float): Float = sqrt((px - x).pow(2) + (py - y).pow(2) + (pz - z).pow(2))

    /** 0 beside the house … 1 out over the rim or high above it. */
    fun away(plotReach: Float): Float {
        val out = sqrt(x * x + z * z) - plotReach
        return smooth(maxOf((out - 9f) / 30f, (y - 17f) / 32f))
    }

    private fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
}

/** What each loop of the world should be at now, 0..1, and how muffled. Written by [WorldAir.mix] in place. */
internal class WorldLevels {
    val gain = FloatArray(Bed.entries.size)
    /** 0 the middle; the waterfall lies where it falls. */
    val pan = FloatArray(Bed.entries.size)
    /** The highest frequency that comes through, hertz. */
    val lid = FloatArray(Bed.entries.size) { OPEN }

    fun copyFrom(o: WorldLevels) { o.gain.copyInto(gain); o.pan.copyInto(pan); o.lid.copyInto(lid) }
    fun clear() { gain.fill(0f); pan.fill(0f); lid.fill(OPEN) }
    val silent get() = gain.all { it < 1e-4f }

    companion object { const val OPEN = 9_000f }
}

/** The decisions of the quiet part: which of the world's sounds are there, and how much of each. */
internal object WorldAir {
    /**
     * [falls]: the waterfalls' lips, x, y, z in the ear's frame. [plotReach]: how far the lawn goes from the house.
     * [covered]: a sheet stands over the house.
     */
    fun mix(o: Outdoors, ear: Ear, falls: FloatArray, plotReach: Float, covered: Boolean, out: WorldLevels) {
        out.clear()
        val away = ear.away(plotReach)
        val lies = (o.cover / 6f).coerceIn(0f, 1f)
        val blows = 0.32f + 0.68f * o.wind.coerceIn(0f, 1f)

        // Snow swallows sound: the wind over it is lower and softer. While it falls there is hardly anything else.
        set(out, Bed.WIND, 0.62f * blows * (1f - 0.55f * away) * (1f - 0.30f * lies), lid = 9_000f - 7_700f * lies)
        set(out, Bed.EDGE, 0.50f * (0.25f + 0.75f * blows) * away, lid = 9_000f - 6_400f * lies)
        if (o.snowfall > 0f) set(out, Bed.SHOWER, 0.045f + 0.05f * o.snowfall, lid = 1_300f)

        if (o.rain > 0f) {
            val hard = o.rain.coerceIn(0f, 1f)
            // The drops are heard one by one only near what they fall on.
            set(out, Bed.RAIN, 0.70f * hard.pow(0.6f) * (1f - 0.72f * away))
            set(out, Bed.SHOWER, 0.60f * hard.pow(0.9f) * (0.7f + 0.3f * away))
        }

        var best = 0f
        for (i in 0 until falls.size / 3) {
            val dx = falls[i * 3] - ear.x; val dy = falls[i * 3 + 1] - ear.y; val dz = falls[i * 3 + 2] - ear.z
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            val level = 1f / (1f + (d / 9f).pow(1.7f))
            if (level > best) { best = level; out.pan[Bed.FALLS.ordinal] = ear.pan(falls[i * 3], falls[i * 3 + 2]) * 0.8f }
        }
        // Far off only its low part is left.
        if (best > 0f) set(out, Bed.FALLS, 0.80f * best * (1f - 0.35f * lies), lid = 1_600f + 7_400f * best)

        set(out, Bed.CRICKETS, 0.21f * o.crickets * (1f - 0.75f * away))

        if (covered) for (i in out.gain.indices) out.gain[i] *= 0.4f
    }

    private fun set(out: WorldLevels, bed: Bed, gain: Float, lid: Float = WorldLevels.OPEN) {
        out.gain[bed.ordinal] = gain.coerceIn(0f, 1f)
        out.lid[bed.ordinal] = lid
    }
}

/**
 * One bird heard: which, how loud, from which side and how far off ([lid]). [place]: where it sings from; a bird that
 * flies on takes its song with it ([Chorus.heard]). [id] tells one song from the next.
 */
internal data class Song(
    val voice: BirdVoice, val variant: Int, val gain: Float, val pan: Float, val lid: Float, val rate: Float,
    val place: Place? = null, val id: Int = 0,
)

/** Who sings next, from where, and when. Its own dice, so a test hears what a phone does. */
internal class Chorus(seed: Long = 7) {
    private class Spot(override val x: Float, override val y: Float, override val z: Float) : Place

    private val dice = java.util.Random(seed)
    private var waitMs = 3_000f
    private var last: Song? = null
    private var songs = 0

    /** The next song when its time has come. [ms] since the last call; [singer]: the bird to be seen that has this voice, if one is out. */
    fun step(o: Outdoors, ear: Ear, plotReach: Float, ms: Long, singer: (BirdVoice) -> Place? = { null }): Song? {
        val often = BirdVoice.often(o)
        if (often <= 0f) { waitMs = 6_000f; return null }
        waitMs -= ms * often
        if (waitMs > 0f) return null
        val all = BirdVoice.singing(o)
        // Another one answers, if there is another; and one that is close by is the likelier to be the one heard.
        val who = (all - setOfNotNull(last?.voice)).ifEmpty { all }
        val places = who.keys.associateWith(singer)
        val share = who.mapValues { (v, much) -> much * (places[v]?.let { 1f + 2.5f * close(ear, it) } ?: 1f) }
        var at = dice.nextFloat() * share.values.sum()
        val voice = share.entries.firstOrNull { at -= it.value; at <= 0f }?.key ?: share.keys.last()
        var variant = dice.nextInt(voice.variants)
        if (last?.voice == voice && last?.variant == variant) variant = (variant + 1) % voice.variants
        // Nobody of that kind to be seen: it sits somewhere in the trees round the plot.
        val place = places[voice] ?: run {
            val a = dice.nextFloat() * 6.2832f
            val d = plotReach * if (voice == BirdVoice.BUZZARD || voice == BirdVoice.CROW) 1.6f + 1.4f * dice.nextFloat() else 0.7f + 0.8f * dice.nextFloat()
            Spot(d * kotlin.math.sin(a), 2.5f + 5f * dice.nextFloat(), d * kotlin.math.cos(a))
        }
        // On the average one a minute for every unit of `often`; never two on top of each other, never a metronome. A bird beside the ear goes on.
        waitMs = 60_000f * (0.35f + 1.3f * dice.nextFloat()) / (1f + 0.8f * close(ear, place))
        return heard(Song(voice, variant, 0f, 0f, 0f, 0.95f + 0.10f * dice.nextFloat(), place, ++songs), ear).also { last = it }
    }

    /** [song] as it is heard from where the ear is now. */
    fun heard(song: Song, ear: Ear): Song {
        val p = song.place ?: return song
        val d = ear.far(p.x, p.y, p.z)
        return song.copy(
            gain = loudness(song.voice) * (REACH_M / d.coerceAtLeast(1f)).pow(1.1f).coerceIn(0.10f, 2.6f),
            pan = ear.pan(p.x, p.z),
            lid = (9_000f / (1f + (d / 45f).pow(1.6f))).coerceAtLeast(1_600f),
        )
    }

    /** 1 beside the ear … 0 from the distance a whole house is looked at from. */
    private fun close(ear: Ear, p: Place) = (1f - (ear.far(p.x, p.y, p.z) - 4f) / 22f).coerceIn(0f, 1f)

    private fun loudness(voice: BirdVoice) = when (voice) { BirdVoice.CROW -> 0.26f; BirdVoice.OWL -> 0.22f; BirdVoice.BUZZARD -> 0.20f; BirdVoice.TIT_WINTER -> 0.16f; else -> 0.24f }

    companion object {
        /** A bird this far off is heard at its own level. */
        const val REACH_M = 15f
    }
}
