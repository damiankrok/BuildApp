package com.buildplan.preview.presentation

import com.buildplan.preview.scene.ViewerState

/** Which waves throw something off a roof, and from when. Kept apart from the drawing so it can be asked on the JVM. */
internal class BurstWaves {
    /** One wave under way on [roof], set off at [startMs] of the frame clock, by a finger or by the roof itself. */
    class Wave(val roof: String, val startMs: Long, val touched: Boolean) {
        /** What the crest had not reached when the wave was cut short, seconds after its start, never leaves. */
        var untilS = NEVER
            internal set
        fun age(now: Long) = (now - startMs) / 1000f
    }

    private var lastTouchedMs = Long.MIN_VALUE
    private var own: Wave? = null
    private var ownProgress = RoofRipple.REST

    /** Whether the last look at the roof saw a wave: then the next one matters too. */
    val busy get() = ownProgress != RoofRipple.REST

    /**
     * The waves that set off since the last call. [roof] is null while nothing may be thrown — a dry or hidden roof, a
     * house on the drawing board. [progress] is the roof's own wave; [touched] are those a finger started, each its own.
     */
    fun follow(roof: String?, progress: Float, touched: RoofWaves?, now: Long): List<Wave> {
        val out = ArrayList<Wave>(0)
        if (touched != null) {
            for (i in 0 until MOST) {
                val start = touched.start(i) ?: break
                if (start > now || start <= lastTouchedMs) continue
                lastTouchedMs = start
                if (roof != null && now - start < LATE_MS) out += Wave(roof, start, true)
            }
        } else if (progress != RoofRipple.REST && (ownProgress == RoofRipple.REST || progress < ownProgress)) {
            val start = now - (progress * RoofRipple.DURATION_MS).toLong()
            if (roof != null && now - start < LATE_MS) out += Wave(roof, start, false).also { own = it }
        }
        // The roof's own wave gives way to a finger, or to a card over the house: what it has not reached stays.
        val next = if (touched == null) progress else RoofRipple.REST
        if (next == RoofRipple.REST && ownProgress != RoofRipple.REST) {
            own?.let { w -> if (w.age(now) < RoofRipple.DURATION_MS / 1000f - 0.1f) w.untilS = w.age(now) }
            own = null
        }
        ownProgress = next
        return out
    }

    fun clear() { lastTouchedMs = Long.MIN_VALUE; own = null; ownProgress = RoofRipple.REST }

    companion object {
        /** As many as the roof carries at once (`RoofWaves`). */
        const val MOST = 5
        /** A wave this old is let go rather than joined half way. */
        const val LATE_MS = 450L
        const val NEVER = 1_000f

        /** The cinematic look with the whole house on its plot, and roof [id] seen and tiled. */
        fun stands(state: ViewerState, plotShown: Boolean, visible: Set<String>, building: Set<String>, id: String) =
            state.presentation == PresentationMode.CINEMATIC && plotShown && !state.isIsolating && !state.underConstruction && id in visible && id !in building
    }
}
