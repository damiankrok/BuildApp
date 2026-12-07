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
 * ordinary use, and the frozen Marcówki bytes untouched.
 */
class ShowcaseCatalogTest {

    private val repository = SceneRepository(BundledScenes { TestScenes.text(it) })

    @Test
    fun `exactly one shipped scene is the showcase, and it is the Marcowki delivery of the 1-1 audit`() {
        val marked = TestScenes.index.filter { it.showcase != null }
        // v3.60.2: the showcase first, then the first house delivered through the link (stage H4), honestly named
        assertEquals(listOf("marcowki-c-v35501", "bakopy-g2e-v3620", "lucernie-v3630", "rukoli-v3630", "werbenach-v3630", "jablonkach-v3630"), marked.map { it.key })
        assertEquals("Dom w bakopach", marked[1].showcase?.title)
        assertTrue(marked[1].showcase?.subtitle.orEmpty().contains("bez ręcznych poprawek"))
        val entry = marked.first()
        assertEquals("Dom w marcówkach", entry.showcase?.title)
        assertTrue("the showcase says it is a demonstration model", entry.showcase?.subtitle.orEmpty().contains("Model demonstracyjny"))
        // the record keeps its technical title; the showcase name is presentation beside it
        assertEquals("Marcówki — moduły, rama, podłoże v3.60.0 (oddany)", entry.title)
        // v3.55.1: the scene's logical hash and the raw file's bytes (v35423 stays exported, frozen, for comparison)
        assertEquals("01800e16a1468291ba7fcfd1aee48b6f04a797aec6559d8a3dbd5016412f24ae", entry.contentHash)
        val raw = MessageDigest.getInstance("SHA-256").digest(TestScenes.text(entry.asset).toByteArray(Charsets.UTF_8))
        assertEquals("ae065f5cc32f90a02c29b2f6a1d01488147e1bf59c12a954041af0cceb06e271", raw.joinToString("") { "%02x".format(it) })
    }

    @Test
    fun `the showcase is listed under its showcase name, every other scene under its record, in the exported order`() {
        val entries = repository.entries()
        assertEquals(TestScenes.index.map { it.key }, entries.map { it.key })
        val showcase = entries.first { it.showcase }
        assertEquals("Dom w marcówkach", showcase.title)
        assertEquals("Marcówki — moduły, rama, podłoże v3.60.0 (oddany)", showcase.recordTitle)
        assertFalse(showcase.isDevelopment)
        for ((index, entry) in TestScenes.index.zip(entries)) {
            assertEquals(index.title, entry.recordTitle)
            assertEquals(index.subtitle, entry.recordSubtitle)
            if (!entry.showcase) {
                assertEquals(index.title, entry.title)
                assertTrue("${entry.key} is a development scene", entry.isDevelopment)
            }
        }
        assertEquals(entries.size - 6, entries.count { it.isDevelopment })
    }

    @Test
    fun `the showcase opens under the name the owner reads`() {
        val loaded = repository.load(repository.entries().first { it.showcase })
        assertTrue(loaded is SceneLoadResult.Ok)
        val scene = (loaded as SceneLoadResult.Ok).scene
        assertEquals("Dom w marcówkach", scene.title)
        assertEquals("marcowki-c-v35501", scene.key)
        assertEquals("01800e16a1468291ba7fcfd1aee48b6f04a797aec6559d8a3dbd5016412f24ae", scene.bundle.contentHash)
    }

    @Test
    fun `a clean start opens the showcase, not the first scene of the list`() {
        val entries = repository.entries()
        assertTrue("the first scene listed is not the showcase", !entries.first().showcase)
        assertEquals("marcowki-c-v35501", StartChoice.of(entries, null)?.key)
    }

    @Test
    fun `the house the owner chose is restored while the list has it, otherwise the showcase`() {
        val entries = repository.entries()
        assertEquals("anna-v35421", StartChoice.of(entries, "anna-v35421")?.key)
        assertEquals("marcowki-c-v35501", StartChoice.of(entries, "analysis-gone")?.key)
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
