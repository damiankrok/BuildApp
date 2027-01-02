package com.buildplan.preview.presentation

/**
 * The time the garden lives by: whoever walks in it, the mower, the birds, the wind, the water. It is counted from the
 * frames that are drawn, each of them [LONGEST_MS] at most, so a late frame is a pause and not a jump.
 */
class GardenClock {
    private var ms = 0L

    /** The time as it is drawn: in steps of a picture, so the garden asks for no more of them however fast the display runs. */
    var shownMs = 0L
        private set

    fun reset() { ms = 0L; shownMs = 0L }

    /** [calm]: pictures come [CALM_FRAME_MS] apart; the garden is as fast as ever. */
    fun step(frameMs: Long, lives: Boolean, calm: Boolean) {
        if (!lives || frameMs <= 0) return
        ms += frameMs.coerceAtMost(LONGEST_MS)
        if (ms - shownMs >= if (calm) CALM_FRAME_MS else FRAME_MS) shownMs = ms
    }

    companion object {
        const val FRAME_MS = 32L
        const val CALM_FRAME_MS = 60L
        const val LONGEST_MS = 100L

        /**
         * Only the owner's switch, the system's "no animations" and a hot phone stop it. A warm phone, battery saver, an
         * open panel or a house left alone do not: they make it [calm][step].
         */
        fun lives(on: Boolean, reducedMotion: Boolean, overheated: Boolean): Boolean = on && !reducedMotion && !overheated
    }
}
