package com.buildplan.preview

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What let 1430 and 1431 out without a working engine: no unit test loads the library, so its two conditions are read. */
class EngineLibraryTest {
    private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }

    /** The bridge is linked with a static Node whose own JNI_OnLoad refuses strangers: ours has to be the one exported. */
    @Test
    fun `the bridge answers the system's loading itself`() {
        val bridge = File(main, "cpp/node_bridge.cpp").readText()
        assertTrue(Regex("""JNIEXPORT\s+jint\s+JNICALL\s+JNI_OnLoad\s*\(""").containsMatchIn(bridge))
    }

    /** Node starts once in a process: every engine needs one of its own. */
    @Test
    fun `each engine has its own process`() {
        val manifest = File(main, "AndroidManifest.xml").readText()
        val processes = Regex("""<service\b[^>]*?>""").findAll(manifest).mapNotNull { Regex("""android:process="([^"]+)"""").find(it.value)?.groupValues?.get(1) }.toList()
        assertTrue(processes.toString(), processes.containsAll(listOf(":editor", ":sketch", ":analyzer")))
        assertEquals(processes, processes.distinct())
    }

    /** Filament's own builder lets go of the tone curve it reads: only [com.buildplan.preview.render.Gradings] holds it. */
    @Test
    fun `gradings are built in the one place that holds their curve`() {
        val builders = File(main, "java").walk().filter { it.extension == "kt" && "ColorGrading.Builder()" in it.readText() }.map { it.name }.toList()
        assertEquals(listOf("Gradings.kt"), builders)
    }
}
