package com.buildplan.preview

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.buildplan.preview.edit.Delivered
import com.buildplan.preview.edit.EditFiles
import com.buildplan.preview.edit.EditorPatience
import com.buildplan.preview.edit.EditorStatus
import com.buildplan.preview.edit.EngineHouseEditor
import com.buildplan.preview.edit.HouseStage
import com.buildplan.preview.edit.NodeEngine
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.presentation.ScenePresentation
import com.buildplan.preview.render.FilamentModelRenderer
import com.buildplan.preview.render.HouseChange
import com.buildplan.preview.render.RenderDiagnostics
import com.buildplan.preview.render.RenderSurfaceKind
import com.buildplan.preview.scene.BundleScene
import com.buildplan.preview.scene.BundleStats
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneBundle
import com.buildplan.preview.scene.SceneLoadResult
import com.buildplan.preview.scene.SceneRepository
import com.buildplan.preview.scene.ViewerState
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** What of the house editor only a device can say: the engine in its own process, and one house taking another's place in Filament. */
@RunWith(AndroidJUnit4::class)
class HouseEditorDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val repository = SceneRepository(app.assets)
    private val house = repository.entries().first { it.showcase }
    private val scene by lazy { (repository.load(house) as SceneLoadResult.Ok).scene }

    @Test fun theEngineRunsInItsOwnProcessAndComesBack() = runBlocking {
        val launcher = NodeEngine.of(app)
        assumeNotNull(launcher)
        val root = File(app.filesDir, "device-test-edits").also { it.deleteRecursively() }
        val files = EditFiles(root) { app.assets.open("scenes/$it.model.json") }
        val stage = object : HouseStage {
            override fun delivered(key: String) = Delivered.of(scene)
            override fun standsEdited(key: String) = false
            override suspend fun present(key: String, scene: File?) = true
        }
        val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val editor = EngineHouseEditor(scope, launcher, files, stage, EditorPatience(keepMs = 200))
        try {
            val began = System.nanoTime()
            withContext(Dispatchers.Main) { editor.open(scene) }
            val status = withTimeout(300_000) { editor.status.first { it !is EditorStatus.Opening } }
            android.util.Log.i(RenderDiagnostics.TAG, "the editor opened in ${(System.nanoTime() - began) / 1_000_000} ms: $status")
            assertTrue("$status", status is EditorStatus.Ready)
            editor.additions()
            // out of sight long enough: the process is let go, and the next question starts another
            withContext(Dispatchers.Main) { editor.hide() }
            withTimeout(60_000) { while (processes() > 0) delay(100) }
            assertEquals(0, processes())
            withContext(Dispatchers.Main) { editor.show() }
            withTimeout(300_000) { while (processes() == 0) delay(50) }
            assertTrue("the second engine answers", withTimeout(300_000) { editor.additions() }.isNotEmpty())
            assertTrue(editor.status.value is EditorStatus.Ready)
        } finally {
            // as the app is torn down: whatever is still starting goes with its scope
            withContext(Dispatchers.Main) { editor.end(); scope.cancel() }
            withTimeout(60_000) { while (processes() > 0) delay(50) }
            root.deleteRecursively()
        }
    }

    private fun processes(): Int = app.getSystemService(android.app.ActivityManager::class.java).runningAppProcesses.orEmpty().count { it.processName.endsWith(":editor") }

    /** Forward and back, thirty times, in a look with everything in it: Filament stops the app when a picture or a buffer still in use is destroyed. */
    @Test fun oneHouseTakesAnothersPlaceInFilament() = instrumentation.runOnMainSync {
        val other = without(scene) { it.kind == "window" }
        val versions = listOf(scene, other).associateWith { ScenePresentation.of(it) }
        val diagnostics = RenderDiagnostics(RenderSurfaceKind.DEFAULT)
        val renderer = FilamentModelRenderer(app.assets, diagnostics)
        try {
            var now = scene
            renderer.setModel(now, versions.getValue(now))
            for (mode in listOf(PresentationMode.CINEMATIC, PresentationMode.MODEL)) repeat(15) {
                val state = ViewerState(presentation = mode)
                renderer.setLandscape(versions.getValue(now).garden, com.buildplan.preview.presentation.LampTint.AMBER)
                renderer.setState(state)
                renderer.setScenery(true, 0L, it * 16L, instant = true)
                val next = if (now === scene) other else scene
                val change = HouseChange(now, versions.getValue(now), next, versions.getValue(next))
                assertTrue(change.sameMesh.isNotEmpty())
                var frames = 1
                while (!renderer.prepareNext(change, 4_000_000L)) frames++
                if (it == 7) { renderer.forgetNext(); while (!renderer.prepareNext(change, 4_000_000L)) Unit }
                renderer.exchange()
                assertTrue(renderer.holds(next))
                renderer.setLandscape(versions.getValue(next).garden, com.buildplan.preview.presentation.LampTint.AMBER)
                assertTrue(renderer.setState(state))
                renderer.engine.flushAndWait()
                now = next
                android.util.Log.i(RenderDiagnostics.TAG, "swap $it in $frames frames, ${diagnostics.swapMillis} ms, ${diagnostics.meshesKept} meshes kept")
            }
            assertEquals(30, diagnostics.modelSwaps)
            assertEquals(1, diagnostics.modelUploads)
        } finally {
            renderer.destroy()
        }
    }

    private fun without(s: ModelScene, gone: (com.buildplan.preview.scene.SceneObject) -> Boolean): ModelScene {
        val id = assertNotNullAnd(s.objects.firstOrNull { it.hasGeometry && gone(it) }).id
        val b = s.bundle
        val meshes = b.scene.meshes.filter { it.objectId != id }
        return ModelScene.from(SceneBundle(b.schema, b.schemaVersion, b.generatedFrom, BundleScene(b.scene.modelId, meshes, b.scene.diagnostics, b.scene.bounds,
            BundleStats(meshes.sumOf { it.triangleCount }, meshes.size, meshes.map { it.objectId }.distinct().size)), b.levels, b.objects.filter { it.id != id }, b.materials, b.styling, "x"), s.key, s.title, s.subtitle, s.site)
    }

    private fun <T : Any> assertNotNullAnd(value: T?): T { assertNotNull(value); return value!! }
}
