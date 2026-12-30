package com.buildplan.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v3.54.11 (D52): the v3.54.10 checkpoint as the app reads it from the shipped assets — the H candidate and the LOCAL
 * model the host delivered, first in the list, each its own scene with the content hash of the sealed model's scene.
 */
class OwnerCheckpointV35410ScenesTest {

    @Test
    fun `the candidate and the delivered model are listed under their own titles, after the repaired H`() {
        // v3.54.14: corrected Marcówki, Bakopy (DEV) and Ballina (new, partial) come first
        // v3.54.15: Ballina with its roof from the section's levels (delivered) and the control Murcja (first result) come first
        // v3.54.17: the Alaska host delivery, the Alaska DEV and the Aurora trial's first result come first (positions +3)
        // v3.54.16: Ballina delivered by the final host, the Murcja replay (DEV), the controlled TEST pair and the trial's first result come first
        // v3.54.21: every later stage puts its own scenes first, so the checkpoints below are held in their ORDER from the
        // first of them (v3.54.18–20 prepended theirs without moving the fixed positions of this test)
        val o = TestScenes.index.indexOfFirst { it.key == "ballina-v35416" } - 3
        assertTrue("the v3.54.16 checkpoint is listed", o >= 0)
        val index = TestScenes.index.drop(o)
        assertEquals(listOf("ballina-v35416", "murcja-v35416", "ballina-test-after-v35416", "ballina-test-before-v35416", "alaska-trial-v35416"), index.subList(3, 8).map { it.key })
        assertTrue(index[3].subtitle.contains("ODDANY"))
        assertTrue(index[5].subtitle.contains("TEST"))
        assertTrue(index[6].subtitle.contains("TEST"))
        assertTrue(index[7].subtitle.contains("PRÓBA"))
        assertEquals(listOf("ballina-v35415", "murcja-v35415"), index.subList(8, 10).map { it.key })
        assertTrue(index[8].subtitle.contains("ODDANY"))
        assertTrue(index[9].subtitle.contains("KONTROLA"))
        assertEquals(listOf("marcowki-c-v35414", "bakopy-v35414", "ballina-v35414"), index.subList(10, 13).map { it.key })
        assertTrue(index[10].subtitle.contains("ODDANY"))
        assertTrue(index[12].subtitle.contains("CZĘŚCIOWY"))
        // v3.54.13: the delivered miniature and the four-side reading
        assertEquals(listOf("marcowki-c-v35413", "marcowki-c-live-v35413"), index.subList(13, 15).map { it.key })
        assertTrue(index[13].subtitle.contains("ODDANY"))
        // v3.54.12: the H candidate with the end caps and the sketch experiment, then the repaired H
        assertEquals(listOf("marcowki-h-v35412", "marcowki-local-szkice-v35412"), index.subList(15, 17).map { it.key })
        assertTrue(index[16].subtitle.contains("EKSPERYMENT"))
        assertEquals("marcowki-h-v35411", index[17].key)
        assertTrue(index[17].title.contains("po naprawie"))
        assertEquals(listOf("marcowki-h-v35410", "marcowki-local-v35410"), index.subList(18, 20).map { it.key })
        assertTrue(index[18].title.contains("kandydat"))
        assertTrue(index[19].title.contains("LOCAL oddany"))
    }

    @Test
    fun `each parses into the scene the checkpoint sealed`() {
        val repaired = TestScenes.bundle("marcowki-h-v35411")
        // v3.54.13: the same meshes, restated under model schema 1.9.0 (only the version and the hashes changed); 1420: partitions built up to the wall they all but touched; 1435: corners that lay on a neighbour's edge are corners of both
        assertEquals("6a371109793eb549", repaired.contentHash.take(16))
        val h = TestScenes.bundle("marcowki-h-v35410")
        val local = TestScenes.bundle("marcowki-local-v35410")
        assertEquals("c7a1d65741a0c1b8e44eb826d71b5ee7c99e573bb64e2fe7fc434dd6344df531", h.contentHash)
        assertEquals("1841cdc30c9b2855e5a5f8605b074dee3e9470db1a3810f38977c3fcf56df9cb", local.contentHash)
        for (b in listOf(h, local)) {
            val kinds = b.scene.meshes.map { it.objectKind }.toSet()
            assertTrue(kinds.toString(), kinds.any { it.contains("room", ignoreCase = true) })
            assertTrue(kinds.toString(), kinds.any { it.contains("window", ignoreCase = true) })
        }
    }
}
