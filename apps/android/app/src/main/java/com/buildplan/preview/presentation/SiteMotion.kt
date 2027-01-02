package com.buildplan.preview.presentation

import com.buildplan.preview.progress.BuildPhase
import com.buildplan.preview.progress.BuildState

/**
 * How far the ground works have got on screen. [at] runs 0 bare plot → 1 the trenches are dug → 2 the boards stand, the
 * finished cages lie between them and the footings are poured over them, once → 3 the boards are struck and the insulation
 * is on → 4 the trenches are filled back, and only then the slab is poured (OWNER, 1443); [lawn] 0 earth → 1 grass. [rough] 1 the plot lies as it was bought, in heaps and
 * hollows (OWNER, 1433) → 0 it has been levelled, together with the garden (OWNER, 1434).
 */
internal data class SiteFrame(val at: Float, val lawn: Float, val rough: Float = 0f) {
    /** The trenches' depth as a share of the whole. */
    val dug get() = if (at <= 3f) ease(at) else 1f - ease((at - 3f) / 0.7f)
    /** How far what fills the trenches is trodden down to the earth round them: no darker patch comes or is left to vanish. */
    val trodden get() = maxOf(1f - ease(at / 0.3f), ease((at - 3.15f) / 0.5f))
    /** Set piece by piece: how much of their time has gone. */
    val shutters get() = share((at - 1f) / 0.45f)
    /** Struck, they go down beside the concrete and never over it: how much of their height still stands. */
    val boarded get() = 1f - ease((at - 2f) / 0.45f)
    /** Made up before: the cages rise whole from the floor of the trench, as do the boards of insulation. */
    val cages get() = ease((at - 1.42f) / 0.26f)
    val insulation get() = ease((at - 2.40f) / 0.55f)
    /** Poured: the concrete's height. */
    val strips get() = ease((at - 1.70f) / 0.30f)
    /** The slab is poured on the ground filled back, for a house whose model has none of its own. */
    val slab get() = ease((at - 3.65f) / 0.35f)
    val open get() = at > 0f && at < BACK

    /** The garden's own lawn lies there again: the earth is not drawn at all. */
    val garden get() = !open && lawn == 1f

    private fun share(t: Float) = t.coerceIn(0f, 1f)
    private fun ease(t: Float) = share(t).let { it * it * (3 - 2 * it) }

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

    /** The last [step] moved something. */
    var moving = false
        private set

    /** What stands on the foundations waits for them: true until they are ready. */
    val holdsHouse: Boolean get() = goal == SiteFrame.BACK && frame.at < FILLED

    /** Begin the whole build over, from the bare plot. */
    fun restart() { frame = SiteFrame(0f, 0f, 1f) }

    /** Show [state] at once, as a house just opened with animations off. */
    fun settle(state: BuildState?) {
        goal = SiteFrame.target(state)
        frame = SiteFrame(goal, if (state == null || state.lawn) 1f else 0f, roughOf(state))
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
        // The plot is levelled when its garden is made, not before (OWNER, 1434).
        val even = if (entering && !instant) frame.rough else roughOf(state)
        val rough = if (instant || frame.rough < even) even else if (at == goal) (frame.rough - ms / LEVEL_MS).coerceAtLeast(even) else frame.rough
        val grass = if (!entering && (state == null || state.lawn)) 1f else 0f
        val lawn = when {
            instant || frame.lawn > grass -> grass
            // The garden is laid last, on ground that is all but level again.
            at == goal && (rough < 0.4f || grass < frame.lawn) -> (frame.lawn + ms / LAWN_MS).coerceAtMost(grass)
            else -> frame.lawn
        }
        moving = at != frame.at || lawn != frame.lawn || rough != frame.rough
        if (moving) frame = SiteFrame(at, lawn, rough)
        return frame
    }

    companion object {
        private val STEP_MS = floatArrayOf(560f, 1_460f, 620f, 560f)
        /** So far filled back, the slab is begun: nobody waits over bare earth (1443). */
        const val FILLED = 3.55f
        private const val LAWN_MS = 700f
        private const val LEVEL_MS = 780f

        private fun roughOf(state: BuildState?) = if (state?.levelled == false) 1f else 0f

        /** From the bare plot to ground a house can stand on: what the entrance waits before its first stage. */
        const val LEAD_MS = 2_980L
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
            if (state == null || state.mower || state.isWhole) { add(SceneryKind.MOWER); add(SceneryKind.DOCK) }
            if (state == null || state.structure == BuildPhase.JOINERY) { add(SceneryKind.RESIDENT); add(SceneryKind.CAT) }
        }
    }

    private val GROUND = setOf(SceneryKind.TREE, SceneryKind.CLIFF)
}
