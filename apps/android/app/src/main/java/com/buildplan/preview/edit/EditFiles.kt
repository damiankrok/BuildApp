package com.buildplan.preview.edit

import com.buildplan.preview.math.Bounds
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelScene
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The house as it was delivered: what the owner's edits are counted from. */
class Delivered(
    /** The delivered scene's own hash: another one means another house under the same key. */
    val contentHash: String,
    val modelId: String,
    /** Its box in the render frame: the plot, the garden and the island were laid out round it and stay where they are. */
    val site: Bounds,
) {
    companion object {
        fun of(scene: ModelScene) = Delivered(scene.bundle.contentHash, modelIdOf(scene.bundle), scene.site)
        fun modelIdOf(bundle: com.buildplan.preview.scene.SceneBundle) = bundle.generatedFrom.modelId.ifBlank { bundle.scene.modelId }
    }
}

/** What of a house stands at its start. */
sealed interface Standing {
    /** Nothing was edited. */
    data object AsDelivered : Standing

    /** [scene] is what the edits gave, and still is. */
    class Edited(val scene: File, val delivered: Delivered) : Standing

    /** There are edits, but [scene.json] is not theirs, or the house was delivered anew: the engine has to replay them. */
    data object Stale : Standing
}

/**
 * The owner's edits on the disk: `files/edits/<scene key>/` with the engine's `edits.json` (the truth), `model.json`
 * and `scene.json` (what replaying it gives), and beside them this app's two: the model as it was delivered, for the
 * engine to start from, and [NOTE], which says what `scene.json` was made of, so a start needs no engine.
 *
 * Nothing here reads an edit. A file that cannot be trusted is not deleted: the house is then shown as delivered and
 * the edits wait for the engine.
 */
class EditFiles(private val root: File, /** The delivered model of a house, or null when it came without one. */ private val model: (key: String) -> InputStream?) {

    @Serializable
    private data class Note(
        val schema: String = SCHEMA,
        val delivered: String = "",
        val modelId: String = "",
        val site: List<Double> = emptyList(),
        /** SHA-256 of the `edits.json` that `scene.json` shows. */
        val edits: String = "",
        /** False: every edit was taken back, the delivered scene stands. */
        val edited: Boolean = false,
    )

    fun dir(key: String): File = File(root, folderOf(key))

    fun sceneOf(key: String): File = File(dir(key), SCENE)

    /** What stands of house [key], delivered with a scene of hash [contentHash]. Reads two small files. */
    fun standing(key: String, contentHash: String): Standing {
        val dir = dir(key)
        val edits = File(dir, EDITS)
        if (!edits.isFile) return Standing.AsDelivered
        val note = readNote(dir) ?: return Standing.Stale
        if (note.edits != sha256Of(edits)) return Standing.Stale
        if (!note.edited) return Standing.AsDelivered
        val scene = File(dir, SCENE)
        if (note.delivered != contentHash || note.site.size != 6 || !scene.isFile) return Standing.Stale
        val s = note.site
        return Standing.Edited(scene, Delivered(note.delivered, note.modelId, Bounds(Vec3(s[0], s[1], s[2]), Vec3(s[3], s[4], s[5]))))
    }

    /** Written once the engine has saved an edit and its scene stands. Losing it costs a quiet replay at the next start. */
    fun record(key: String, delivered: Delivered, edited: Boolean) {
        val dir = dir(key)
        val edits = File(dir, EDITS)
        if (!edits.isFile) return
        val b = delivered.site
        val note = Note(delivered = delivered.contentHash, modelId = delivered.modelId, edits = sha256Of(edits), edited = edited,
            site = listOf(b.min.x, b.min.y, b.min.z, b.max.x, b.max.y, b.max.z))
        write(File(dir, NOTE)) { it.write(JSON.encodeToString(Note.serializer(), note).encodeToByteArray()) }
    }

    /**
     * The delivered model as a file the engine can read, copied once per delivery; null when the house came without
     * one. Throws [IOException] when there is no room for it.
     */
    fun base(key: String, contentHash: String): File? {
        val dir = dir(key)
        val file = File(dir, BASE + contentHash.filter { it.isLetterOrDigit() }.take(16) + ".json")
        if (file.isFile && file.length() > 0) return file
        val source = model(key) ?: return null
        source.use { input ->
            if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create the edits folder")
            write(file) { input.copyTo(it) }
        }
        dir.listFiles { f -> f.name.startsWith(BASE) && f != file }?.forEach { it.delete() }
        return file
    }

    /** Whether the disk is too full for another edit: a model and a scene are written with each. */
    fun isFull(): Boolean = (if (root.isDirectory) root else root.parentFile)?.usableSpace?.let { it in 0 until MIN_FREE } == true

    /** The house was deleted: its edits go with it. */
    fun delete(key: String) = delete(root, key)

    private fun readNote(dir: File): Note? = try {
        JSON.decodeFromString(Note.serializer(), File(dir, NOTE).readText()).takeIf { it.schema == SCHEMA }
    } catch (e: IOException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun write(target: File, fill: (java.io.OutputStream) -> Unit) {
        val temp = File(target.parentFile, ".${target.name}.tmp")
        try {
            temp.outputStream().use { out -> fill(out); out.fd.sync() }
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }

    companion object {
        /** The folder of every house's edits in the app's private storage. */
        const val DIR = "edits"
        const val EDITS = "edits.json"
        const val SCENE = "scene.json"
        const val NOTE = "standing.json"
        private const val BASE = "delivered-"
        private const val SCHEMA = "buildplan.edited-house/1"
        private const val MIN_FREE = 24L * 1024 * 1024
        private val JSON = Json { ignoreUnknownKeys = true }
        private val PLAIN = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,120}$")

        /** A key is a file name of ours or it is not used as one. */
        fun folderOf(key: String): String = if (PLAIN.matches(key)) key else "x-" + hex(MessageDigest.getInstance("SHA-256").digest(key.encodeToByteArray()))

        fun delete(root: File, key: String) { File(root, folderOf(key)).deleteRecursively() }

        internal fun sha256Of(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return hex(digest.digest())
        }

        private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
