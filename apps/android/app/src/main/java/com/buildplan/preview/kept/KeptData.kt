package com.buildplan.preview.kept

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One remembered choice, with the type Android keeps it under. */
@Serializable
data class KeptChoice(val type: String, val value: String = "", val values: List<String> = emptyList())

@Serializable
data class KeptFile(val path: String, val bytes: Long, val sha256: String)

/** The last thing in a copy: what is in it. A copy cut short has none. */
@Serializable
data class KeptManifest(
    val schema: String,
    val version: Int,
    /** When it was made, milliseconds. */
    val madeAt: Long,
    val appVersion: String,
    val files: List<KeptFile>,
    val choices: Map<String, Map<String, KeptChoice>> = emptyMap(),
)

sealed interface KeptRead {
    /** Checked whole and set aside: once [KeptData.confirm]ed, [KeptData.install] puts it in place. */
    data class Ready(val manifest: KeptManifest) : KeptRead
    /** Not a copy of this app's data, or not a whole one. */
    data object NotOurs : KeptRead
    /** Made by a newer version of the app. */
    data object Newer : KeptRead
    data object Full : KeptRead
    data class Failed(val reason: String) : KeptRead
}

/**
 * All the owner has made, in one file they keep themselves: costs, progress, photographs, the houses' edits, analysed
 * houses and the choices. What the app can make or fetch again is not in it, nor the analyzer's address and token.
 *
 * A copy is read into a folder of its own and checked against its own list before anything of the app's is touched; it
 * is put in place only at a start, before anything has read the old data, and the old data goes last.
 */
class KeptData(private val root: File) {
    private val waiting = File(root, WAITING)
    private val before = File(root, "$WAITING-before")
    private val checked = File(waiting, "checked.json")
    private val ready = File(waiting, READY)

    /** Every file of the owner's, in an order that stays. */
    private fun files(): List<Pair<String, File>> = DIRS.flatMap { d ->
        File(root, d).walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.map { it.relativeTo(root).invariantSeparatorsPath to it }
    }.sortedBy { it.first }

    fun size(): Long = files().sumOf { it.second.length() }

    @Throws(IOException::class)
    fun write(out: OutputStream, choices: Map<String, Map<String, KeptChoice>>, appVersion: String, now: Long): KeptManifest {
        val zip = ZipOutputStream(out.buffered(BUFFER))
        val list = ArrayList<KeptFile>()
        for ((path, file) in files()) {
            // Photographs do not get smaller; everything else is text.
            zip.setLevel(if (path.startsWith("photos/") && !path.endsWith(".json")) 0 else 6)
            zip.putNextEntry(ZipEntry(path))
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = file.inputStream().use { DigestInputStream(it, digest).copyTo(zip, BUFFER) }
            zip.closeEntry()
            list += KeptFile(path, bytes, hex(digest))
        }
        val manifest = KeptManifest(SCHEMA, VERSION, now, appVersion, list, choices)
        zip.setLevel(6)
        zip.putNextEntry(ZipEntry(MANIFEST))
        zip.write(JSON.encodeToString(KeptManifest.serializer(), manifest).encodeToByteArray())
        zip.closeEntry()
        zip.finish()
        zip.flush()
        return manifest
    }

    /** Reads a copy into the waiting room. Nothing the app uses is changed. */
    fun read(input: InputStream): KeptRead {
        waiting.deleteRecursively()
        val into = File(waiting, FILES)
        val result = try {
            take(input, into)
        } catch (e: java.util.zip.ZipException) {
            KeptRead.NotOurs
        } catch (e: java.io.EOFException) {
            KeptRead.NotOurs
        } catch (e: IllegalArgumentException) {
            // a name that is no text, or a list that is no list
            KeptRead.NotOurs
        } catch (e: IOException) {
            if (root.usableSpace < SPARE) KeptRead.Full else KeptRead.Failed(e.message ?: e.javaClass.simpleName)
        }
        if (result is KeptRead.Ready) checked.writeText(JSON.encodeToString(KeptManifest.serializer(), result.manifest)) else waiting.deleteRecursively()
        return result
    }

    private fun take(input: InputStream, into: File): KeptRead {
        if (!into.mkdirs()) throw IOException("no room for the copy")
        val room = root.usableSpace - SPARE
        var used = 0L
        var manifest: KeptManifest? = null
        val seen = HashMap<String, KeptFile>()
        ZipInputStream(input.buffered(BUFFER)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                if (manifest != null || seen.size >= MOST_FILES) return KeptRead.NotOurs
                if (entry.name == MANIFEST) {
                    val text = zip.readNBytesOf(MOST_MANIFEST) ?: return KeptRead.NotOurs
                    val m = try { JSON.decodeFromString(KeptManifest.serializer(), text.decodeToString()) } catch (e: SerializationException) { return KeptRead.NotOurs }
                    if (m.schema != SCHEMA) return KeptRead.NotOurs
                    if (m.version > VERSION) return KeptRead.Newer
                    manifest = m
                    continue
                }
                if (!allowed(entry.name) || entry.name in seen) return KeptRead.NotOurs
                val target = File(into, entry.name)
                target.parentFile?.mkdirs()
                val digest = MessageDigest.getInstance("SHA-256")
                var bytes = 0L
                DigestOutputStream(target.outputStream().buffered(BUFFER), digest).use { out ->
                    val part = ByteArray(BUFFER)
                    while (true) {
                        val n = zip.read(part)
                        if (n < 0) break
                        bytes += n
                        used += n
                        if (used > room) return KeptRead.Full
                        out.write(part, 0, n)
                    }
                }
                seen[entry.name] = KeptFile(entry.name, bytes, hex(digest))
            }
        }
        val m = manifest ?: return KeptRead.NotOurs
        return if (m.files.size == seen.size && m.files.all { seen[it.path] == it }) KeptRead.Ready(m) else KeptRead.NotOurs
    }

    /** The owner has said yes to what was read: the next start installs it. Without this it never does. */
    fun confirm(): Boolean = checked.renameTo(ready)

    /** What was read is not wanted after all. */
    fun forget() { waiting.deleteRecursively() }

    /**
     * Puts a confirmed copy in the place of what is here; [choices] takes the remembered ones. To be called before
     * anything has been read. Interrupted anywhere, the next start goes on from there.
     */
    fun install(choices: (Map<String, Map<String, KeptChoice>>) -> Unit): Boolean {
        if (!ready.isFile) {
            if (waiting.exists()) waiting.deleteRecursively()
            // The copy stands; only the old data was left to be cleared.
            if (before.exists()) before.deleteRecursively()
            return false
        }
        val manifest = try { JSON.decodeFromString(KeptManifest.serializer(), ready.readText()) } catch (e: SerializationException) { waiting.deleteRecursively(); return false }
        before.mkdirs()
        for (d in DIRS) {
            val old = File(root, d)
            val new = File(File(waiting, FILES), d)
            val aside = File(before, d)
            // Set aside already: this one was done before the start was cut short.
            if (!aside.exists() && !(if (old.exists()) old.renameTo(aside) else aside.mkdirs())) return false
            if (new.exists() && !new.renameTo(old)) return false
        }
        choices(manifest.choices)
        ready.delete()
        waiting.deleteRecursively()
        before.deleteRecursively()
        return true
    }

    companion object {
        const val SCHEMA = "buildplan.kept-data"
        const val VERSION = 1
        const val MANIFEST = "buildplan.json"
        /** What is the owner's own. The analyzer's work, its reports and the engines' files are not. */
        val DIRS = listOf("costs", "progress", "photos", "edits", "analyses")
        /** The choices that go along; the analyzer's hold an address and a token and stay. */
        val CHOICES = listOf("preview", "photos", "cost_keyboard")
        private const val WAITING = "kept-incoming"
        private const val FILES = "files"
        private const val READY = "ready.json"
        private const val BUFFER = 64 * 1024
        private const val SPARE = 64L * 1024 * 1024
        private const val MOST_FILES = 100_000
        private const val MOST_MANIFEST = 32 * 1024 * 1024
        private const val MOST_DEPTH = 6
        private val JSON = Json { ignoreUnknownKeys = true }

        /** A path of ours: under one of our folders, and going nowhere else. */
        internal fun allowed(path: String): Boolean {
            val parts = path.split('/')
            return parts.size in 2..MOST_DEPTH && parts[0] in DIRS && path.length <= 400 &&
                parts.all { p -> p.isNotBlank() && p != "." && p != ".." && p.none { it == '\\' || it == ':' || it.code < 0x20 } }
        }

        private fun hex(d: MessageDigest) = d.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }

        /** All of the entry, or null when it is larger than [most]. */
        private fun InputStream.readNBytesOf(most: Int): ByteArray? {
            val out = java.io.ByteArrayOutputStream()
            val part = ByteArray(BUFFER)
            while (true) {
                val n = read(part)
                if (n < 0) return out.toByteArray()
                if (out.size() + n > most) return null
                out.write(part, 0, n)
            }
        }
    }
}
