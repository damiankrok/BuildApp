package com.buildplan.preview.photos

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/** A picture in the house's folder, not yet in its record. */
class ImportedPicture(val id: String, val file: File, val width: Int, val height: Int, val takenAtMs: Long?)

sealed interface ImportResult {
    data class Done(val picture: ImportedPicture) : ImportResult
    enum class Failed : ImportResult { NOT_A_PICTURE, FULL, UNREADABLE }
}

/**
 * Brings one picture into a house's folder: turned upright, at most [MAX_SIDE] pixels long, written anew. What the
 * camera wrote about it — the place it was taken, the phone — does not come along, because none of it is copied;
 * only the time is kept, in the record.
 *
 * The picture is written beside its final name and renamed when it is whole. Nothing half-done is left behind.
 */
object PhotoImport {
    const val MAX_SIDE = 3000
    private const val QUALITY = 88
    private const val MAX_BYTES = 200L * 1024 * 1024

    fun run(folder: File, open: () -> InputStream?): ImportResult {
        val id = UUID.randomUUID().toString()
        val raw = File(folder, "$id.raw${PhotoStore.PART}")
        val part = File(folder, "$id${PhotoStore.PART}")
        return try {
            if (!folder.isDirectory && !folder.mkdirs()) return if (PhotoStore.isFull(folder)) ImportResult.Failed.FULL else ImportResult.Failed.UNREADABLE
            val source = open() ?: return ImportResult.Failed.UNREADABLE
            source.use { from ->
                FileOutputStream(raw).use { to ->
                    val buffer = ByteArray(64 * 1024)
                    var sum = 0L
                    while (true) {
                        val n = from.read(buffer)
                        if (n < 0) break
                        sum += n
                        if (sum > MAX_BYTES) return ImportResult.Failed.NOT_A_PICTURE
                        to.write(buffer, 0, n)
                    }
                }
            }
            write(id, raw, part, folder)
        } catch (e: IOException) {
            if (PhotoStore.isFull(folder) || PhotoStore.saysFull(e)) ImportResult.Failed.FULL else ImportResult.Failed.UNREADABLE
        } catch (_: SecurityException) {
            // The picker's leave to read it has run out.
            ImportResult.Failed.UNREADABLE
        } catch (_: OutOfMemoryError) {
            ImportResult.Failed.NOT_A_PICTURE
        } finally {
            raw.delete()
            part.delete()
        }
    }

    private fun write(id: String, raw: File, part: File, folder: File): ImportResult {
        val exif = try {
            ExifInterface(raw.path)
        } catch (_: IOException) {
            // No EXIF at all (a screenshot): upright as it is, and it does not say when.
            null
        }
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(raw.path, size)
        if (size.outWidth <= 0 || size.outHeight <= 0) return ImportResult.Failed.NOT_A_PICTURE
        val whole = BitmapFactory.decodeFile(raw.path, BitmapFactory.Options().apply { inSampleSize = PhotoTurn.sample(size.outWidth, size.outHeight, MAX_SIDE) })
            ?: return ImportResult.Failed.NOT_A_PICTURE
        val turn = PhotoTurn.of(exif?.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0) ?: 0)
        val upright = upright(whole, turn)
        try {
            FileOutputStream(part).use { out ->
                if (!upright.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)) throw IOException("the picture was not written")
                out.fd.sync()
            }
        } finally {
            upright.recycle()
        }
        val (w, h) = JpegSize.of(part) ?: throw IOException("the picture was not written whole")
        val takenAt = exif?.let { takenAt(it.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: it.getAttribute(ExifInterface.TAG_DATETIME), it.getAttribute("OffsetTimeOriginal"), ZoneId.systemDefault()) }
        val file = File(folder, "$id${PhotoStore.PICTURE}")
        if (!part.renameTo(file)) throw IOException("could not name the picture")
        // Should the record ever be lost, the picture itself still says when.
        file.setLastModified(takenAt ?: System.currentTimeMillis())
        return ImportResult.Done(ImportedPicture(id, file, w, h, takenAt))
    }

    private fun upright(whole: Bitmap, turn: PhotoTurn): Bitmap {
        val k = (MAX_SIDE.toFloat() / max(whole.width, whole.height)).coerceAtMost(1f)
        if (k == 1f && turn == PhotoTurn.NONE) return whole
        val w = (whole.width * k).roundToInt().coerceAtLeast(1); val h = (whole.height * k).roundToInt().coerceAtLeast(1)
        val (outW, outH) = if (turn.sideways) h to w else w to h
        val matrix = Matrix().apply {
            postScale(w.toFloat() / whole.width, h.toFloat() / whole.height)
            postTranslate(-w / 2f, -h / 2f)
            if (turn.mirrored) postScale(-1f, 1f)
            postRotate(turn.degrees.toFloat())
            postTranslate(outW / 2f, outH / 2f)
        }
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(whole, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        whole.recycle()
        return out
    }

    private val EXIF_TIME = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")

    /** EXIF says the local time and, on newer phones, how far that is from Greenwich. */
    internal fun takenAt(time: String?, offset: String?, zone: ZoneId): Long? = try {
        val local = time?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("0000") }?.let { LocalDateTime.parse(it, EXIF_TIME) }
        val from = offset?.trim()?.takeIf { it.isNotEmpty() }?.let { runCatching { ZoneOffset.of(it) }.getOrNull() }
        when {
            local == null -> null
            from != null -> OffsetDateTime.of(local, from).toInstant().toEpochMilli()
            else -> local.atZone(zone).toInstant().toEpochMilli()
        }?.takeIf { it > 0 }
    } catch (_: DateTimeParseException) {
        null
    }
}

/** How a picture has to be turned to stand upright: mirrored first, then turned clockwise. */
enum class PhotoTurn(val degrees: Int, val mirrored: Boolean) {
    NONE(0, false), MIRROR(0, true), HALF(180, false), HALF_MIRROR(180, true),
    QUARTER_MIRROR(270, true), QUARTER(90, false), THREE_MIRROR(90, true), THREE(270, false);

    val sideways: Boolean get() = degrees % 180 != 0

    companion object {
        /** EXIF's eight orientations, 1 to 8; anything else is upright. */
        fun of(exif: Int): PhotoTurn = entries.getOrElse(exif - 1) { NONE }

        /** The largest power of two that still leaves [side] pixels along the long side. */
        fun sample(width: Int, height: Int, side: Int): Int {
            var s = 1
            while (max(width, height) / (s * 2) >= side) s *= 2
            return s
        }
    }
}
