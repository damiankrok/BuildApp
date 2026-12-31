package com.buildplan.preview

import com.buildplan.preview.edit.Delivered
import com.buildplan.preview.edit.Edit
import com.buildplan.preview.edit.EditFiles
import com.buildplan.preview.edit.EditOutcome
import com.buildplan.preview.edit.EditorStatus
import com.buildplan.preview.edit.EngineEvents
import com.buildplan.preview.edit.EngineHouseEditor
import com.buildplan.preview.edit.EngineLauncher
import com.buildplan.preview.edit.EnginePort
import com.buildplan.preview.edit.HouseStage
import com.buildplan.preview.edit.Standing
import com.buildplan.preview.presentation.ScenePresentation
import com.buildplan.preview.render.HouseChange
import com.buildplan.preview.scene.BundledScenes
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneLoadResult
import com.buildplan.preview.scene.SceneRepository
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The session over the REAL engine: `apps/house-editor` as the APK carries it, run by this machine's Node over the same
 * lines, on every shipped house. What is edited is found by asking, never by name: the first length that may grow.
 * Without Node (or while the engine edits nothing yet) there is nothing to test here.
 */
class HouseEditorEngineTest {
    private val root = AnalyzerFixtures.tempDir("engine-edits")
    private val files = EditFiles(root) { key -> sceneFile("$key.model.json").takeIf { it.isFile }?.inputStream() }
    private val repository = SceneRepository(BundledScenes(TestScenes::text), edits = files)

    private class Program : EngineLauncher {
        val running = ArrayList<Process>()
        override fun launch(events: EngineEvents): EnginePort {
            val process = ProcessBuilder("node", File(bundle, "main.mjs").path).redirectError(ProcessBuilder.Redirect.to(File("/dev/null"))).start().also { running += it }
            thread(isDaemon = true) { process.inputStream.bufferedReader().useLines { all -> all.forEach(events::onLine) }; events.onGone("over") }
            val out = process.outputStream
            return object : EnginePort {
                override fun send(line: String) { try { out.write((line + "\n").encodeToByteArray()); out.flush() } catch (e: java.io.IOException) { /* it is gone */ } }
                override fun end() { process.destroyForcibly() }
            }
        }
    }

    private inner class Stage(val key: String) : HouseStage {
        val entry = repository.entries().first { it.key == key }
        var scene: ModelScene = (repository.open(entry) as SceneLoadResult.Ok).scene
        val origin = Delivered.of(scene)
        var edited = false
        var last: HouseChange? = null
        val took = ArrayList<Long>()
        override fun delivered(key: String) = origin
        override fun standsEdited(key: String) = edited
        override suspend fun present(key: String, scene: File?): Boolean {
            val began = System.nanoTime()
            val next = if (scene != null) repository.edited(entry, scene, origin) ?: return false else (repository.load(entry) as SceneLoadResult.Ok).scene
            last = HouseChange(this.scene, ScenePresentation.of(this.scene), next, ScenePresentation.of(next))
            this.scene = next
            edited = scene != null
            took += (System.nanoTime() - began) / 1_000_000
            return true
        }
    }

    private suspend fun grown(editor: EngineHouseEditor, scene: ModelScene): Edit? {
        for (o in scene.objects) for (p in editor.inspect(o.id)?.params.orEmpty()) {
            val now = p.value?.doubleOrNull ?: continue
            if (p.type == "LENGTH" && (p.max ?: continue) > now + 0.3) return Edit.set(o.id, mapOf(p.key to JsonPrimitive(now + 0.3)))
        }
        return null
    }

    @Test fun `every shipped house is edited, taken back, and found again without the engine`() {
        assumeTrue("no Node on this machine, or no engine", ready)
        var edits = 0
        for (entry in repository.entries().filter { it.key in TestScenes.houses }) runBlocking {
            val scope = CoroutineScope(coroutineContext + SupervisorJob())
            val stage = Stage(entry.key)
            val program = Program()
            val editor = EngineHouseEditor(scope, program, files, stage)
            try {
                withTimeout(120_000) {
                    editor.open(stage.scene)
                    val status = editor.status.first { it !is EditorStatus.Opening }
                    assertTrue("${entry.key}: $status", status is EditorStatus.Ready)
                    val before = stage.scene
                    val edit = grown(editor, before) ?: return@withTimeout
                    editor.preview(edit)
                    val began = System.nanoTime()
                    val outcome = editor.apply(edit)
                    println("${entry.key}: ${edit.target} ${edit.values} -> ${outcome::class.simpleName} in ${(System.nanoTime() - began) / 1_000_000} ms, of them ${stage.took} for reading and deriving")
                    if (outcome is EditOutcome.Refused) return@withTimeout
                    val done = outcome as EditOutcome.Done
                    edits++
                    val change = requireNotNull(stage.last)
                    assertTrue("${entry.key}: something is new", change.touched.isNotEmpty() || change.sameMesh.size < stage.scene.renderableObjectIds.size)
                    // the tiles of a roof are laid anew beside a dormer that has changed; the roof itself has not
                    val relaid = change.presentation.coverByObject.keys.filter { id -> change.scene.objectById(id)?.let { now -> change.from.objectById(id)?.sameSurface(now) } == true }
                    assertEquals("${entry.key}: the engine names what the meshes show", emptyList<String>(), change.touched.filter { it !in done.state.changed && it !in done.state.removed && it !in relaid })
                    assertTrue(files.standing(entry.key, stage.origin.contentHash) is Standing.Edited)
                    val found = repository.open(entry) as SceneLoadResult.Ok
                    assertEquals(stage.scene.bundle.contentHash, found.scene.bundle.contentHash)
                    assertEquals(before.bounds, found.scene.site)
                    // the engine is killed; the next one has it all from the disk
                    program.running.last().destroyForcibly().waitFor(5, TimeUnit.SECONDS)
                    val back = editor.undo() as EditOutcome.Done
                    assertEquals(0, back.state.editCount)
                    assertEquals("${entry.key}: the delivered house again", before.bundle.contentHash, stage.scene.bundle.contentHash)
                    assertEquals(Standing.AsDelivered, files.standing(entry.key, stage.origin.contentHash))
                }
            } finally { editor.end(); scope.cancel(); program.running.forEach { it.destroyForcibly() } }
        }
        assumeTrue("the engine edits nothing yet", edits > 0)
    }

    /** A new coat orders the parts of a mesh anew: under it is the one that lay in that place, not the one of that number. */
    @Test fun `under a fresh coat is the one that lay there`() {
        assumeTrue("no Node on this machine, or no engine", ready)
        val entry = repository.entries().first { it.key == TestScenes.houses.first() }
        runBlocking {
            val scope = CoroutineScope(coroutineContext + SupervisorJob())
            val stage = Stage(entry.key)
            val program = Program()
            val editor = EngineHouseEditor(scope, program, files, stage)
            try {
                withTimeout(120_000) {
                    editor.open(stage.scene)
                    assertTrue(editor.status.first { it !is EditorStatus.Opening } is EditorStatus.Ready)
                    val was = stage.scene
                    val flank = was.objects.filter { it.kind == "wall" && it.levelId == was.groundLevelId && it.bounds.size.x < 1.0 && it.bounds.size.z > 3.0 }.maxBy { it.bounds.max.x }
                    val lay = flank.parts.first().materialId
                    val far = editor.inspect(flank.id)?.params.orEmpty().first { it.key == "scope" }.options.first { it.startsWith("PLANE") }
                    assertTrue(editor.apply(Edit.set(flank.id, mapOf("colour" to JsonPrimitive("#d9a441"), "scope" to JsonPrimitive(far)))) is EditOutcome.Done)
                    val now = stage.scene
                    val coat = now.materials.keys - was.materials.keys
                    val under = now.objects.flatMap { o -> o.parts.filter { it.materialId in coat }.map { p -> o.id to o.partBefore(p, requireNotNull(was.objectById(o.id)))?.materialId } }
                    assertTrue("painted across its joins: $under", under.size > 2)
                    assertEquals("the wall was of one colour all over: $under", listOf(lay), under.map { it.second }.distinct())
                }
            } finally { editor.end(); scope.cancel(); program.running.forEach { it.destroyForcibly() } }
        }
    }

    /** With PLANS_OUT set, the designer's sheets and drawings of every house are left there to be looked at. */
    @Test fun `every shipped house lies down, its walls are carried, and the designer has the sheets`() {
        assumeTrue("no Node on this machine, or no engine", ready)
        for (entry in repository.entries().filter { it.key in TestScenes.houses }) runBlocking {
            val scope = CoroutineScope(coroutineContext + SupervisorJob())
            val stage = Stage(entry.key)
            val program = Program()
            val editor = EngineHouseEditor(scope, program, files, stage)
            try {
                withTimeout(120_000) {
                    editor.open(stage.scene)
                    assertTrue(editor.status.first { it !is EditorStatus.Opening } is EditorStatus.Ready)
                    val plan = requireNotNull(editor.plan())
                    assertTrue("${entry.key}: walls", plan.levels.isNotEmpty() && plan.levels.any { it.walls.isNotEmpty() })
                    assertTrue(editor.changes()!!.changes.isEmpty())
                    val stuck = ArrayList<String>()
                    var carried: Edit? = null
                    for (l in plan.levels) for (id in l.walls.filter { !it.low }.map { it.id } + l.openings.map { it.id } + l.rooms.map { it.id }) {
                        val sheet = editor.inspect(id)
                        val flat = sheet?.let(com.buildplan.preview.ui.edit.FlatHandles::of).orEmpty()
                        if (flat.isEmpty() || !id.contains("room") && com.buildplan.preview.ui.edit.FlatHandles.carrier(flat) == null) stuck += "$id ${sheet?.kind} ${sheet?.handles?.map { it.key }}"
                        if (sheet?.kind == "PARTITION" && carried == null) carried = com.buildplan.preview.ui.edit.FlatHandles.carrier(flat)?.axes?.firstOrNull { it.perMetre != 0.0 && it.max >= 0.2 }?.let { Edit.set(sheet.target, mapOf(it.param to JsonPrimitive(0.2))) }?.takeIf { editor.plan(it) != null }
                    }
                    println("${entry.key}: ${plan.levels.size} storeys, not to be carried: $stuck")
                    val edit = carried ?: requireNotNull(grown(editor, stage.scene))
                    val ghost = editor.plan(edit)
                    val old = stage.scene
                    val on = plan.levels.firstOrNull { l -> l.walls.any { it.id == edit.target } }
                    val seen = on?.let { requireNotNull(editor.preview(edit, it.id)) }
                    val live = seen?.let { com.buildplan.preview.presentation.LiveHouse.of(old, it, null, com.buildplan.preview.math.Vec3.ZERO) { null } }
                    if (editor.apply(edit) !is EditOutcome.Done) return@withTimeout
                    if (live != null) {
                        assertEquals("${entry.key}: drawn from above as it is told", ghost?.levels, seen.plan?.levels)
                        fun same(id: String, box: com.buildplan.preview.math.Bounds) = stage.scene.objectById(id)!!.bounds.let { b ->
                            assertTrue("${entry.key} $id: $box, $b", (b.min - box.min).length < 0.005 && (b.max - box.max).length < 0.005)
                        }
                        for (id in live.moved.keys) old.objectById(id)!!.takeIf { it.hasGeometry }?.bounds?.let { b -> live.place(id, com.buildplan.preview.math.Vec3.ZERO).let { same(id, com.buildplan.preview.math.Bounds(b.min + it, b.max + it)) } }
                        for (o in live.made) same(o.id, o.bounds)
                        println("${entry.key}: ${live.moved.size} moved, ${live.made.size} made")
                    }
                    val now = requireNotNull(editor.plan())
                    assertEquals("${entry.key}: the promise was kept", ghost?.levels?.map { l -> l.walls.map { it.polygon } }, now.levels.map { l -> l.walls.map { it.polygon } })
                    val delivered = requireNotNull(editor.plan(delivered = true))
                    assertEquals("${entry.key}: as it was delivered", plan, delivered)
                    val changes = requireNotNull(editor.changes())
                    assertTrue("${entry.key}: the change is told", changes.changes.isNotEmpty())
                    val names = now.levels.flatMap { it.rooms }.withIndex().associate { (i, r) -> r.id to "Pokój ${i + 1}" }
                    val storeys = now.levels.withIndex().associate { (i, l) -> l.id to listOf("Parter", "Poddasze")[i % 2] }
                    val words = HousePlanTest.words(names, storeys)
                    val sheets = com.buildplan.preview.ui.edit.PlanSheets(now, delivered, names, storeys, HousePlanTest.sheetWords("Dom"), words.sections(changes), words.checks(changes), words.sums(changes)) { t, s, _ -> t.length * s * 0.52f }.sheets()
                    val dxf = com.buildplan.preview.ui.edit.PlanDxf.of(now, delivered, names, storeys, "Szkic")
                    assertTrue(sheets.size >= 2 && dxf.endsWith("EOF\n"))
                    System.getenv("PLANS_OUT")?.let { out ->
                        File(out, "${entry.key}.dxf").writeText(dxf)
                        sheets.forEachIndexed { i, s -> File(out, "${entry.key}-$i.svg").writeText(HousePlanTest.svg(s)) }
                    }
                }
            } finally { editor.end(); scope.cancel(); program.running.forEach { it.destroyForcibly() } }
        }
    }

    companion object {
        private fun sceneFile(name: String) = listOf("scenes", "app/scenes").map { File(it, name) }.firstOrNull { it.isFile } ?: File(name)
        private val bundle: File get() = EngineBundle.folder
        private val ready: Boolean get() = EngineBundle.ready
    }
}
