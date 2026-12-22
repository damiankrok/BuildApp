package com.buildplan.preview.edit

import com.buildplan.preview.scene.ModelScene
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The editor of a build that has no engine: it says so and refuses nothing silently. */
object NoHouseEditor : HouseEditor {
    private val state = MutableStateFlow<EditorStatus>(EditorStatus.Closed)
    override val status: StateFlow<EditorStatus> = state

    override fun open(scene: ModelScene) { state.value = EditorStatus.Unavailable(EditorProblem.NO_ENGINE) }
    override fun close() { state.value = EditorStatus.Closed }
    override suspend fun inspect(target: String): EditSheet? = null
    override suspend fun additions(): List<String> = emptyList()
    override suspend fun preview(edit: Edit): EditPreview? = null
    override suspend fun apply(edit: Edit): EditOutcome = EditOutcome.Failed
    override suspend fun undo(): EditOutcome = EditOutcome.Failed
    override suspend fun redo(): EditOutcome = EditOutcome.Failed
    override suspend fun reset(): EditOutcome = EditOutcome.Failed
}
