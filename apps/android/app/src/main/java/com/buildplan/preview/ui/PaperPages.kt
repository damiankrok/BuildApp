package com.buildplan.preview.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import com.buildplan.preview.costs.ReceiptStore
import com.buildplan.preview.photos.PhotoTurn
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The pages of a kept paper as pictures: a photograph is one page, a PDF has its own. To be asked off the main thread. */
internal object PaperPages {
    /** 0: it cannot be shown. */
    fun count(file: File): Int = if (!ReceiptStore.isPdf(file.name)) 1 else pdf(file) { it.pageCount } ?: 0

    /** Page [page] about [side] pixels long. */
    fun picture(file: File, side: Int, page: Int = 0): Bitmap? = try {
        if (ReceiptStore.isPdf(file.name)) pdf(file) { doc ->
            if (page !in 0 until doc.pageCount) null
            else doc.openPage(page).use { p ->
                val scale = side.toFloat() / maxOf(p.width, p.height, 1)
                createBitmap((p.width * scale).toInt().coerceAtLeast(1), (p.height * scale).toInt().coerceAtLeast(1)).also {
                    // Paper is white; the renderer draws only what is printed on it.
                    it.eraseColor(Color.WHITE)
                    p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        } else {
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, size)
            if (size.outWidth <= 0) null else BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = PhotoTurn.sample(size.outWidth, size.outHeight, side) })
        }
    } catch (_: OutOfMemoryError) {
        null
    }

    /** The paper as pictures a report can hold: the photograph itself, or each page of a PDF drawn into [into]. */
    fun jpegs(file: File, into: File): List<File> {
        if (!ReceiptStore.isPdf(file.name)) return listOf(file)
        into.mkdirs()
        return (0 until minOf(count(file), MOST_REPORTED)).mapNotNull { i ->
            val out = File(into, "${file.nameWithoutExtension}-$i.jpg")
            if (out.length() > 0) return@mapNotNull out
            val picture = picture(file, REPORT_PX, i) ?: return@mapNotNull null
            try {
                out.takeIf { f -> f.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 88, it) } }
            } catch (_: IOException) {
                out.delete()
                null
            } finally {
                picture.recycle()
            }
        }
    }

    private fun <T> pdf(file: File, read: (PdfRenderer) -> T?): T? = try {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { at -> PdfRenderer(at).use(read) }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        // It is locked with a password.
        null
    } catch (_: IllegalStateException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private const val MOST_REPORTED = 6
    private const val REPORT_PX = 1800
}

@Composable
internal fun rememberPicture(file: File?, side: Int, page: Int = 0): ImageBitmap? = produceState<ImageBitmap?>(null, file, side, page) {
    value = null
    value = file?.let { withContext(Dispatchers.IO) { PaperPages.picture(it, side, page) } }?.asImageBitmap()
}.value
