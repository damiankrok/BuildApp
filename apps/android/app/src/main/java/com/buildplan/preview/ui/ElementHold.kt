package com.buildplan.preview.ui

import com.buildplan.preview.render.PickOutcome

/**
 * One touch on the house and what became of it (1415). A hold answers after the pick, a frame or two later than the
 * finger; the lift that follows must neither tap what lies under the panel nor close it, and a turn begun meanwhile
 * must let go.
 */
internal class HoldTouch {
    private var touch = 0
    private var down = false
    private var held = false

    /** What the hold opened has this touch until every finger is up. */
    var taken = false
        private set

    /** Whether a lift now is a tap: a held finger's never is, whether or not the hold found anything. */
    val taps: Boolean get() = !held && !taken

    fun down() {
        touch++
        down = true
        held = false
        taken = false
    }

    /** The finger has rested long enough. The number tells this touch from a later one when the pick answers. */
    fun held(): Int {
        held = true
        return touch
    }

    /** Something opened by the hold numbered [at]. A finger already gone, or a new one, is left alone. */
    fun take(at: Int) {
        if (down && at == touch) taken = true
    }

    fun up() {
        down = false
        taken = false
    }
}

/** What a hold means, from what the renderer found under the finger and what of the plot is there. */
internal sealed interface HoldMeaning {
    /** An element of the house, by the pick's id; null: only a pane may be there, which the pick sees through. */
    data class Element(val pickedId: String?) : HoldMeaning
    data object Fence : HoldMeaning
    data class Lawn(val ground: HeldGround.Lawn) : HoldMeaning
    data object Nothing : HoldMeaning

    companion object {
        /**
         * The nearer thing wins: a wall in front of the fence is the wall, the fence in front of a wall is the fence.
         * [before]: whether the picked element stands before the fence. [pane]: whether a window's glass is hit where
         * the pick saw only garden behind it.
         */
        fun of(outcome: PickOutcome, ground: HeldGround?, before: (String, HeldGround.Fence) -> Boolean, pane: () -> Boolean): HoldMeaning {
            val id = when (outcome) {
                is PickOutcome.Hit -> outcome.objectId
                is PickOutcome.Light -> outcome.objectId
                is PickOutcome.Photo -> outcome.objectId
                PickOutcome.Unchanged -> return Nothing
                is PickOutcome.Gate, PickOutcome.Empty -> null
            }
            if (id != null) return if (ground is HeldGround.Fence && !before(id, ground)) Fence else Element(id)
            return when {
                ground is HeldGround.Fence -> Fence
                outcome is PickOutcome.Empty && pane() -> Element(null)
                outcome is PickOutcome.Empty && ground is HeldGround.Lawn -> Lawn(ground)
                else -> Nothing
            }
        }
    }
}
