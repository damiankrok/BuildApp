package com.buildplan.preview

import java.io.File
import java.util.concurrent.TimeUnit

/** The editing engine as the APK carries it, built once for every test that talks to the real one. */
internal object EngineBundle {
    private val given = System.getenv("HOUSE_EDITOR_BUNDLE")?.let(::File)
    val folder: File = given ?: File.createTempFile("house-editor", "").also { it.delete(); Runtime.getRuntime().addShutdownHook(Thread { it.deleteRecursively() }) }

    val ready: Boolean by lazy {
        if (File(folder, "main.mjs").isFile) return@lazy true
        val script = listOf("../../house-editor/build.mjs", "../house-editor/build.mjs").map(::File).firstOrNull { it.isFile } ?: return@lazy false
        try {
            ProcessBuilder("node", script.path, "--out", folder.path).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.to(File("/dev/null"))).start().waitFor(60, TimeUnit.SECONDS) &&
                File(folder, "main.mjs").isFile
        } catch (e: java.io.IOException) { false }
    }
}
