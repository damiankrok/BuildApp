package com.buildplan.preview

import com.buildplan.preview.edit.Delivered
import com.buildplan.preview.edit.EditFiles
import com.buildplan.preview.scene.AnalysisRecord
import com.buildplan.preview.scene.BundledScenes
import com.buildplan.preview.scene.DownloadedScenes
import com.buildplan.preview.scene.SaveResult
import com.buildplan.preview.scene.SceneEntry
import com.buildplan.preview.scene.SceneLoadResult
import com.buildplan.preview.scene.SceneRepository
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which house a start opens when the owner has edited it, and what goes when they delete it. No engine takes part. */
class EditedHouseStartTest {
    private val root = AnalyzerFixtures.tempDir("edited")
    private val editsRoot = File(root, "edits")
    private val store = DownloadedScenes(File(root, "analyses"), { 1L }, edits = editsRoot)
    private val edits = EditFiles(editsRoot) { null }
    private val bundled = BundledScenes(TestScenes::text)
    private val repository = SceneRepository(bundled, store, edits)

    private val house: SceneEntry = repository.entries().first { it.showcase }
    private val delivered = (repository.load(house) as SceneLoadResult.Ok).scene

    /** Another version of [house]: the same model, one mesh less. */
    private fun version(): String {
        val text = TestScenes.text(bundled.index().first { it.key == house.key }.asset)
        val json = kotlinx.serialization.json.Json.parseToJsonElement(text) as kotlinx.serialization.json.JsonObject
        val scene = json.getValue("scene") as kotlinx.serialization.json.JsonObject
        val meshes = scene.getValue("meshes") as kotlinx.serialization.json.JsonArray
        val gone = (meshes.first { "\"window\"" in it.toString() } as kotlinx.serialization.json.JsonObject).getValue("objectId")
        val left = meshes.filter { (it as kotlinx.serialization.json.JsonObject)["objectId"] != gone }
        fun count(name: String) = left.sumOf { ((it as kotlinx.serialization.json.JsonObject).getValue(name) as kotlinx.serialization.json.JsonPrimitive).content.toInt() }
        val stats = kotlinx.serialization.json.JsonObject(mapOf("triangleCount" to kotlinx.serialization.json.JsonPrimitive(count("triangleCount")), "meshCount" to kotlinx.serialization.json.JsonPrimitive(left.size),
            "objectCount" to kotlinx.serialization.json.JsonPrimitive(left.map { (it as kotlinx.serialization.json.JsonObject)["objectId"] }.distinct().size)))
        return kotlinx.serialization.json.JsonObject(json + ("scene" to kotlinx.serialization.json.JsonObject(scene + ("meshes" to kotlinx.serialization.json.JsonArray(left)) + ("stats" to stats)))).toString()
    }

    private fun edit(text: String = version(), of: Delivered = Delivered.of(delivered)) {
        val dir = edits.dir(house.key).also { it.mkdirs() }
        File(dir, EditFiles.EDITS).writeText("one edit")
        File(dir, EditFiles.SCENE).writeText(text)
        edits.record(house.key, of, edited = true)
    }

    private fun open() = repository.open(house) as SceneLoadResult.Ok

    @Test fun `without edits a house opens as it was delivered`() {
        val r = open()
        assertNull(r.edited)
        assertFalse(r.replay)
        assertEquals(r.scene.bounds, r.scene.site)
    }

    @Test fun `an edited house opens as the owner left it, on the plot it was delivered on`() {
        edit()
        val r = open()
        assertNotNull(r.edited)
        assertFalse(r.replay)
        assertEquals(delivered.objects.size - 1, r.scene.objects.size)
        assertEquals(delivered.bounds, r.scene.site)
        assertEquals("the way back is there", delivered.objects.size, (repository.load(house) as SceneLoadResult.Ok).scene.objects.size)
    }

    @Test fun `when anything about the edits is in doubt the delivered house opens and the engine is asked`() {
        for (doubt in listOf<() -> Unit>(
            { edit(of = Delivered("another delivery", Delivered.modelIdOf(delivered.bundle), delivered.site)) },
            { edit("not a scene") },
            { edit(version().replace("\"modelId\":\"${delivered.bundle.scene.modelId}\"", "\"modelId\":\"somebody-elses\"")) },
            { edit(); File(edits.dir(house.key), EditFiles.EDITS).appendText(" and one more") },
            { edit(); File(edits.dir(house.key), EditFiles.SCENE).delete() },
            { edit(); File(edits.dir(house.key), EditFiles.NOTE).writeText("{") },
        )) {
            editsRoot.deleteRecursively()
            doubt()
            val r = open()
            assertNull(r.edited)
            assertTrue(r.replay)
            assertEquals(delivered.objects.size, r.scene.objects.size)
            assertTrue("nothing is thrown away", File(edits.dir(house.key), EditFiles.EDITS).isFile)
        }
    }

    private fun save(model: ByteArray?) = (store.save(AnalyzerFixtures.sceneBytes, null, AnalysisRecord("t", "t", AnalyzerFixtures.sceneSha256, AnalyzerFixtures.sceneContentHash, "", "", "", "", "", 0, 0, 0, 0, 0, ""), model) as SaveResult.Saved).entry

    @Test fun `an analysis keeps its model, and a deleted house takes the model and the edits with it`() {
        assertNull("one from an older version has none", store.modelFile(save(null).key))
        val entry = save("the model".encodeToByteArray())
        assertEquals("the model", store.modelFile(entry.key)!!.readText())
        edits.dir(entry.key).mkdirs()
        File(edits.dir(entry.key), EditFiles.EDITS).writeText("x")
        assertEquals("one house in the list, not two", 1, store.list().size)
        assertTrue(store.delete(entry.key))
        assertFalse(edits.dir(entry.key).exists())
        assertEquals(emptyList<String>(), File(root, "analyses").list()!!.filter { it.endsWith(".model.json") })
    }

    @Test fun `the model comes with the scene from the service`() {
        val transport = FakeTransport()
        val base = AnalyzerFixtures.BASE
        transport.on("GET", "$base/v1/analyses/${AnalyzerFixtures.JOB}/model", FakeTransport.bytes(200, "a model".encodeToByteArray()))
        val got = com.buildplan.preview.analyzer.AnalyzerClient(base, transport).downloadModel(AnalyzerFixtures.JOB, 1_000)
        assertArrayEquals("a model".encodeToByteArray(), (got as com.buildplan.preview.analyzer.Outcome.Ok).value)
    }
}
