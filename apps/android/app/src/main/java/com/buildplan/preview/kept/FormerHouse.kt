package com.buildplan.preview.kept

import com.buildplan.preview.costs.CostStore
import com.buildplan.preview.edit.EditFiles
import com.buildplan.preview.photos.PhotoStore
import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.progress.ProgressStore
import com.buildplan.preview.scene.SceneFormerly
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * The shipped house was renamed (APK 1432): what the owner keeps of it — costs, progress, photographs, edits and
 * choices — was written under its former key and id and follows it to the new ones. The former names are known only by
 * their digest, so the app carries none of them.
 *
 * Costs and progress are copied: a house analysed from a link may bear the same id and goes on with its own. Run at
 * every start, before anything has read the data: a copy brought back from an older version is moved the same way.
 */
internal class FormerHouse(private val root: File, private val key: String, private val house: String, private val was: SceneFormerly) {

    /** The choices with the house's under its new key, or null when none was under the former one. */
    fun choices(all: Map<String, KeptChoice>): Map<String, KeptChoice>? {
        var moved = false
        val out = LinkedHashMap<String, KeptChoice>()
        for ((name, c) in all) {
            val at = name.indexOfFirst { it == '.' || it == ':' } + 1
            val mine = at > 0 && isKey(name.substring(at))
            val value = if (c.type == "string" && isKey(c.value)) c.copy(value = key) else c
            if (mine || value != c) moved = true
            // what was chosen under the new key since stands
            if (mine) out.putIfAbsent(name.take(at) + key, value) else out[name] = value
        }
        return if (moved) out else null
    }

    /** The files; true when any was moved. A file that cannot be moved stays where it is and is tried again next time. */
    fun files(): Boolean {
        val costs = File(root, "costs").let { d -> CostStore(d).let { s -> copied(d) { s.fileFor(it) } } }
        val progress = File(root, "progress").let { d -> ProgressStore(d).let { s -> copied(d) { s.fileFor(it) } } }
        val photos = folder(File(root, "photos")) { PhotoStore.folderName(it) }
        val edits = folder(File(root, EditFiles.DIR)) { EditFiles.folderOf(it) }
        return costs || progress || photos || edits
    }

    private fun copied(dir: File, fileFor: (HouseId) -> File): Boolean {
        val target = fileFor(HouseId(house))
        if (target.exists()) return false
        val from = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty().firstOrNull { f -> idIn(f)?.let { fileFor(HouseId(it)) == f } == true } ?: return false
        return written(target, from.readText().replace("\"${idIn(from)}\"", "\"$house\""))
    }

    /** The first quoted text of the file that is the former id. */
    private fun idIn(f: File): String? = try { QUOTED.findAll(f.readText().take(HEAD)).map { it.groupValues[1] }.firstOrNull { digest(it) == was.house } } catch (e: IOException) { null }

    private fun folder(dir: File, nameOf: (String) -> String): Boolean {
        val target = File(dir, nameOf(key))
        // A folder with nothing in it was only looked at.
        if (target.walkTopDown().any { it.isFile }) return false
        val from = dir.listFiles { f -> f.isDirectory && isKey(f.name) }.orEmpty().firstOrNull() ?: return false
        if (target.exists() && !target.deleteRecursively()) return false
        val old = from.name
        if (!from.renameTo(target)) return false
        for (f in target.listFiles { f -> f.name.endsWith(".json") && f.length() < SMALL }.orEmpty()) {
            val text = f.readText()
            val id = idIn(f)
            val now = text.replace("\"$old\"", "\"$key\"").let { if (id == null) it else it.replace("\"$id\"", "\"$house\"") }
            if (now != text) written(f, now)
        }
        return true
    }

    private fun written(to: File, text: String): Boolean = try {
        val tmp = File(to.path + ".tmp")
        tmp.writeText(text)
        tmp.renameTo(to)
    } catch (e: IOException) {
        false
    }

    private fun isKey(text: String) = text.length in 3..120 && digest(text) == was.key

    private companion object {
        val QUOTED = Regex("\"([^\"\\\\]{3,120})\"")
        const val HEAD = 4000
        const val SMALL = 4L * 1024 * 1024
        fun digest(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
