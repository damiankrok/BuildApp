package com.buildplan.preview.care

import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.photos.PhotoStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Whole and synced under another name first, then in its place: a phone that dies half-way keeps the old one. */
internal fun writeWhole(file: File, text: String): Boolean = try {
    file.parentFile?.mkdirs()
    val tmp = File(file.parentFile, "${file.name}.tmp")
    FileOutputStream(tmp).use { it.write(text.toByteArray(Charsets.UTF_8)); it.fd.sync() }
    tmp.renameTo(file).also { if (!it) tmp.delete() }
} catch (_: IOException) {
    false
}

/** The inspections of each house, in files/care. */
class CareStore(private val dir: File) {
    private fun file(house: HouseId) = File(dir, "${PhotoStore.folderName(house.value)}.json")

    /** Null: a newer app wrote it, or it cannot be read now. It is then left as it is. */
    fun load(house: HouseId): CareBook? {
        val file = file(house)
        if (!file.exists()) return CareBook.fresh(house)
        val stored = try {
            JSON.decodeFromString(StoredCare.serializer(), file.readText())
        } catch (_: IOException) {
            return null
        } catch (_: IllegalArgumentException) {
            // Broken: kept beside, for whoever may read it once, and begun anew.
            return if (file.renameTo(File(dir, "${file.nameWithoutExtension}.corrupt-${System.currentTimeMillis()}.json"))) CareBook.fresh(house) else null
        }
        if (stored.schema != SCHEMA || stored.version > VERSION || stored.houseId != house.value) return null
        val read = stored.tasks.mapNotNull { it.toTask() }.distinctBy { it.id }
        val known = CareKind.entries.map { k -> read.firstOrNull { it.kind == k } ?: CareTask(k.key, k, null, k.everyMonths, null) }
        return CareBook(house, known + read.filter { it.kind == null }.take(CareBook.MOST - known.size))
    }

    fun save(book: CareBook): Boolean =
        writeWhole(file(book.houseId), JSON.encodeToString(StoredCare.serializer(), StoredCare(SCHEMA, VERSION, book.houseId.value, book.tasks.map(StoredTask::of))) + "\n")

    companion object {
        const val DIR = "care"
        private const val SCHEMA = "buildplan.care"
        private const val VERSION = 1
        private val JSON = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = true }
    }
}

@Serializable
private data class StoredCare(val schema: String, val version: Int, val houseId: String, val tasks: List<StoredTask> = emptyList())

@Serializable
private data class StoredTask(val id: String, val kind: String? = null, val name: String? = null, val everyMonths: Int, val last: String? = null) {
    fun toTask(): CareTask? = try {
        CareTask(id, CareKind.of(kind), name.takeIf { CareKind.of(kind) == null }, everyMonths, last?.let(LocalDate::parse))
    } catch (_: DateTimeParseException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    companion object {
        fun of(t: CareTask) = StoredTask(t.id, t.kind?.key, t.name, t.everyMonths, t.last?.toString())
    }
}
