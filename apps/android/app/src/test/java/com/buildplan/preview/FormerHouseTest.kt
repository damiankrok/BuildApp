package com.buildplan.preview

import com.buildplan.preview.costs.CostStore
import com.buildplan.preview.kept.FormerHouse
import com.buildplan.preview.kept.KeptChoice
import com.buildplan.preview.photos.HousePhoto
import com.buildplan.preview.photos.PhotoBook
import com.buildplan.preview.photos.PhotoLoad
import com.buildplan.preview.photos.PhotoPlace
import com.buildplan.preview.photos.PhotoStore
import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.scene.SceneFormerly
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The shipped house was renamed: what was kept of it is still its own. */
class FormerHouseTest {
    @get:Rule val tmp = TemporaryFolder()
    private val root by lazy { tmp.newFolder("files") }
    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    private val move by lazy { FormerHouse(root, "new-key", "m-new", SceneFormerly(sha("old-key"), sha("m-old"))) }

    private fun kept() {
        for (dir in listOf("costs", "progress")) File(root, dir).mkdirs()
        CostStore(File(root, "costs")).fileFor(HouseId("m-old")).writeText("""{"schemaVersion":3,"houseId":"m-old","costs":[{"id":"c-1","name":"Beton"}]}""")
        CostStore(File(root, "costs")).fileFor(HouseId("m-other")).writeText("""{"schemaVersion":3,"houseId":"m-other","costs":[]}""")
        val photos = PhotoStore(File(root, "photos"))
        photos.picture("old-key", "p1.jpg").apply { parentFile!!.mkdirs(); writeText("picture") }
        photos.save(PhotoBook(HouseId("m-old"), "old-key", listOf(HousePhoto(id = "p1", file = "p1.jpg", takenAtMs = 1, addedAtMs = 1, width = 4, height = 3, place = PhotoPlace("wall-1")))))
        File(root, "edits/old-key").mkdirs()
        File(root, "edits/old-key/edits.json").writeText("""{"base":{"modelId":"m-old","sha256":"x"},"edits":[1]}""")
    }

    @Test
    fun `costs, photos and edits go with the house`() {
        kept()
        assertTrue(move.files())
        val costs = CostStore(File(root, "costs"))
        assertEquals("""{"schemaVersion":3,"houseId":"m-new","costs":[{"id":"c-1","name":"Beton"}]}""", costs.fileFor(HouseId("m-new")).readText())
        assertTrue("an analysed house may go on under the former id", costs.fileFor(HouseId("m-old")).exists())
        val photos = PhotoStore(File(root, "photos"))
        assertEquals("picture", photos.picture("new-key", "p1.jpg").readText())
        assertEquals(listOf("p1"), (photos.load("new-key", HouseId("m-new")) as PhotoLoad.Loaded).book.photos.map { it.id })
        assertFalse(File(root, "photos/old-key").exists())
        assertEquals("""{"base":{"modelId":"m-new","sha256":"x"},"edits":[1]}""", File(root, "edits/new-key/edits.json").readText())
        assertFalse("nothing is left to move", move.files())
    }

    @Test
    fun `what was made under the new name is never written over`() {
        kept()
        val costs = CostStore(File(root, "costs"))
        costs.fileFor(HouseId("m-new")).writeText("mine")
        File(root, "edits/new-key").mkdirs()
        File(root, "edits/new-key/edits.json").writeText("mine")
        move.files()
        assertEquals("mine", costs.fileFor(HouseId("m-new")).readText())
        assertEquals("mine", File(root, "edits/new-key/edits.json").readText())
        assertTrue(File(root, "edits/old-key/edits.json").exists())
    }

    @Test
    fun `choices are kept under the new key`() {
        val all = mapOf(
            "plot.old-key" to KeptChoice("string", "a"),
            "roomNames:old-key" to KeptChoice("string", "b"),
            "lastChosen" to KeptChoice("string", "old-key"),
            "plot.other" to KeptChoice("string", "c"),
            "on" to KeptChoice("boolean", "true"),
        )
        assertEquals(
            mapOf("plot.new-key" to KeptChoice("string", "a"), "roomNames:new-key" to KeptChoice("string", "b"), "lastChosen" to KeptChoice("string", "new-key"),
                "plot.other" to KeptChoice("string", "c"), "on" to KeptChoice("boolean", "true")),
            move.choices(all),
        )
        assertNull(move.choices(mapOf("plot.new-key" to KeptChoice("string", "a"))))
    }
}
