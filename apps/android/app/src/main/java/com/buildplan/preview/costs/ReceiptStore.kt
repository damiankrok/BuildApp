package com.buildplan.preview.costs

import com.buildplan.preview.photos.ImportResult
import com.buildplan.preview.photos.PhotoImport
import com.buildplan.preview.photos.PhotoStore
import com.buildplan.preview.progress.HouseId
import java.io.File
import java.io.InputStream

/**
 * The pictures of receipts and invoices, one folder for each house beside its costs (APK 1433). A picture is brought
 * in as every photograph of the app is ([PhotoImport]): turned upright, made smaller, without the place it was taken.
 */
class ReceiptStore(private val root: File) {
    fun folder(house: HouseId): File = File(root, PhotoStore.folderName(house.value))

    fun file(house: HouseId, name: String): File = File(folder(house), name)

    fun add(house: HouseId, open: () -> InputStream?): ImportResult = PhotoImport.run(folder(house), open).also {
        // The import dates a picture by when it was taken; here its age says how long it has waited for a bill.
        if (it is ImportResult.Done) it.picture.file.setLastModified(System.currentTimeMillis())
    }

    /** Away with what no cost names. What is young may belong to a card still open, and stays. */
    fun sweep(book: CostBook, now: Long): Int {
        val named = book.costs.flatMapTo(HashSet()) { it.receipts }
        return folder(book.houseId).listFiles().orEmpty().count { it.isFile && it.name !in named && now - it.lastModified() > YOUNG_MS && it.delete() }
    }

    companion object {
        /** Beside the costs' own files, so a copy of the data takes them along. */
        const val DIR = "costs/receipts"
        val NAME = Regex("[0-9a-zA-Z-]{1,64}\\.jpg")
        private const val YOUNG_MS = 24L * 60 * 60 * 1000
    }
}
