package com.buildplan.preview

import com.buildplan.preview.kept.KeptChoice
import com.buildplan.preview.kept.KeptChoices
import com.buildplan.preview.kept.KeptData
import com.buildplan.preview.kept.KeptRead
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The owner's data in one file, and back: whole, or not at all. */
class KeptDataTest {
    @get:Rule val folder = TemporaryFolder()
    private fun place(name: String, vararg files: Pair<String, String>) = folder.newFolder(name).also { root -> for ((p, t) in files) File(root, p).apply { parentFile!!.mkdirs(); writeText(t) } }
    private fun all(root: File) = root.walkTopDown().filter { it.isFile }.associate { it.relativeTo(root).invariantSeparatorsPath to it.readText() }.toSortedMap()
    private val choices = mapOf("preview" to KeptChoices.of(mapOf("openHouse" to "a", "snap" to true, "power" to 40, "x" to 1.5f, "off" to setOf("b", "a"))))
    private fun copy(root: File) = ByteArrayOutputStream().also { KeptData(root).write(it, choices, "1.2.3", 77L) }.toByteArray()
    private val mine = arrayOf("costs/a.json" to "{1}", "photos/h/photos.json" to "[]", "photos/h/p.jpg" to "ż\u0000picture", "edits/h/edits.json" to "e", "local-analyzer/big" to "again", "runs/log" to "no", "costs/a.json.tmp" to "half")

    private fun zip(vararg entries: Pair<String, String>) = ByteArrayOutputStream().also { o -> ZipOutputStream(o).use { z -> for ((n, t) in entries) { z.putNextEntry(ZipEntry(n)); z.write(t.encodeToByteArray()); z.closeEntry() } } }.toByteArray()

    @Test fun `what was kept comes back whole, and what stood there goes`() {
        val from = place("from", *mine)
        val to = place("to", "costs/old.json" to "old", "progress/p.json" to "old", "runs/log" to "stays")
        val kept = KeptData(to)
        val read = kept.read(copy(from).inputStream())
        assertEquals(4, (read as KeptRead.Ready).manifest.files.size)
        assertEquals("nothing has changed yet", "old", File(to, "costs/old.json").readText())
        var got: Map<String, Map<String, KeptChoice>>? = null
        assertTrue(kept.confirm())
        assertTrue(kept.install { got = it })
        assertEquals(choices, got)
        assertEquals(sortedMapOf("costs/a.json" to "{1}", "photos/h/photos.json" to "[]", "photos/h/p.jpg" to "ż\u0000picture", "edits/h/edits.json" to "e", "runs/log" to "stays"), all(to))
        assertFalse("once", kept.install { fail() })
    }

    @Test fun `a start cut short goes on where it stopped`() {
        val copy = copy(place("from", *mine))
        for (stopAt in 0..2) {
            val to = place("to$stopAt", "costs/old.json" to "old", "progress/p.json" to "old", "edits/h/edits.json" to "old")
            val kept = KeptData(to)
            assertTrue(kept.read(copy.inputStream()) is KeptRead.Ready)
            assertTrue(kept.confirm())
            // As install leaves it when the phone goes out after [stopAt] folders.
            for (d in KeptData.DIRS.take(stopAt)) {
                val aside = File(to, "kept-incoming-before/$d")
                aside.parentFile!!.mkdirs()
                if (!File(to, d).renameTo(aside)) aside.mkdirs()
                File(to, "kept-incoming/files/$d").renameTo(File(to, d))
            }
            assertTrue(kept.install {})
            assertEquals(setOf("costs/a.json", "photos/h/photos.json", "photos/h/p.jpg", "edits/h/edits.json"), all(to).keys)
        }
    }

    @Test fun `what the owner has not said yes to is never put in place`() {
        val to = place("to", "costs/old.json" to "old")
        val kept = KeptData(to)
        assertTrue(kept.read(copy(place("from", *mine)).inputStream()) is KeptRead.Ready)
        assertFalse(kept.install { fail() })
        assertEquals(mapOf("costs/old.json" to "old"), all(to).toMap())
    }

    @Test fun `every licence has its text, and every text is on the list`() {
        val texts = listOf("src/main/assets/licenses", "app/src/main/assets/licenses").map(::File).first { it.isDirectory }.list()!!.toSet()
        assertEquals(texts, com.buildplan.preview.ui.LICENCES.map { it.text }.toSet())
    }

    @Test fun `what is not a whole copy of ours changes nothing`() {
        val whole = copy(place("from", *mine))
        val manifest = { files: String -> """{"schema":"buildplan.kept-data","version":1,"madeAt":1,"appVersion":"1","files":[$files]}""" }
        val bad = mapOf(
            "cut short" to whole.copyOf(whole.size / 2),
            "no archive" to "a picture".encodeToByteArray(),
            "empty" to ByteArray(0),
            "no list" to zip("costs/a.json" to "1"),
            "out of its folder" to zip("costs/../../evil" to "1", "buildplan.json" to manifest("")),
            "another folder" to zip("shared_prefs/x.xml" to "1", "buildplan.json" to manifest("")),
            "not what its list says" to zip("costs/a.json" to "2", "buildplan.json" to manifest("""{"path":"costs/a.json","bytes":1,"sha256":"00"}""")),
            "somebody else's" to zip("buildplan.json" to """{"schema":"other","version":1,"madeAt":1,"appVersion":"1","files":[]}"""),
        )
        for ((what, bytes) in bad) {
            val to = place(what, "costs/old.json" to "old")
            assertEquals(what, KeptRead.NotOurs, KeptData(to).read(bytes.inputStream()))
            assertFalse(what, KeptData(to).install { fail() })
            assertEquals(what, mapOf("costs/old.json" to "old"), all(to).toMap())
        }
        assertEquals(KeptRead.Newer, KeptData(place("newer")).read(zip("buildplan.json" to """{"schema":"buildplan.kept-data","version":2,"madeAt":1,"appVersion":"9","files":[]}""").inputStream()))
    }

    @Test fun `only ways into our folders are taken`() {
        for (p in listOf("costs/a", "photos/x-1/ab.jpg")) assertTrue(p, KeptData.allowed(p))
        for (p in listOf("costs", "/costs/a", "costs//a", "costs/./a", "costs/..", "costs\\a", "analyzer/x", "costs/a\u0000b", "../costs/a")) assertFalse(p, KeptData.allowed(p))
    }

    @Test fun `choices keep their types`() {
        assertEquals(KeptChoice("strings", values = listOf("a", "b")), choices["preview"]!!["off"])
        assertEquals(setOf("string", "boolean", "int", "float", "strings"), choices["preview"]!!.values.map { it.type }.toSet())
    }
}
