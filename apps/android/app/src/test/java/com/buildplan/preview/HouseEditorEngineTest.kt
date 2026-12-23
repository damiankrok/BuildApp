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
import org.junit.AfterClass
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
        for (entry in repository.entries().filter { it.showcase }) runBlocking {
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
                    assertTrue("${entry.key}: the engine names what the meshes show", change.touched.all { it in done.state.changed || it in done.state.removed })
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

    companion object {
        private fun sceneFile(name: String) = listOf("scenes", "app/scenes").map { File(it, name) }.firstOrNull { it.isFile } ?: File(name)
        private val made = System.getenv("HOUSE_EDITOR_BUNDLE") == null
        private val bundle: File = System.getenv("HOUSE_EDITOR_BUNDLE")?.let(::File) ?: File.createTempFile("house-editor", "").also { it.delete() }
        private val ready: Boolean by lazy {
            if (File(bundle, "main.mjs").isFile) return@lazy true
            val script = listOf("../../house-editor/build.mjs", "../house-editor/build.mjs").map(::File).firstOrNull { it.isFile } ?: return@lazy false
            try {
                ProcessBuilder("node", script.path, "--out", bundle.path).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.to(File("/dev/null"))).start().waitFor(60, TimeUnit.SECONDS) &&
                    File(bundle, "main.mjs").isFile
            } catch (e: java.io.IOException) { false }
        }
        @JvmStatic @AfterClass fun clean() { if (made) bundle.deleteRecursively() }
    }
}
