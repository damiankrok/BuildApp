package com.buildplan.preview.analyzer.local

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** `assets/<program>/manifest.json`, written by the program's own `build.mjs` (`apps/local-analyzer`, `apps/house-editor`). */
@Serializable
data class LocalRuntimeManifest(
    val schema: String = "",
    val protocol: Int = 0,
    val runtime: Runtime = Runtime(),
    val entry: String = "",
    val files: Map<String, FileInfo> = emptyMap(),
) {
    @Serializable
    data class Runtime(val name: String = "", val node: String = "", val target: String = "")

    @Serializable
    data class FileInfo(val sha256: String = "", val bytes: Long = 0)

    companion object {
        const val SCHEMA = "buildapp.local-analyzer-runtime"
    }
}

/** A program of the embedded runtime as the APK carries it: its folder of assets and what its manifest has to say. */
data class LocalProgram(val assetDir: String, val schema: String, val protocol: Int, /** The bundle whose hash names the installed folder. */ val bundle: String) {
    companion object {
        val ANALYZER = LocalProgram(LocalRuntimeFiles.ASSET_DIR, LocalRuntimeManifest.SCHEMA, LocalProtocol.PROTOCOL, "analyzer.mjs")
    }
}

/** A program, installed where the runtime can read it. */
data class InstalledRuntime(val dir: File, val entry: File, val manifest: LocalRuntimeManifest)

/**
 * The production analyzer bundle ships inside the APK as assets
 * (`local-analyzer/analyzer.mjs`, `main.mjs`, `manifest.json`, and since
 * 005H the external recogniser's `ocr-worker.mjs`, ONNX Runtime Web's
 * `.wasm` and loader, and `models/` with the pinned model). Node reads
 * files, not APK entries, so before a job the bundle is copied into the app's
 * private storage — once per bundle version, into a folder named by the
 * bundle's own hash — and every file is checked against the sha256 the
 * manifest records for it, on the way in and each time it is reused. A file
 * that does not match is replaced; an older version's folder is removed.
 *
 * The bundle is the production pipeline itself. Nothing here reads it.
 */
class LocalRuntimeFiles(
    private val root: File,
    private val program: LocalProgram,
    private val openAsset: (String) -> InputStream?,
) {
    constructor(root: File, openAsset: (String) -> InputStream?) : this(root, LocalProgram.ANALYZER, openAsset)

    private val runtimeRoot = File(root, "runtime")

    /** The manifest the APK carries, or null when this build embeds no local analyzer. */
    fun manifest(): LocalRuntimeManifest? = try {
        openAsset("${program.assetDir}/manifest.json")?.use { JSON.decodeFromString(LocalRuntimeManifest.serializer(), it.readBytes().decodeToString()) }
    } catch (e: Exception) {
        null
    }

    fun install(): InstalledRuntime {
        val manifest = manifest() ?: throw IOException("this build carries no ${program.assetDir.replace('-', ' ')} bundle")
        if (manifest.schema != program.schema) throw IOException("the embedded ${program.assetDir} bundle has an unknown manifest")
        if (manifest.protocol != program.protocol) throw IOException("the embedded ${program.assetDir} speaks protocol ${manifest.protocol}, this app ${program.protocol}")
        val bundle = manifest.files[program.bundle] ?: throw IOException("the embedded bundle lists no ${program.bundle}")
        if (!SHA256.matches(bundle.sha256) || manifest.entry !in manifest.files) throw IOException("the embedded ${program.assetDir} manifest is malformed")
        val dir = File(runtimeRoot, bundle.sha256.take(16))
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create the runtime folder")
        for ((name, info) in manifest.files) {
            require(NAME.matches(name)) { "unexpected file name in the manifest" }
            val target = File(dir, name)
            if (target.isFile && target.length() == info.bytes && sha256Of(target) == info.sha256) continue
            val parent = target.parentFile ?: dir
            if (!parent.isDirectory && !parent.mkdirs()) throw IOException("cannot create the runtime folder for $name")
            val temp = File(parent, ".${target.name}.tmp")
            val stream = openAsset("${program.assetDir}/$name") ?: throw IOException("the APK lacks ${program.assetDir}/$name")
            stream.use { input -> temp.outputStream().use { input.copyTo(it) } }
            val actual = sha256Of(temp)
            if (actual != info.sha256) {
                temp.delete()
                throw IOException("$name in the APK does not match its manifest")
            }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }
        runtimeRoot.listFiles()?.filter { it.isDirectory && it != dir }?.forEach { it.deleteRecursively() }
        return InstalledRuntime(dir, File(dir, manifest.entry), manifest)
    }

    companion object {
        const val ASSET_DIR = "local-analyzer"
        private val SHA256 = Regex("^[0-9a-f]{64}$")
        /** A file the bundle ships: a plain name, or one under `models/` (005H); never a path that climbs out. */
        private val NAME = Regex("^(models/)?[A-Za-z0-9][A-Za-z0-9_.-]*\\.(mjs|json|wasm|onnx)$")
        private val JSON = Json { ignoreUnknownKeys = true }

        fun sha256Of(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }
    }
}
