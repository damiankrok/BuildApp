package com.buildplan.preview

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.buildplan.preview.edit.Delivered
import com.buildplan.preview.edit.EditFiles
import com.buildplan.preview.edit.EditorStatus
import com.buildplan.preview.edit.EngineHouseEditor
import com.buildplan.preview.edit.HouseStage
import com.buildplan.preview.edit.NodeEngine
import com.buildplan.preview.edit.SketchEngineService
import com.buildplan.preview.render.RenderDiagnostics
import com.buildplan.preview.scene.SceneLoadResult
import com.buildplan.preview.scene.SceneRepository
import com.buildplan.preview.sketch.SketchAnswer
import com.buildplan.preview.sketch.SketchBuilder
import com.buildplan.preview.sketch.SketchDraft
import com.buildplan.preview.sketch.SketchLevel
import com.buildplan.preview.sketch.SketchPoint
import com.buildplan.preview.sketch.SketchRoof
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A house out of a drawing, built by the engine of a real phone: alone, twice in a row, and while another house is being edited. */
@RunWith(AndroidJUnit4::class)
class SketchDeviceTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val outline = listOf(0.0 to 0.0, 14.0 to 0.0, 11.8 to 9.2, 6.6 to 5.5, 8.2 to 12.8, 0.0 to 13.0).map { SketchPoint(it.first, it.second) }
    private val draft = SketchDraft(id = "szkic-device", levels = listOf(SketchLevel(outline)), roof = SketchRoof.HIP)
    private val work = File(app.filesDir, "device-test-sketch")

    private suspend fun build(what: String): SketchAnswer<*> {
        val began = System.nanoTime()
        return SketchBuilder(NodeEngine.of(app, SketchEngineService::class.java), work).build(draft, "Szkic").also {
            android.util.Log.i(RenderDiagnostics.TAG, "sketch $what: ${it::class.simpleName} ${(it as? SketchAnswer.No)?.code.orEmpty()} in ${(System.nanoTime() - began) / 1_000_000} ms")
        }
    }

    @Test fun anIrregularHouseIsBuiltTwiceInARow() = runBlocking {
        assertTrue(build("first") is SketchAnswer.Done)
        assertTrue(build("second") is SketchAnswer.Done)
    }

    @Test fun aSketchAndTheOpenHouseDoNotGetInEachOthersWay() = runBlocking {
        val repository = SceneRepository(app.assets)
        val scene = (repository.load(repository.entries().first { it.showcase }) as SceneLoadResult.Ok).scene
        val root = File(app.filesDir, "device-test-edits-2").also { it.deleteRecursively() }
        val stage = object : HouseStage {
            override fun delivered(key: String) = Delivered.of(scene)
            override fun standsEdited(key: String) = false
            override suspend fun present(key: String, scene: File?) = true
        }
        val editor = EngineHouseEditor(CoroutineScope(Dispatchers.Main + SupervisorJob()), NodeEngine.of(app), EditFiles(root) { app.assets.open("scenes/$it.model.json") }, stage)
        try {
            withContext(Dispatchers.Main) { editor.open(scene) }
            val status = withTimeout(300_000) { editor.status.first { it !is EditorStatus.Opening } }
            android.util.Log.i(RenderDiagnostics.TAG, "the editor before the sketch: $status")
            assertTrue("$status", status is EditorStatus.Ready)
            val built = build("beside the open house")
            assertTrue(built is SketchAnswer.Done)
            assertTrue(editor.additions().isNotEmpty())
        } finally {
            withContext(Dispatchers.Main) { editor.end() }
            root.deleteRecursively()
        }
    }
}
