package com.buildplan.preview.edit

import kotlinx.serialization.json.JsonObject
import com.buildplan.preview.scene.BundleVec3
import com.buildplan.preview.scene.ModelScene
import java.io.File
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/** The screen the edited house stands on, as the session sees it. Called on the session's own thread. */
interface HouseStage {
    /** What house [key] was delivered as, or null when another one is open by now. */
    fun delivered(key: String): Delivered?

    /** Whether the house on the screen is what the edits gave, not the delivered one. */
    fun standsEdited(key: String): Boolean

    /**
     * Put another version of house [key] in place of the one on the screen: [scene], or with null the delivered one.
     * Returns once it is drawn, or false when it cannot be: then what stood stands. True as well when the owner has
     * opened another house meanwhile: there is nothing left to show.
     */
    suspend fun present(key: String, scene: File?): Boolean
}

/**
 * How long the session waits, and for what. A dead engine is noticed at once by its process going; these only catch one
 * that lives and says nothing, so they are long: a slow phone under load must not have a working engine taken away.
 */
data class EditorPatience(
    val startMs: Long = 90_000,
    /** Reading the house and replaying every edit of it. */
    val openMs: Long = 120_000,
    val changeMs: Long = 90_000,
    val askMs: Long = 30_000,
    /** How long an engine nobody sees is kept, in case the owner comes back. */
    val keepMs: Long = 45_000,
) {
    companion object {
        /** What every session takes; a device test on an emulator without a processor of its own waits longer. */
        @Volatile var usual = EditorPatience()
    }
}

/**
 * [HouseEditor] over the embedded engine.
 *
 * One change at a time, in the order they were asked for; the next one starts when the house of the last one stands.
 * Questions do not wait in that line. Of the previews only the newest waits; the one under way is answered.
 *
 * The engine is a guest: it may die in the middle of an edit, or be let go while the app is out of sight. What it had
 * saved is on the disk, so a new one replays it and nobody notices. An edit that brings the engine down is tried once
 * more; if it does so again it is given up and the house stays as it was.
 *
 * Everything here runs on [scope]'s one thread.
 */
class EngineHouseEditor(
    private val scope: CoroutineScope,
    /** Null: this phone has no engine. */
    private val launcher: EngineLauncher?,
    private val files: EditFiles,
    private val stage: HouseStage,
    private val patience: EditorPatience = EditorPatience.usual,
    private val io: CoroutineContext = Dispatchers.IO,
) : HouseEditor {
    private class House(val key: String) {
        var link: EngineLink? = null
        var state = EditState()
    }

    private val shown = MutableStateFlow<EditorStatus>(EditorStatus.Closed)
    override val status: StateFlow<EditorStatus> = shown

    private var house: House? = null
    private val line = Mutex()
    private var leaving: Job? = null
    private val here: CoroutineContext = scope.coroutineContext.minusKey(Job)

    // -----------------------------------------------------------------------
    // Opening and letting go
    // -----------------------------------------------------------------------

    override fun open(scene: ModelScene) {
        val same = house?.key == scene.key
        if (same && (shown.value is EditorStatus.Opening || shown.value is EditorStatus.Ready)) return
        close()
        if (launcher == null) { shown.value = EditorStatus.Unavailable(EditorProblem.NO_ENGINE); return }
        val now = House(scene.key)
        house = now
        shown.value = EditorStatus.Opening
        scope.launch {
            line.withLock {
                if (house !== now) return@withLock
                val problem = begin(now)
                if (house !== now) letGo(now)
                else shown.value = if (problem == null) EditorStatus.Ready(now.state) else EditorStatus.Unavailable(problem)
            }
        }
    }

    override fun close() {
        val was = house
        house = null
        shown.value = EditorStatus.Closed
        overtake()
        leaving?.cancel()
        // A change under way is finished first: it is the owner's, and half of it is already on the disk.
        if (was != null) scope.launch { line.withLock { letGo(was) } }
    }

    /**
     * The house at the start stands as delivered although it has edits (they were made on another delivery of it, or
     * its files were lost): replay them once, and show what they give. Nobody is told, whatever comes of it.
     */
    fun replay(scene: ModelScene) {
        if (launcher == null || house != null) return
        scope.launch {
            line.withLock {
                if (house != null) return@withLock
                val quiet = House(scene.key)
                begin(quiet)
                letGo(quiet)
            }
        }
    }

    /** The app is out of sight: keep the engine a while, then let it go. */
    fun hide() {
        leaving?.cancel()
        leaving = scope.launch {
            delay(patience.keepMs)
            rest()
        }
    }

    /** Back again: have the engine ready before the finger is down. */
    fun show() {
        leaving?.cancel()
        val now = house ?: return
        if (shown.value is EditorStatus.Ready && now.link == null) scope.launch {
            line.withLock { if (house === now && now.link == null) reconnect(now) }
        }
    }

    /** Memory is short: an engine that is not at work goes now. */
    fun rest() {
        val now = house ?: return
        if (line.tryLock()) try { letGo(now) } finally { line.unlock() }
    }

    /** The app is being torn down, [scope] with it: no engine outlives it. */
    fun end() {
        house?.let(::letGo)
        house = null
        shown.value = EditorStatus.Closed
    }

    private fun letGo(h: House) {
        h.link?.end()
        h.link = null
    }

    /** Start the engine on [h] and have its house on the screen. The reason why not, or null. */
    private suspend fun begin(h: House): EditorProblem? {
        repeat(TRIES) { attempt ->
            try {
                connect(h)
                return if (bringToScreen(h)) null else EditorProblem.STOPPED
            } catch (e: EngineGone) {
                letGo(h)
                if (attempt == TRIES - 1) return EditorProblem.STOPPED
            } catch (e: NoModel) {
                return EditorProblem.NO_MODEL
            } catch (e: IOException) {
                return EditorProblem.STORAGE
            } catch (e: Unreadable) {
                letGo(h)
                return EditorProblem.STORAGE
            }
        }
        return EditorProblem.STOPPED
    }

    /** After an opening: usually what stands on the screen already is the house as it was last edited. */
    private suspend fun bringToScreen(h: House): Boolean {
        val edited = h.state.scene != null
        if (stage.standsEdited(h.key) != edited || edited && !current(h)) if (!stage.present(h.key, sceneOf(h))) return false
        remember(h)
        return true
    }

    private suspend fun current(h: House): Boolean {
        val delivered = stage.delivered(h.key) ?: return true
        return withContext(io) { try { files.standing(h.key, delivered.contentHash) is Standing.Edited } catch (e: IOException) { false } }
    }

    private class NoModel : Exception()
    private class Unreadable : Exception()

    /** A running engine with [h] open in it: the one there is, or a new one that has replayed the edits. */
    private suspend fun connect(h: House): EngineLink {
        h.link?.let { if (!it.gone) return it }
        h.link = null
        val delivered = stage.delivered(h.key) ?: throw EngineGone("another house is open")
        val model = withContext(io) { files.base(h.key, delivered.contentHash) } ?: throw NoModel()
        val link = withContext(io) { EngineLink(requireNotNull(launcher)) }
        try {
            if (link.greeted(patience.startMs) != PROTOCOL) { link.end(); throw EngineGone("the engine speaks another protocol") }
            val reply = link.ask("OPEN", patience.openMs, mapOf("model" to JsonPrimitive(model.absolutePath), "work" to JsonPrimitive(files.dir(h.key).absolutePath)))
            h.state = stateOf(reply) ?: run { link.end(); throw Unreadable() }
            h.link = link
            return link
        } catch (e: kotlinx.coroutines.CancellationException) {
            link.end()
            throw e
        }
    }

    /** The engine again, let go of or fallen between two edits; null when it does not come: the next question tries again. */
    private suspend fun reconnect(h: House): EngineLink? {
        val link = try {
            connect(h)
        } catch (e: EngineGone) { null } catch (e: NoModel) { null } catch (e: Unreadable) { null } catch (e: IOException) { null }
        if (link != null && shown.value is EditorStatus.Ready) shown.value = EditorStatus.Ready(h.state)
        return link
    }

    // -----------------------------------------------------------------------
    // Questions
    // -----------------------------------------------------------------------

    override suspend fun inspect(target: String, at: BundleVec3?, paint: Boolean): EditSheet? = withContext(here) {
        ask("INSPECT", listOfNotNull("target" to JsonPrimitive(target), at?.let { "at" to JsonObject(mapOf("x" to JsonPrimitive(it.x), "y" to JsonPrimitive(it.y), "z" to JsonPrimitive(it.z))) }, ("paint" to JsonPrimitive(true)).takeIf { paint }).toMap(), again = true)?.let { read(it, "sheet", EditSheet.serializer()) }
    }

    override suspend fun additions(): List<String> = withContext(here) {
        ask("ADDITIONS")?.let { read(it, "additions", ListSerializer(String.serializer())) }.orEmpty()
    }

    override suspend fun plan(edit: Edit?, delivered: Boolean): DrawnPlan? = withContext(here) {
        // Of a house that is being changed nobody can say what one more edit would make.
        if (edit != null && (shown.value as? EditorStatus.Ready)?.working != false) return@withContext null
        ask("PLAN", listOfNotNull(edit?.let { "edit" to json(it) }, ("delivered" to JsonPrimitive(true)).takeIf { delivered }).toMap())?.let { read(it, "plan", DrawnPlan.serializer()) }
    }

    override suspend fun changes(): HouseChanges? = withContext(here) {
        ask("CHANGES")?.let { read(it, "changes", HouseChanges.serializer()) }
    }

    private class Question(val edit: Edit, val storey: String?) { val answer = CompletableDeferred<EditPreview?>() }
    /** The newest preview nobody has asked the engine yet. */
    private var next: Question? = null
    private var asking = false

    override suspend fun preview(edit: Edit, storey: String?): EditPreview? = withContext(here) {
        if ((shown.value as? EditorStatus.Ready)?.working != false) return@withContext null
        val mine = Question(edit, storey)
        overtake()
        next = mine
        if (!asking) scope.launch { askPreviews() }
        mine.answer.await()
    }

    private suspend fun askPreviews() {
        if (asking) return
        asking = true
        try {
            while (true) {
                val question = next ?: break
                next = null
                val began = System.nanoTime()
                val fields = listOfNotNull("edit" to json(question.edit), question.storey?.let { "solid" to JsonPrimitive(it) }).toMap()
                val reply = ask("PREVIEW", fields, refused = question.storey != null)
                question.answer.complete(when {
                    reply == null -> null
                    reply.refusal != null -> EditPreview(refusal = reply.refusal)
                    // Thousands of numbers, many times a second: not on the thread that draws.
                    question.storey != null -> withContext(Dispatchers.Default) { read(reply, "preview", EditPreview.serializer()) }
                    else -> read(reply, "preview", EditPreview.serializer())
                })
                // The springs carry the picture from answer to answer: more of them than this only warm the phone (1439).
                delay((LEAST_BETWEEN_MS - (System.nanoTime() - began) / 1_000_000).coerceIn(0, LEAST_BETWEEN_MS))
            }
        } finally {
            asking = false
            overtake()
        }
    }

    private fun overtake() {
        next?.answer?.complete(null)
        next = null
    }

    /**
     * One question to the engine, started again when it is not there; null when there is no answer or, unless [refused]
     * matters, it says no. [again]: an engine that went under the question is asked once more; what has no sheet is
     * passed over for what it stands in, so silence must not be taken for a no.
     */
    private suspend fun ask(op: String, fields: Map<String, JsonElement> = emptyMap(), refused: Boolean = false, again: Boolean = false): EngineReply? {
        if (shown.value is EditorStatus.Opening) shown.first { it !is EditorStatus.Opening }
        val h = house ?: return null
        if (shown.value !is EditorStatus.Ready) return null
        val link = h.link?.takeIf { !it.gone } ?: line.withLock {
            if (house !== h) return null
            reconnect(h)
        } ?: return null
        val reply = try { link.ask(op, patience.askMs, fields) } catch (e: EngineGone) { null }
        if (reply == null && again && house === h) return ask(op, fields, refused)
        return reply?.takeIf { refused || it.refusal == null }
    }

    // -----------------------------------------------------------------------
    // Changes
    // -----------------------------------------------------------------------

    override suspend fun apply(edit: Edit) = change("APPLY", mapOf("edit" to json(edit)))
    override suspend fun undo() = change("UNDO")
    override suspend fun redo() = change("REDO")
    override suspend fun reset() = change("RESET")

    /** In the session's own scope: whoever asked may leave, the house is changed all the same. */
    private suspend fun change(op: String, fields: Map<String, JsonElement> = emptyMap()): EditOutcome {
        val h = withContext(here) { house } ?: return EditOutcome.Failed
        return scope.async {
            if (shown.value is EditorStatus.Opening) shown.first { it !is EditorStatus.Opening }
            line.withLock {
                if (house !== h || shown.value !is EditorStatus.Ready) return@withLock EditOutcome.Failed
                shown.value = EditorStatus.Ready(h.state, working = true)
                overtake()
                var ended: EditorStatus? = null
                try {
                    carryOut(h, op, fields)
                } catch (e: Lost) {
                    ended = EditorStatus.Unavailable(e.problem)
                    EditOutcome.Failed
                } finally {
                    if (house === h) shown.value = ended ?: EditorStatus.Ready(h.state) else letGo(h)
                }
            }
        }.await()
    }

    /** The editor cannot go on. */
    private class Lost(val problem: EditorProblem) : Exception()

    private suspend fun carryOut(h: House, op: String, fields: Map<String, JsonElement>): EditOutcome {
        val before = h.state.revision
        var falls = 0
        var refusal: EditRefusal? = null
        while (true) {
            val reply = try {
                val link = connect(h)
                // The revision is on the disk with the edits. If it has grown, the change was saved before the fall.
                if (falls > 0 && h.state.revision > before) null
                else if (falls == TRIES) return refusal?.let { EditOutcome.Refused(it) } ?: EditOutcome.Failed
                else link.ask(op, patience.changeMs, fields)
            } catch (e: EngineGone) {
                letGo(h)
                if (++falls > TRIES) throw Lost(EditorProblem.STOPPED)
                continue
            } catch (e: NoModel) {
                throw Lost(EditorProblem.NO_MODEL)
            } catch (e: IOException) {
                throw Lost(EditorProblem.STORAGE)
            } catch (e: Unreadable) {
                throw Lost(EditorProblem.STORAGE)
            }
            if (reply != null) {
                reply.refusal?.let {
                    if (it.code != EngineLink.INTERNAL) return EditOutcome.Refused(it)
                    if (withContext(io) { files.isFull() }) throw Lost(EditorProblem.STORAGE)
                    // Something of its own went wrong, perhaps halfway: what it holds is no longer sure, the disk is.
                    refusal = it
                    letGo(h)
                    falls = TRIES
                }
                if (refusal != null) continue
                h.state = stateOf(reply) ?: throw Lost(EditorProblem.STOPPED)
            }
            if (stage.present(h.key, sceneOf(h))) {
                remember(h)
                return EditOutcome.Done(h.state)
            }
            // A house that cannot be shown is not kept: the edit is taken back, and the old one goes on standing.
            if (op == "APPLY") try {
                h.state = stateOf(connect(h).ask("UNDO", patience.changeMs)) ?: throw Lost(EditorProblem.STOPPED)
                remember(h)
                return EditOutcome.Failed
            } catch (e: EngineGone) {
                letGo(h)
            }
            throw Lost(EditorProblem.STOPPED)
        }
    }

    private suspend fun remember(h: House) {
        val delivered = stage.delivered(h.key) ?: return
        val edited = h.state.scene != null
        withContext(io) { try { files.record(h.key, delivered, edited) } catch (e: IOException) { /* the next start replays quietly */ } }
    }

    // -----------------------------------------------------------------------

    private fun sceneOf(h: House): File? = h.state.scene?.let { name -> File(name).takeIf { it.isAbsolute } ?: File(files.dir(h.key), name) }

    private fun json(edit: Edit) = EDIT_JSON.encodeToJsonElement(Edit.serializer(), edit)

    private fun stateOf(reply: EngineReply): EditState? = if (reply.refusal != null) null else read(reply, "state", EditState.serializer())

    private fun <T> read(reply: EngineReply, field: String, kind: KSerializer<T>): T? = try {
        reply.body[field]?.let { EDIT_JSON.decodeFromJsonElement(kind, it) }
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private companion object {
        const val PROTOCOL = 1
        const val LEAST_BETWEEN_MS = 40L
        const val TRIES = 2
    }
}
