package com.buildplan.preview.presentation

import com.buildplan.preview.math.Bounds
import kotlin.math.abs

/**
 * OWNER (1416): "jak będzie dachówka podskakiwać, a będzie na niej śnieg, to powinna wyrzucać takie elementy śniegu".
 * What the waves of the tiles ([RoofRipple], [RoofWaves]) do to the snow lying on them: it is carried up on the crest,
 * breaks into lumps there, lies thin behind it and fills again.
 *
 * The tiles forget a wave once it has left the roof; the snow does not. Each front goes on in thought at the pace it
 * had, so how far it is past a place says how long ago it passed, and `snow.mat` needs nothing but the fronts.
 */
internal class SnowWaves {
    private class Front(var startMs: Long, val harm: Float)

    private val passing = ArrayDeque<Front>()
    private var bounds = Bounds.EMPTY
    private var told: FloatArray = NONE
    private var toldHarm = 0f

    /** The roof the waves run over, or null while its snow is whole. */
    var roof: String? = null
        private set

    /**
     * What the tiles' material was just given: the roof, and how many milliseconds ago each of the waves on it began.
     * [touched]: a finger did it, and it shakes off more than the house's own idle wave.
     */
    fun hear(id: String, box: Bounds, elapsedMs: FloatArray, touched: Boolean) {
        if (id != roof) passing.clear()
        roof = id
        bounds = box
        told = elapsedMs
        toldHarm = if (touched) TOUCHED else IDLE
    }

    /** Once a frame, on the snow's own clock. */
    fun step(nowMs: Long) {
        for (e in told) {
            val start = nowMs - e.toLong()
            // The tiles count on the house's clock, which may stop for a moment: a front already known is set right by them.
            val known = passing.minByOrNull { abs(it.startMs - start) }?.takeIf { abs(it.startMs - start) < SAME_MS }
            if (known != null) known.startMs = start else passing.addLast(Front(start, toldHarm))
        }
        told = NONE
        while (passing.isNotEmpty() && (nowMs - passing.first().startMs > LIFE_MS || passing.size > MOST)) passing.removeFirst()
        if (passing.isEmpty()) roof = null
    }

    val alongX get() = bounds.size.x > bounds.size.z
    /** Metres a front runs in a second. */
    val speed get() = ((if (alongX) bounds.size.x else bounds.size.z) + RoofRipple.RUN_OVER) / RoofRipple.DURATION_MS * 1000
    val harm get() = passing.maxOfOrNull { it.harm } ?: 0f

    /** The fronts now, [MOST] of them, [FAR] where there is none: on the roof exactly where the tiles have them. */
    fun fronts(nowMs: Long, out: FloatArray) {
        for (i in out.indices) out[i] = passing.getOrNull(i)?.let { RoofRipple.front(bounds, (nowMs - it.startMs).toFloat() / RoofRipple.DURATION_MS) } ?: FAR
    }

    fun clear() { passing.clear(); roof = null; told = NONE }

    companion object {
        const val MOST = 5
        const val FAR = 10_000f
        const val TOUCHED = 0.88f
        /** The house does it by itself every quarter of a minute: gently, or the roof would never be seen under whole snow. */
        const val IDLE = 0.3f
        /** The last place on the roof is whole again this long after a front has begun: `snow.mat` fills in 6.4 to 9.6 s. */
        const val LIFE_MS = RoofRipple.DURATION_MS + 10_000
        /** Two waves begin at least 300 ms apart ([RoofWaves.tap]). */
        private const val SAME_MS = 250L
        private val NONE = FloatArray(0)

        /** The highest any tile hops, and what its tipped corner adds, metres. The material knows the same number. */
        const val HIGHEST = RoofRipple.HEIGHT * 1.48f + 0.10f
    }
}
