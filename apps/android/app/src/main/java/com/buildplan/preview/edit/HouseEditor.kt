package com.buildplan.preview.edit

import com.buildplan.preview.scene.BundleVec3
import com.buildplan.preview.scene.ModelScene
import kotlinx.coroutines.flow.StateFlow

/** Where the editor of the open house stands. */
sealed interface EditorStatus {
    /** Nobody is editing. */
    data object Closed : EditorStatus

    /** The engine starts and reads the house: the first time a second or two, then at once. */
    data object Opening : EditorStatus

    data class Ready(
        val state: EditState,
        /** An edit is on its way: the house on the screen is still the one before it. */
        val working: Boolean = false,
    ) : EditorStatus

    /** The house cannot be edited here; [reason] is a [EditorProblem]. */
    data class Unavailable(val reason: EditorProblem) : EditorStatus
}

enum class EditorProblem {
    /** This processor has no engine in this build. */
    NO_ENGINE,

    /** The house came without its model (analysed by an older version). */
    NO_MODEL,

    /** The engine stopped and did not come back. */
    STOPPED,

    /** The edits could not be written: no space, or a damaged file. */
    STORAGE,
}

/** What an edit came to. */
sealed interface EditOutcome {
    data class Done(val state: EditState) : EditOutcome
    data class Refused(val refusal: EditRefusal) : EditOutcome
    data object Failed : EditOutcome
}

/**
 * The one door from the screen to the house editor (docs/HOUSE_EDITING.md). The engine behind it owns every rule;
 * the screen owns none. Implemented over the embedded engine in this package; the UI's tests script their own.
 */
interface HouseEditor {
    val status: StateFlow<EditorStatus>

    /** Open the editor on [scene]. Idempotent for the same house. */
    fun open(scene: ModelScene)

    /** Let go of the engine. What was edited stays: it is written after every edit. */
    fun close()

    /**
     * [at]: where on it, in the model's frame; of a thing made of parts the answer is then the part there. [paint]: the
     * finger paints, and what is meant is the whole surface there (1435), whatever it is made of.
     */
    suspend fun inspect(target: String, at: BundleVec3? = null, paint: Boolean = false): EditSheet?

    companion object {
        /** For [preview]: the whole house as it stands, no storey open. */
        const val WHOLE = "*"
    }

    /** What can be put on the bare plot. */
    suspend fun additions(): List<String>

    /**
     * What [edit] would give, or null when it cannot be done or a newer question has overtaken it. With a [storey] it is
     * told for whoever looks at that storey from above, or at the [WHOLE] house, and so is a refusal.
     */
    suspend fun preview(edit: Edit, storey: String? = null): EditPreview?

    /**
     * Do it. Returns once the new house stands on the screen (the camera, the selection and the weather untouched),
     * or with the reason why not.
     */
    suspend fun apply(edit: Edit): EditOutcome
    suspend fun undo(): EditOutcome
    suspend fun redo(): EditOutcome

    /** Back to the house as it was delivered; [undo] brings the edits back. */
    suspend fun reset(): EditOutcome

    /** The floor plans of the house as it stands, or as [edit] would leave it (null: it cannot be done), or as it was [delivered]. */
    suspend fun plan(edit: Edit? = null, delivered: Boolean = false): DrawnPlan? = null

    /** What is not as it was delivered. */
    suspend fun changes(): HouseChanges? = null
}
