package com.buildplan.preview

import com.buildplan.preview.scene.BundledScenes
import com.buildplan.preview.scene.SceneEntry
import com.buildplan.preview.scene.SceneLoadResult
import com.buildplan.preview.scene.SceneRepository
import com.buildplan.preview.scene.SceneSourceKind
import com.buildplan.preview.ui.StartChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

/**
 * MARCOWKI-UI (OWNER, 2026-11-26): one readable showcase house on a clean start, the analyzer's history apart from
 * ordinary use.
 */
class ShowcaseCatalogTest {

    private val repository = SceneRepository(BundledScenes { TestScenes.text(it) })

    @Test
    fun `exactly one shipped scene is the showcase, and it bears a name of its own`() {
        val marked = TestScenes.index.filter { it.showcase != null }
        // 1431: the only house in the app
        assertEquals(listOf("dom-w-mystkowie"), marked.map { it.key })
        val entry = marked.first()
        assertEquals("Dom w Mystkowie", entry.showcase?.title)
        assertTrue("the showcase says it is a demonstration model", entry.showcase?.subtitle.orEmpty().contains("Dom pokazowy"))
        // the record keeps its technical title; the showcase name is presentation beside it
        assertEquals("Dom w Mystkowie", entry.title)
        // v3.55.1: the scene's logical hash and the raw file's bytes (v35423 stays exported, frozen, for comparison)
        assertEquals("dc80d67cea16b495ebec8529360c22e9707c47cd88ba9603510220b690ebbdb5", entry.contentHash)
        val raw = MessageDigest.getInstance("SHA-256").digest(TestScenes.text(entry.asset).toByteArray(Charsets.UTF_8))
        assertEquals("4a4b35d74ad861fa24f7027732a13c688011488a873aef3b894a190af83ba6d0", raw.joinToString("") { "%02x".format(it) })
    }

    @Test
    fun `what the app ships of the house names no publisher, page or picture`() {
        val entry = TestScenes.index.single { it.showcase != null }
        val record = Regex("https?:|archon|marc[oó]wk|m2fa2|\\.(jpe?g|png|webp)|widok-|elewacja-", RegexOption.IGNORE_CASE)
        val listed = entry.toString()
        for (text in listOf(TestScenes.text(entry.asset), TestScenes.text("${entry.key}.model.json"), listed)) assertNull(record.find(text)?.let { text.substring(maxOf(0, it.range.first - 60), it.range.last + 40) })
    }

    @Test
    fun `the showcase is listed under its showcase name, every other scene under its record, in the exported order`() {
        val entries = repository.entries()
        assertEquals(TestScenes.index.map { it.key }, entries.map { it.key })
        val showcase = entries.first { it.showcase }
        assertEquals("Dom w Mystkowie", showcase.title)
        assertEquals("Dom w Mystkowie", showcase.recordTitle)
        assertFalse(showcase.isDevelopment)
        for ((index, entry) in TestScenes.index.zip(entries)) {
            assertEquals(index.title, entry.recordTitle)
            assertEquals(index.subtitle, entry.recordSubtitle)
            if (!entry.showcase) {
                assertEquals(index.title, entry.title)
                assertTrue("${entry.key} is a development scene", entry.isDevelopment)
            }
        }
        assertEquals(entries.size - 1, entries.count { it.isDevelopment })
    }

    @Test
    fun `the showcase opens under the name the owner reads`() {
        val loaded = repository.load(repository.entries().first { it.showcase })
        assertTrue(loaded is SceneLoadResult.Ok)
        val scene = (loaded as SceneLoadResult.Ok).scene
        assertEquals("Dom w Mystkowie", scene.title)
        assertEquals("dom-w-mystkowie", scene.key)
        assertEquals("dc80d67cea16b495ebec8529360c22e9707c47cd88ba9603510220b690ebbdb5", scene.bundle.contentHash)
    }

    @Test
    fun `a clean start opens the showcase, not the first scene of the list`() {
        val entries = repository.entries()
        assertTrue("the first scene listed is not the showcase", !entries.first().showcase)
        assertEquals("dom-w-mystkowie", StartChoice.of(entries, null)?.key)
    }

    @Test
    fun `the house the owner chose is restored while the list has it, otherwise the showcase`() {
        val entries = repository.entries()
        assertEquals("anna-v35421", StartChoice.of(entries, "anna-v35421")?.key)
        assertEquals("dom-w-mystkowie", StartChoice.of(entries, "analysis-gone")?.key)
        val analysis = SceneEntry("analysis-abc", "Mój dom", "", SceneSourceKind.DOWNLOADED)
        assertEquals("analysis-abc", StartChoice.of(entries + analysis, "analysis-abc")?.key)
        assertFalse(analysis.isDevelopment)
    }

    @Test
    fun `a build without a showcase opens its first scene, as before`() {
        val plain = listOf(
            SceneEntry("a", "A", "", SceneSourceKind.BUNDLED),
            SceneEntry("b", "B", "", SceneSourceKind.BUNDLED),
        )
        assertEquals("a", StartChoice.of(plain, null)?.key)
        assertEquals("b", StartChoice.of(plain, "b")?.key)
        assertNull(StartChoice.of(emptyList(), "b"))
    }
}
