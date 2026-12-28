package com.buildplan.preview.presentation

/**
 * A storey laid open for the cost statistics: what stands above it is lifted off, and set down again.
 *
 * Every object has one presence, 1 in its place … 0 gone, and a change of mind turns it round from where it is, so
 * a second tap in mid-air never makes the house jump. The highest go first and come back last. Presentation only:
 * no geometry is uploaded, the look, its lights and the garden are untouched. Timed by the frame clock.
 */
internal class StoreyExposure {
    private class Run(val from: Float, val to: Float, val startMs: Long)

    private val runs = HashMap<String, Run>()
    private var endMs = 0L

    /** What is off the house, or on its way off. */
    var lifted: Set<String> = emptySet()
        private set

    /** What has left the scene. Changes twice in a run at most: its start and its end. */
    var gone: Set<String> = emptySet()
        private set

    /** The objects on their way now. */
    val moving: Set<String> get() = runs.keys

    val running: Boolean get() = runs.isNotEmpty()

    /** Lift off exactly [off]; whatever else is off comes back. [topOf] is an object's highest point, metres. */
    fun aim(off: Set<String>, topOf: (String) -> Double, clockMs: Long, instant: Boolean) {
        if (off == lifted) return
        val changed = (off - lifted) + (lifted - off)
        if (instant) {
            runs.clear()
            lifted = off
            gone = off
            return
        }
        val tops = changed.associateWith(topOf)
        val high = tops.values.max()
        val span = (high - tops.values.min()).coerceAtLeast(0.01)
        for ((id, top) in tops) {
            val leaves = id in off
            val rank = if (leaves) (high - top) / span else 1.0 - (high - top) / span
            runs[id] = Run(presence(id, clockMs), if (leaves) 0f else 1f, clockMs + (SPREAD_MS * rank).toLong())
        }
        endMs = clockMs + DURATION_MS
        lifted = off
        gone = gone intersect off
    }

    /** Let a finished run go. True when what is in the scene changed. */
    fun settle(clockMs: Long): Boolean {
        if (runs.isEmpty() || clockMs < endMs) return false
        runs.clear()
        gone = lifted
        return true
    }

    /** Exactly [off] is off the house from now on, whatever moved before. */
    fun stand(off: Set<String>) {
        runs.clear()
        lifted = off
        gone = off
    }

    fun clear() {
        runs.clear()
        lifted = emptySet()
        gone = emptySet()
    }

    fun presence(id: String, clockMs: Long): Float {
        val run = runs[id] ?: return if (id in lifted) 0f else 1f
        val travelled = ((clockMs - run.startMs).coerceAtLeast(0L).toFloat() / RUN_MS)
        return if (run.to > run.from) minOf(run.to, run.from + travelled) else maxOf(run.to, run.from - travelled)
    }

    companion object {
        /** One object's own way, and how far apart the first and the last set off. */
        const val RUN_MS = 600L
        const val SPREAD_MS = 250L
        const val DURATION_MS = RUN_MS + SPREAD_MS

        /** How high an object is raised before it is gone. */
        const val RISE_M = 3.2f

        /** Below this presence an object also shrinks away: it leaves, it is not switched off. */
        private const val SHRINK_BELOW = 0.42f

        private fun smooth(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

        /** Where an object of this presence stands; null in its place. No glow: nothing may flash. */
        fun lift(presence: Float): Lift? = if (presence >= 1f) null else Lift(
            dy = RISE_M * (1f - smooth(presence)),
            scale = maxOf(Entrance.SPECK, smooth(presence / SHRINK_BELOW)),
        )

        /** The moment of a tiled roof's build ([RoofBuild]) that shows it at this presence. */
        fun roofMoment(presence: Float): Long = (presence.coerceIn(0f, 1f) * (RoofBuild.DURATION_MS - 1)).toLong()
    }
}
