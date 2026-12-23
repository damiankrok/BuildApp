package com.buildplan.preview.sound

import com.buildplan.preview.math.Vec3
import com.buildplan.preview.presentation.BirdVoice
import com.buildplan.preview.presentation.Outdoors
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
        return (side / sqrt(dx * dx + dz * dz + 4f)).coerceIn(-1f, 1f) * 0.75f
    }

    /** 1 at the distance the whole house is looked at from, more close by, less far off. */
    fun near(px: Float, py: Float, pz: Float): Float {
        val d = sqrt((px - x).pow(2) + (py - y).pow(2) + (pz - z).pow(2))
        return (2.6f * radius / d.coerceAtLeast(0.8f * radius)).pow(0.75f).coerceIn(0.3f, 1.5f)
    }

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

/** One bird heard: which, where, how loud, and how far off ([lid]). */
internal data class Song(val voice: BirdVoice, val variant: Int, val gain: Float, val pan: Float, val lid: Float, val rate: Float)

/** Who sings next and when. Its own dice, so a test hears what a phone does. */
internal class Chorus(seed: Long = 7) {
    private val dice = java.util.Random(seed)
    private var waitMs = 3_000f
    private var last: Song? = null

    /** The next song when its time has come. [ms] since the last call. */
    fun step(o: Outdoors, ear: Ear, plotReach: Float, ms: Long): Song? {
        val often = BirdVoice.often(o)
        if (often <= 0f) { waitMs = 6_000f; return null }
        waitMs -= ms * often
        if (waitMs > 0f) return null
        // On the average one a minute for every unit of `often`; never two on top of each other, never a metronome.
        waitMs = 60_000f * (0.35f + 1.3f * dice.nextFloat())
        val all = BirdVoice.singing(o)
        // Another one answers, if there is another.
        val who = (all - setOfNotNull(last?.voice)).ifEmpty { all }
        var at = dice.nextFloat() * who.values.sum()
        val voice = who.entries.firstOrNull { at -= it.value; at <= 0f }?.key ?: who.keys.last()
        var variant = dice.nextInt(voice.variants)
        if (last?.voice == voice && last?.variant == variant) variant = (variant + 1) % voice.variants
        val far = dice.nextFloat()
        val away = ear.away(plotReach)
        val loud = when (voice) { BirdVoice.CROW -> 0.26f; BirdVoice.OWL -> 0.22f; BirdVoice.BUZZARD -> 0.17f; BirdVoice.TIT_WINTER -> 0.15f; else -> 0.24f }
        return Song(voice, variant, loud * (1f - 0.68f * far) * (1f - 0.45f * away), (dice.nextFloat() * 2 - 1) * 0.8f,
            7_500f - 5_000f * far, 0.95f + 0.10f * dice.nextFloat()).also { last = it }
    }
}
