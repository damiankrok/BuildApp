package com.buildplan.preview.presentation

import com.buildplan.preview.progress.BuildPhase
import com.buildplan.preview.progress.BuildState

/**
 * How far the ground works have got on screen. [at] runs 0 bare plot → 1 the trenches are dug → 2 the reinforcement
 * lies in them and the footings are poured over it → 3 the foundation walls are cast between boards → 4 the boards are
 * off and the trenches filled back; [lawn] 0 earth → 1 grass.
 */
internal data class SiteFrame(val at: Float, val lawn: Float) {
    /** The trenches' depth as a share of the whole. */
    val dug get() = if (at <= 3f) ease(at) else 1f - ease((at - 3.25f) / 0.75f)
    val cages get() = ease((at - 1f) / 0.5f)
    val strips get() = ease((at - 1.45f) / 0.55f)
    val shutters get() = if (at <= 3f) ease((at - 2f) / 0.45f) else 1f - ease((at - 3f) / 0.3f)
    val stems get() = ease((at - 2.4f) / 0.6f)
    val open get() = at > 0f && at < BACK

    /** The garden's own lawn lies there again: the earth is not drawn at all. */
    val garden get() = !open && lawn == 1f

    private fun ease(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    companion object {
        const val BACK = 4f

        fun target(state: BuildState?): Float = when (state?.structure) {
            BuildPhase.SITE -> 0f
            BuildPhase.EXCAVATION -> 1f
            BuildPhase.FOOTINGS -> 2f
            BuildPhase.FOUNDATION_WALLS -> 3f
            else -> BACK
        }
    }
}

/**
 * The only movement of the building site: digging, pouring, laying and filling back, each step once, when the state
 * shown moves on. Going back is a cut, and at rest [step] hands out the same frame, so nothing is drawn for it.
 */
internal class SiteMotion {
    var frame = SiteFrame(SiteFrame.BACK, 1f)
        private set
    private var goal = SiteFrame.BACK

    /** What stands on the foundations waits for them: true until they are ready. */
    val holdsHouse: Boolean get() = goal == SiteFrame.BACK && frame.at < 3f

    /** Begin the whole build over, from the bare plot. */
    fun restart() { frame = SiteFrame(0f, 0f) }

    /** Show [state] at once, as a house just opened with animations off. */
    fun settle(state: BuildState?) {
        goal = SiteFrame.target(state)
        frame = SiteFrame(goal, if (state == null || state.lawn) 1f else 0f)
    }

    fun step(state: BuildState?, ms: Long, instant: Boolean, entering: Boolean): SiteFrame {
        val wanted = SiteFrame.target(state)
        if (wanted != goal) {
            // A pit after a filled plot is dug, not uncovered; anything further back than now is simply shown.
            if (frame.at == SiteFrame.BACK && wanted > 0f && wanted < SiteFrame.BACK) frame = frame.copy(at = 0f)
            goal = wanted
        }
        var at = frame.at
        if (instant || at > goal) at = goal
        else if (at < goal) at = (at + ms / STEP_MS[at.toInt().coerceIn(0, 3)]).coerceAtMost(goal)
        val grass = if (!entering && (state == null || state.lawn)) 1f else 0f
        val lawn = when {
            instant || frame.lawn > grass -> grass
            // The garden is laid last, on ground that is level again.
            at == goal -> (frame.lawn + ms / LAWN_MS).coerceAtMost(grass)
            else -> frame.lawn
        }
        if (at != frame.at || lawn != frame.lawn) frame = SiteFrame(at, lawn)
        return frame
    }

    companion object {
        private val STEP_MS = floatArrayOf(640f, 720f, 720f, 720f)
        private const val LAWN_MS = 700f

        /** From the bare plot to ground a house can stand on: what the entrance waits before its first stage. */
        const val LEAD_MS = 2_080L
    }
}

/** What of the scenery stands on a building site. */
internal object SiteScenery {
    /**
     * The trees were there before the builders and stay. Everything the garden brings — grass, bushes, the path — waits
     * for the garden, and so does the dog; the people of the house and their cat wait until it has doors.
     */
    fun kinds(now: SiteFrame, state: BuildState?): Set<SceneryKind>? = when {
        now.garden && state == null -> null
        now.lawn < 1f -> GROUND
        else -> buildSet {
            addAll(GROUND)
            add(SceneryKind.BUSH); add(SceneryKind.PATH); add(SceneryKind.DOG)
            if (!now.open) add(SceneryKind.BASE)
            if (state == null || state.structure == BuildPhase.JOINERY) { add(SceneryKind.RESIDENT); add(SceneryKind.CAT) }
        }
    }

    private val GROUND = setOf(SceneryKind.TREE, SceneryKind.CLIFF)
}
