package com.buildplan.preview.photos

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A photo the system's camera is taking now: for which house, and where it will hang. */
@Serializable
data class PendingCapture(
    val file: String,
    val sceneKey: String,
    val houseId: String,
    val objectId: String?,
    val side: String? = null,
    val roomId: String? = null,
    val facingDeg: Double? = null,
    val was: String? = null,
) {
    val place: PhotoPlace get() = PhotoPlace(objectId, PhotoSide.entries.firstOrNull { it.name == side }, roomId, facingDeg?.takeIf { it.isFinite() }, was)
}

/**
 * The one place the camera may write to, and a note beside it of what the photo is for. The note is a file, not
 * memory: a phone short of memory ends this app while the camera is open, and the photo must still find its wall.
 */
class CaptureDesk(private val dir: File) {
    private val note get() = File(dir, "pending.json")

    /** Whatever an earlier capture left is gone first: there is one camera. Throws when the phone cannot store it. */
    @Throws(IOException::class)
    fun begin(sceneKey: String, houseId: String, place: PhotoPlace): Pair<PendingCapture, File> {
        clear()
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("could not make ${dir.name}")
        val pending = PendingCapture("$PREFIX${UUID.randomUUID()}.jpg", sceneKey, houseId, place.objectId, place.side?.name, place.roomId, place.facingDeg, place.was)
        val tmp = File(dir, "pending.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(JSON.encodeToString(PendingCapture.serializer(), pending).toByteArray(Charsets.UTF_8))
            out.fd.sync()
        }
        if (!tmp.renameTo(note)) throw IOException("could not note the photo")
        return pending to file(pending)
    }

    fun file(pending: PendingCapture): File = File(dir, pending.file)

    /** What the camera says it has written, in whatever format: the import finds out whether it is a picture. */
    fun written(): PendingCapture? = pending()?.takeIf { file(it).length() > 0 }

    /** What was found written with nobody to say so; null when there is nothing, or nothing whole. */
    fun taken(): PendingCapture? = pending()?.takeIf { JpegSize.of(file(it)) != null }

    fun pending(): PendingCapture? = try {
        if (note.isFile) JSON.decodeFromString(PendingCapture.serializer(), note.readText()).takeIf { it.file.startsWith(PREFIX) && HousePhoto.NAME.matches(it.file) } else null
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    fun clear() {
        dir.listFiles().orEmpty().filter { it.isFile }.forEach { it.delete() }
    }

    private companion object {
        const val PREFIX = "capture-"
        val JSON = Json { ignoreUnknownKeys = true }
    }
}
