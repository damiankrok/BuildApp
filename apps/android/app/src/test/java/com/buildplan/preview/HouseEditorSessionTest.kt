package com.buildplan.preview

import com.buildplan.preview.edit.Delivered
import com.buildplan.preview.edit.Edit
import com.buildplan.preview.edit.EditFiles
import com.buildplan.preview.edit.EditOutcome
import com.buildplan.preview.edit.EditorPatience
import com.buildplan.preview.edit.EditorProblem
import com.buildplan.preview.edit.EditorStatus
import com.buildplan.preview.edit.EngineEvents
import com.buildplan.preview.edit.EngineHouseEditor
import com.buildplan.preview.edit.EngineLauncher
import com.buildplan.preview.edit.EnginePort
import com.buildplan.preview.edit.HouseStage
import com.buildplan.preview.edit.Standing
import com.buildplan.preview.scene.BundleVec3
import com.buildplan.preview.scene.ModelScene
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The editing session against an engine that is played by the test: lines in, lines out, on a thread of its own, with
 * `edits.json` on the disk as the real one keeps it. What it plays is the protocol and nothing of what an edit means.
 */
class HouseEditorSessionTest {
    private val root = File.createTempFile("edits", "").also { it.delete(); it.mkdirs() }
    private val scene = TestScenes.demo

    @After fun clean() { root.deleteRecursively() }

    /** The script: what this run of the test makes of a request before (true: it was dealt with) the plain answer. */
    private var onRequest: (Engine, JsonObject) -> Boolean = { _, _ -> false }
    private val engines = CopyOnWriteArrayList<Engine>()
    private var starts = true

    private inner class Engine(private val events: EngineEvents) : EnginePort {
        val asked = CopyOnWriteArrayList<JsonObject>()
        private val queue = java.util.concurrent.LinkedBlockingQueue<String>()
        @Volatile var over = false
        lateinit var work: File
        var edits = 0
        var undone = 0
        var revision = 0

        init {
            thread(isDaemon = true) {
                if (starts) events.onLine("""{"ready":true,"protocol":1}""")
                while (!over) {
                    val line = queue.take()
                    if (line == "end") break
                    val request = Json.parseToJsonElement(line).jsonObject
                    asked += request
                    if (request.op == "OPEN") work = File(request.getValue("work").jsonPrimitive.content).also { it.mkdirs() }
                    if (!onRequest(this, request)) answer(request)
                }
                events.onGone("over")
            }
        }

        fun answer(request: JsonObject) = when (request.op) {
            "OPEN" -> { log.takeIf { it.isFile }?.readText()?.split(' ')?.let { edits = it[0].toInt(); revision = it[1].toInt(); write() }; state(request) }
            "APPLY" -> { edits++; undone = 0; save(); state(request) }
            "UNDO" -> { edits--; undone++; save(); state(request) }
            "REDO" -> { edits++; undone--; save(); state(request) }
            "RESET" -> { undone = edits; edits = 0; save(); state(request) }
            "INSPECT" -> say(request, """"sheet":{"target":${request["target"]},"kind":"WALL","name":null,"params":[{"key":"length","group":"SIZE","type":"LENGTH","value":4.2,"min":1,"max":9,"step":0.01}],"handles":[],"actions":[{"code":"REMOVE"}],"additions":["WINDOW"]}""")
            "ADDITIONS" -> say(request, """"additions":["WALL","TERRACE"]""")
            "PREVIEW" -> say(request, """"preview":{"lines":[0,0,0,1,1,1],"hidden":[],"values":{},"notices":[]}""")
            else -> error(request.op)
        }

        val log get() = File(work, EditFiles.EDITS)
        fun save() { revision++; write() }
        private fun write() { log.writeText("$edits $revision"); if (edits > 0) File(work, EditFiles.SCENE).writeText("scene of $edits edits") }
        fun state(request: JsonObject) = say(request, """"state":{"revision":$revision,"editCount":$edits,"canUndo":${edits > 0},"canRedo":${undone > 0},"scene":${if (edits > 0) "\"scene.json\"" else "null"},"changed":[],"created":[],"removed":[],"notices":[],"select":null}""")
        fun say(request: JsonObject, body: String) = events.onLine("""{"id":${request.getValue("id")},"ok":true,$body}""")
        fun refuse(request: JsonObject, code: String) = events.onLine("""{"id":${request.getValue("id")},"ok":false,"refusal":{"code":"$code","limit":2.5}}""")
        fun die() { over = true; events.onGone("crash") }

        override fun send(line: String) { queue.put(line) }
        override fun end() { over = true; queue.put("end") }
    }

    private val JsonObject.op get() = getValue("op").jsonPrimitive.content

    private class Stage(private val delivered: Delivered) : HouseStage {
        val shown = ArrayList<String?>()
        var edited = false
        var refuses = false
        override fun delivered(key: String) = delivered
        override fun standsEdited(key: String) = edited
        override suspend fun present(key: String, scene: File?): Boolean {
            delay(5)
            if (refuses) return false
            shown += scene?.readText()
            edited = scene != null
            return true
        }
    }

    private val patience = EditorPatience(startMs = 2_000, openMs = 2_000, changeMs = 700, askMs = 700, keepMs = 60)
    private val files = EditFiles(root) { """{"model":true}""".byteInputStream() }

    private class Run(val editor: EngineHouseEditor, val stage: Stage, val scope: CoroutineScope)

    private fun run(files: EditFiles = this.files, launcher: EngineLauncher? = EngineLauncher { Engine(it).also(engines::add) }, stage: Stage = Stage(Delivered.of(scene)), test: suspend Run.() -> Unit) = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val editor = EngineHouseEditor(scope, launcher, files, stage, patience)
        try { withTimeout(20_000) { Run(editor, stage, scope).test() } } finally { editor.end(); scope.cancel() }
        assertTrue("no engine outlives its session", engines.all { it.over })
    }

    private suspend fun Run.ready(house: ModelScene = scene): EditorStatus {
        editor.open(house)
        return editor.status.first { it !is EditorStatus.Opening }
    }

    private fun wall(length: Double) = Edit.set("wall-1", mapOf("length" to JsonPrimitive(length)))
    private val asked get() = engines.flatMap { e -> e.asked.map { it.op } }

    @Test fun `opens once, answers questions and closes`() = run {
        assertTrue(ready() is EditorStatus.Ready)
        editor.open(scene)
        assertEquals(listOf("OPEN"), asked)
        assertEquals(4.2, editor.inspect("wall-1")!!.params.single().value!!.content.toDouble(), 0.0)
        assertEquals(listOf("WALL", "TERRACE"), editor.additions())
        assertEquals(6, editor.preview(wall(5.0))!!.lines.size)
        assertTrue("nothing was edited, nothing is swapped", stage.shown.isEmpty())
        editor.close()
        assertEquals(EditorStatus.Closed, editor.status.value)
        while (!engines.single().over) delay(5)
        assertNull(editor.inspect("wall-1"))
        assertEquals(EditOutcome.Failed, editor.apply(wall(5.0)))
    }

    /** 1433: what has no sheet is passed over for what it stands in; an engine gone under the question had put the storey in hand. */
    @Test fun `an engine that dies under a question is asked again, and only once more`() = run {
        ready()
        onRequest = { engine, request -> (request.op == "INSPECT" && engines.size == 1).also { if (it) engine.die() } }
        assertEquals("leg-1", editor.inspect("leg-1")?.target)
        assertEquals(2, engines.size)
        onRequest = { engine, request -> (request.op == "INSPECT").also { if (it) engine.die() } }
        assertNull(editor.inspect("leg-1"))
        assertEquals(3, engines.size)
    }

    @Test fun `every coordinate is written, also the zeros`() = run {
        ready()
        editor.apply(Edit.add("WINDOW", BundleVec3(0.0, 1.5, 0.0), host = "wall-1", values = mapOf("colour" to kotlinx.serialization.json.JsonNull)))
        val edit = engines.single().asked.last().getValue("edit").jsonObject
        assertEquals("ADD", edit.getValue("type").jsonPrimitive.content)
        assertEquals(setOf("x", "y", "z"), edit.getValue("at").jsonObject.keys)
        assertFalse("a field that is not there is not null", "target" in edit)
        assertNull("a value that is null is", edit.getValue("values").jsonObject.getValue("colour").jsonPrimitive.contentOrNull)
    }

    @Test fun `changes go one at a time in their order and each waits for its house`() = run {
        ready()
        val busy = ArrayList<Boolean>()
        val watching = scope.launch { editor.status.collect { busy += (it as? EditorStatus.Ready)?.working == true } }
        val outcomes = listOf(
            scope.async { editor.apply(wall(1.0)) }, scope.async { editor.apply(wall(2.0)) },
            scope.async { editor.undo() }, scope.async { editor.redo() }, scope.async { editor.reset() }, scope.async { editor.undo() },
        ).awaitAll()
        // the fake's undo after a reset only takes one step; what matters here is the order
        assertEquals(listOf("OPEN", "APPLY", "APPLY", "UNDO", "REDO", "RESET", "UNDO"), asked)
        assertEquals(listOf("scene of 1 edits", "scene of 2 edits", "scene of 1 edits", "scene of 2 edits", null), stage.shown.take(5))
        assertEquals(listOf(1, 2, 1, 2, 0), outcomes.take(5).map { (it as EditOutcome.Done).state.editCount })
        watching.cancel()
        assertTrue(true in busy)
        assertFalse((editor.status.value as EditorStatus.Ready).working)
    }

    @Test fun `of the previews only the newest waits`() = run {
        ready()
        val gate = java.util.concurrent.Semaphore(0)
        onRequest = { _, r -> if (r.op == "PREVIEW") gate.acquire(); false }
        val answers = (1..6).map { n -> scope.async { editor.preview(wall(n.toDouble())) }.also { delay(5) } }
        gate.release(10)
        val got = answers.awaitAll()
        assertNotNull("the one under way is answered", got.first())
        assertEquals("overtaken", listOf(null, null, null, null), got.subList(1, 5))
        assertNotNull(got.last())
        val sent = engines.single().asked.filter { it.op == "PREVIEW" }.map { it.getValue("edit").jsonObject.getValue("values").jsonObject.getValue("length").jsonPrimitive.content.toDouble() }
        assertEquals(listOf(1.0, 6.0), sent)
    }

    @Test fun `a refusal changes nothing and says why`() = run {
        ready()
        onRequest = { e, r -> if (r.op == "APPLY") { e.refuse(r, "OUT_OF_RANGE"); true } else false }
        val no = editor.apply(wall(99.0)) as EditOutcome.Refused
        assertEquals("OUT_OF_RANGE", no.refusal.code)
        assertEquals(2.5, no.refusal.limit!!, 0.0)
        assertTrue(stage.shown.isEmpty())
        assertEquals(0, (editor.status.value as EditorStatus.Ready).state.editCount)
    }

    @Test fun `an engine that trips over an edit is replaced and the owner is told`() = run {
        ready()
        editor.apply(wall(1.0))
        onRequest = { e, r -> if (r.op == "APPLY") { e.edits = 40; e.refuse(r, "INTERNAL"); true } else false }
        assertEquals("INTERNAL", (editor.apply(wall(2.0)) as EditOutcome.Refused).refusal.code)
        assertEquals("what the first one held in its hands is not trusted", 2, engines.size)
        assertEquals(1, (editor.status.value as EditorStatus.Ready).state.editCount)
    }

    @Test fun `an engine that dies before it saved an edit does it again after its restart`() = run {
        ready()
        editor.apply(wall(1.0))
        var fell = false
        onRequest = { e, r -> if (r.op == "APPLY" && !fell) { fell = true; e.die(); true } else false }
        val done = editor.apply(wall(2.0)) as EditOutcome.Done
        assertEquals(2, done.state.editCount)
        assertEquals(2, engines.size)
        assertEquals(listOf("OPEN", "APPLY"), engines[1].asked.map { it.op })
        assertEquals("2 2", engines[1].log.readText())
    }

    @Test fun `an engine that dies after it saved an edit is not asked for it twice`() = run {
        ready()
        onRequest = { e, r -> if (r.op == "APPLY") { e.edits++; e.save(); e.die(); true } else false }
        val done = editor.apply(wall(2.0)) as EditOutcome.Done
        assertEquals(1, done.state.editCount)
        assertEquals(listOf("OPEN"), engines[1].asked.map { it.op })
        assertEquals(listOf<String?>("scene of 1 edits"), stage.shown)
    }

    @Test fun `an edit that kills the engine twice is given up and the house stays editable`() = run {
        ready()
        editor.apply(wall(1.0))
        onRequest = { e, r -> if (r.op == "APPLY") { e.die(); true } else false }
        assertEquals(EditOutcome.Failed, editor.apply(wall(2.0)))
        assertEquals("the first one, its restart, and the one after the second fall", 3, engines.size)
        assertEquals(1, (editor.status.value as EditorStatus.Ready).state.editCount)
        onRequest = { _, _ -> false }
        assertEquals(2, (editor.apply(wall(3.0)) as EditOutcome.Done).state.editCount)
    }

    @Test fun `an engine that never comes back stops the editor`() = run {
        ready()
        starts = false
        onRequest = { e, _ -> e.die(); true }
        assertEquals(EditOutcome.Failed, editor.apply(wall(2.0)))
        assertEquals(EditorStatus.Unavailable(EditorProblem.STOPPED), editor.status.value)
        starts = true
        onRequest = { _, _ -> false }
        assertTrue("asked again, it tries again", ready() is EditorStatus.Ready)
    }

    @Test fun `a silent engine is as good as dead`() = run {
        ready()
        var silent = true
        onRequest = { _, r -> (r.op == "APPLY" && silent).also { if (it) silent = false } }
        assertEquals(1, (editor.apply(wall(2.0)) as EditOutcome.Done).state.editCount)
        assertEquals(2, engines.size)
        assertTrue(engines[0].over)
    }

    @Test fun `a house that cannot be shown is taken back`() = run {
        ready()
        editor.apply(wall(1.0))
        stage.refuses = true
        assertEquals(EditOutcome.Failed, editor.apply(wall(2.0)))
        assertEquals("UNDO", asked.last())
        assertEquals(1, (editor.status.value as EditorStatus.Ready).state.editCount)
        assertEquals(listOf<String?>("scene of 1 edits"), stage.shown)
    }

    @Test fun `out of sight the engine is let go and comes back by itself`() = run {
        ready()
        editor.apply(wall(1.0))
        editor.hide()
        withTimeout(2_000) { while (!engines[0].over) delay(5) }
        assertTrue("to the screen nothing has happened", editor.status.value is EditorStatus.Ready)
        assertNotNull(editor.inspect("wall-1"))
        assertEquals(2, engines.size)
        editor.hide()
        editor.show()
        delay(patience.keepMs * 2)
        assertFalse("back in time: it is kept", engines[1].over)
        editor.rest()
        withTimeout(2_000) { while (!engines[1].over) delay(5) }
        assertEquals(2, (editor.apply(wall(2.0)) as EditOutcome.Done).state.editCount)
    }

    @Test fun `whoever asked may leave, the change is finished`() = run {
        ready()
        val asking = scope.launch { editor.apply(wall(1.0)) }
        delay(1)
        asking.cancel()
        withTimeout(2_000) { while (stage.shown.isEmpty()) delay(5) }
        withTimeoutOrNull(500) { editor.status.first { (it as? EditorStatus.Ready)?.working == false } }
        assertEquals(1, (editor.status.value as EditorStatus.Ready).state.editCount)
    }

    @Test fun `closing in the middle of a change lets it finish first`() = run {
        ready()
        onRequest = { _, r -> if (r.op == "APPLY") Thread.sleep(60); false }
        val change = scope.async { editor.apply(wall(1.0)) }
        delay(20)
        editor.close()
        assertTrue(change.await() is EditOutcome.Done)
        withTimeout(2_000) { while (!engines[0].over) delay(5) }
        assertTrue(files.standing(scene.key, Delivered.of(scene).contentHash) is Standing.Edited)
        assertEquals(EditorStatus.Closed, editor.status.value)
    }

    @Test fun `a phone without the engine, a house without its model, a full disk`() {
        run(launcher = null) { assertEquals(EditorStatus.Unavailable(EditorProblem.NO_ENGINE), ready()) }
        run(files = EditFiles(File(root, "none")) { null }) { assertEquals(EditorStatus.Unavailable(EditorProblem.NO_MODEL), ready()) }
        run(files = EditFiles(File(root, "full")) { throw IOException("no space left") }) { assertEquals(EditorStatus.Unavailable(EditorProblem.STORAGE), ready()) }
        // edits that cannot be read stay where they are, and nobody edits over them
        onRequest = { e, r -> e.refuse(r, "INVALID_MODEL"); true }
        run { assertEquals(EditorStatus.Unavailable(EditorProblem.STORAGE), ready()) }
    }

    @Test fun `an edited house is known at the next start without the engine`() {
        val delivered = Delivered.of(scene)
        assertEquals(Standing.AsDelivered, files.standing(scene.key, delivered.contentHash))
        run { ready(); editor.apply(wall(1.0)) }
        val found = files.standing(scene.key, delivered.contentHash) as Standing.Edited
        assertEquals("scene of 1 edits", found.scene.readText())
        assertEquals(delivered.site, found.delivered.site)
        assertEquals(delivered.modelId, found.delivered.modelId)
        // delivered anew: the edits are the engine's to put back
        assertEquals(Standing.Stale, files.standing(scene.key, "another"))
        // an edit the note does not know of (the app died in between)
        File(files.dir(scene.key), EditFiles.EDITS).writeText("2 2")
        assertEquals(Standing.Stale, files.standing(scene.key, delivered.contentHash))
        run(stage = Stage(delivered)) {
            editor.replay(scene)
            withTimeout(3_000) { while (stage.shown.isEmpty() || engines.any { !it.over }) delay(5) }
            assertEquals("quietly", EditorStatus.Closed, editor.status.value)
            assertEquals(listOf<String?>("scene of 2 edits"), stage.shown)
        }
        assertTrue(files.standing(scene.key, delivered.contentHash) is Standing.Edited)
        // everything taken back
        run(stage = Stage(delivered).also { it.edited = true }) { ready(); editor.reset() }
        assertEquals(Standing.AsDelivered, files.standing(scene.key, delivered.contentHash))
        files.delete(scene.key)
        assertFalse(files.dir(scene.key).exists())
    }

    @Test fun `a replay that fails leaves the house as delivered and keeps the edits`() {
        run { ready(); editor.apply(wall(1.0)) }
        engines.clear()
        onRequest = { e, _ -> e.die(); true }
        run {
            editor.replay(scene)
            withTimeout(3_000) { while (engines.size < 2 || engines.any { !it.over }) delay(5) }
            delay(30)
            assertTrue(stage.shown.isEmpty())
            assertEquals(EditorStatus.Closed, editor.status.value)
        }
        assertEquals("1 1", File(files.dir(scene.key), EditFiles.EDITS).readText())
    }

    @Test fun `a key never leaves its folder`() {
        for (key in listOf("../../etc", "", "a/b", ".hidden", "x".repeat(300))) {
            assertEquals(root.canonicalFile, files.dir(key).canonicalFile.parentFile)
        }
        assertEquals("house-v1", EditFiles.folderOf("house-v1"))
    }
}
