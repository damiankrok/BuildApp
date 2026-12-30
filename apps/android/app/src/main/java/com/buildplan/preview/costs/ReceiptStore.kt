package com.buildplan.preview.costs

import com.buildplan.preview.photos.ImportResult
import com.buildplan.preview.photos.PhotoImport
import com.buildplan.preview.photos.PhotoStore
import com.buildplan.preview.progress.HouseId
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/** How bringing one paper in went. */
sealed interface PaperResult {
    data class Kept(val name: String) : PaperResult
    enum class Failed : PaperResult { FULL, BIG, UNREADABLE }
}

/**
 * The papers of a house — receipts and invoices of its costs, reports and warranty cards of its inspections — one folder
 * for each house (APK 1433). A picture is brought in as every photograph of the app is ([PhotoImport]): turned upright,
 * made smaller, without the place it was taken. A PDF (1435) is kept as it came.
 */
class ReceiptStore(private val root: File) {
    fun folder(house: HouseId): File = File(root, PhotoStore.folderName(house.value))

    fun file(house: HouseId, name: String): File = File(folder(house), name)

    fun add(house: HouseId, open: () -> InputStream?): PaperResult {
        val folder = folder(house)
        val pdf = try {
            open()?.use { from -> ByteArray(PDF.size).let { head -> readFully(from, head) == head.size && head.contentEquals(PDF) } }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
        return when (pdf) {
            null -> PaperResult.Failed.UNREADABLE
            true -> document(folder, open)
            false -> when (val r = PhotoImport.run(folder, open)) {
                is ImportResult.Done -> {
                    // The import dates a picture by when it was taken; here its age says how long it has waited for a bill.
                    r.picture.file.setLastModified(System.currentTimeMillis())
                    PaperResult.Kept(r.picture.file.name)
                }
                ImportResult.Failed.FULL -> PaperResult.Failed.FULL
                is ImportResult.Failed -> PaperResult.Failed.UNREADABLE
            }
        }
    }

    private fun document(folder: File, open: () -> InputStream?): PaperResult {
        val id = UUID.randomUUID().toString()
        val part = File(folder, "$id${PhotoStore.PART}")
        return try {
            if (!folder.isDirectory && !folder.mkdirs()) return if (PhotoStore.isFull(folder)) PaperResult.Failed.FULL else PaperResult.Failed.UNREADABLE
            val from = open() ?: return PaperResult.Failed.UNREADABLE
            from.use {
                FileOutputStream(part).use { to ->
                    val buffer = ByteArray(64 * 1024)
                    var sum = 0L
                    while (true) {
                        val n = it.read(buffer)
                        if (n < 0) break
                        sum += n
                        if (sum > MOST_BYTES) return PaperResult.Failed.BIG
                        to.write(buffer, 0, n)
                    }
                    to.fd.sync()
                }
            }
            val file = File(folder, "$id.pdf")
            if (part.renameTo(file)) PaperResult.Kept(file.name) else PaperResult.Failed.UNREADABLE
        } catch (e: IOException) {
            if (PhotoStore.isFull(folder) || PhotoStore.saysFull(e)) PaperResult.Failed.FULL else PaperResult.Failed.UNREADABLE
        } catch (_: SecurityException) {
            PaperResult.Failed.UNREADABLE
        } finally {
            part.delete()
        }
    }

    private fun readFully(from: InputStream, into: ByteArray): Int {
        var at = 0
        while (at < into.size) { val n = from.read(into, at, into.size - at); if (n < 0) break; at += n }
        return at
    }

    /** Away with what no cost names. What is young may belong to a card still open, and stays. */
    fun sweep(book: CostBook, now: Long): Int = sweep(book.houseId, book.costs.flatMapTo(HashSet()) { it.receipts }, now)

    fun sweep(house: HouseId, named: Set<String>, now: Long): Int =
        folder(house).listFiles().orEmpty().count { it.isFile && it.name !in named && now - it.lastModified() > YOUNG_MS && it.delete() }

    companion object {
        /** Beside the costs' own files, so a copy of the data takes them along. */
        const val DIR = "costs/receipts"
        /** The papers of the inspections and the warranties, beside their own record. */
        const val CARE_DIR = "care/papers"
        val NAME = Regex("[0-9a-zA-Z-]{1,64}\\.(jpg|pdf)")
        fun isPdf(name: String): Boolean = name.endsWith(".pdf")
        private val PDF = "%PDF-".toByteArray(Charsets.US_ASCII)
        private const val MOST_BYTES = 25L * 1024 * 1024
        private const val YOUNG_MS = 24L * 60 * 60 * 1000
    }
}
