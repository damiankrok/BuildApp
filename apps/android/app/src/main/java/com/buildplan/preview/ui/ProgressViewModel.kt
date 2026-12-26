package com.buildplan.preview.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.buildplan.preview.progress.BuildEvidence
import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.ConstructionTimeline
import com.buildplan.preview.progress.EditOutcome
import com.buildplan.preview.progress.ProgressSession
import com.buildplan.preview.progress.ProgressView
import com.buildplan.preview.progress.ProgressStore
import com.buildplan.preview.progress.TimelineCursor
import com.buildplan.preview.scene.ModelScene
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The open house's construction progress for the screens: a [ProgressSession]
 * (the rules, without Android) held above the Activity, re-bound whenever
 * another house is opened.
 *
 * Screens read [view], an immutable snapshot re-read after every change of
 * the saved record or the cursor, so they recompose exactly then. The cursor is view state:
 * it survives a rotation with this view model, returns to `Now` when another
 * house opens, and is never written anywhere.
 */
class ProgressViewModel(application: Application) : AndroidViewModel(application) {
    private val store = ProgressStore(File(application.filesDir, "progress"))

    var session: ProgressSession? by mutableStateOf(null)
        private set

    /** What the screens draw: re-read from the session after every change of the record or the cursor. */
    var view: ProgressView? by mutableStateOf(null)
        private set

    // A re-open must wait for the preceding write, including a rapid switch away and back to the same house.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(1)
    private var binding = 0L
    var saving by mutableStateOf(false)
        private set

    /** The last edit's outcome, for a transient notice; cleared by [consumeOutcome]. */
    var lastOutcome: EditOutcome? by mutableStateOf(null)
        private set

    private var boundScene: ModelScene? = null

    /**
     * True while the open scene is from the developer gallery (MARCOWKI-UI): its history can be looked at, but no
     * progress is read or written there — several gallery scenes share the showcase's model id, and an experiment in
     * one of them must never rewrite the owner's record of the house.
     */
    var developmentOnly: Boolean by mutableStateOf(false)
        private set

    /** Bind to the open scene; a different scene (or the same key reloaded) starts a new session at `Now`. */
    fun bind(scene: ModelScene?, development: Boolean = false) {
        if (scene === boundScene && development == developmentOnly) return
        val ticket = ++binding
        boundScene = scene
        developmentOnly = development
        session = null
        lastOutcome = null
        saving = false
        refresh()
        if (scene == null) return
        viewModelScope.launch {
            val loaded = withContext(io) { ProgressSession(scene, if (development) null else store) }
            if (ticket != binding) return@launch
            session = loaded
            refresh()
        }
    }

    /**
     * The open house is about to stand in another version: what of it can be worked out beforehand is, and the answer
     * puts it in place, in the frame the house changes. The record, the cursor and a save under way stay.
     */
    internal suspend fun follow(next: ModelScene): () -> Unit {
        val projection = withContext(Dispatchers.Default) { com.buildplan.preview.progress.StageProjection(next) }
        return {
            val was = boundScene
            if (was != null && was.key == next.key) {
                boundScene = next
                // Not read yet: read for the new one from the start.
                val s = session
                if (s == null) { boundScene = null; bind(next, developmentOnly) } else { session = s.over(next, projection); refresh() }
            }
        }
    }

    /** What the paid bills say of the house: it changes the picture of `Now` and nothing that is saved. */
    internal fun setPaid(evidence: BuildEvidence, example: Boolean = false) {
        val s = session ?: return
        if (s.costs == evidence && s.example == example) return
        s.costs = evidence
        s.example = example
        refresh()
    }

    // -- the cursor --------------------------------------------------------

    fun previewStop(stop: Int) {
        val s = session ?: return
        val cursor = ConstructionTimeline.STOPS.getOrNull(stop) ?: return
        if (s.cursor == cursor) return
        s.preview(cursor)
        refresh()
    }

    fun preview(stage: ConstructionStageKey) {
        val s = session ?: return
        s.preview(TimelineCursor.Stage(stage))
        refresh()
    }

    /** The house as it was when only [evidence] had been paid for. */
    internal fun previewPaid(evidence: BuildEvidence) {
        val s = session ?: return
        val cursor = TimelineCursor.Paid(evidence)
        if (s.cursor == cursor) return
        s.preview(cursor)
        refresh()
    }

    fun returnToNow() {
        val s = session ?: return
        if (s.cursor == TimelineCursor.Now) return
        s.returnToNow()
        refresh()
    }

    // -- edits (Etapy only) ------------------------------------------------

    fun startStage(stageId: String, completion: Double = 0.0, onSaved: () -> Unit = {}) =
        submit(onSaved) { it.startStage(stageId, completion) }

    fun setCompletion(stageId: String, completion: Double, onSaved: () -> Unit = {}) =
        submit(onSaved) { it.setCompletion(stageId, completion) }

    fun markDone(stageId: String, onSaved: () -> Unit = {}) = submit(onSaved) { it.markDone(stageId) }

    fun finishAndStart(stageId: String, nextId: String, onSaved: () -> Unit = {}) =
        submit(onSaved) { it.finishAndStart(stageId, nextId) }

    fun resetStage(stageId: String, onSaved: () -> Unit = {}) = submit(onSaved) { it.resetStage(stageId) }

    fun markDoneBefore(stageId: String, onSaved: () -> Unit = {}) = submit(onSaved) { it.markDoneBefore(stageId) }

    fun setCurrentTask(label: String?, onSaved: () -> Unit = {}) = submit(onSaved) { it.setCurrentTask(label) }

    /** The screen has said [outcome]; a newer one that arrived meanwhile is kept, never wiped. */
    fun consumeOutcome(outcome: EditOutcome) {
        if (lastOutcome === outcome) lastOutcome = null
    }

    private fun refresh() {
        view = session?.view()
    }

    private fun submit(onSaved: () -> Unit, edit: (ProgressSession) -> EditOutcome) = viewModelScope.async {
        val current = session ?: return@async EditOutcome.NotEditable
        if (saving) return@async EditOutcome.NotEditable
        val candidate = current.forEdit()
        val ticket = binding
        saving = true
        try {
            val outcome = withContext(io) { edit(candidate) }
            // The same house, in whatever version it stands by now.
            val live = session?.takeIf { ticket == binding }
            if (live != null) {
                // Scrubbing is allowed while saving. Only the record changes, never the chosen preview.
                candidate.preview(live.cursor)
                candidate.costs = live.costs
                candidate.example = live.example
                session = if (live === current) candidate else candidate.over(live.scene, live.projection)
                refresh()
                lastOutcome = outcome
                if (outcome == EditOutcome.Saved) onSaved()
            }
            outcome
        } finally {
            if (ticket == binding) saving = false
        }
    }
}
