package com.buildplan.preview.photos

import com.buildplan.preview.progress.HouseId
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/** What reading one house's photos found. */
sealed interface PhotoLoad {
    data object Missing : PhotoLoad

    /** [dropped] entries, or the marks and lines of so many, could not be read; the record as it was is kept beside, as [keptAs]. */
    data class Loaded(val book: PhotoBook, val dropped: Int = 0, val keptAs: File? = null) : PhotoLoad

    /**
     * The record is no photo record any more. It was moved aside, and [book] holds every picture still in the folder,
     * hung on nothing: the owner loses the words, never a photo.
     */
    data class Rebuilt(val book: PhotoBook, val keptAs: File?) : PhotoLoad

    /** Written by a newer app: left as it is, and never overwritten by this one. */
    data class Unsupported(val schemaVersion: Int) : PhotoLoad

    data class Unreadable(val reason: String) : PhotoLoad
}

sealed interface PhotoSave {
    data object Saved : PhotoSave
    /** [full]: there is no room left on the phone. */
    data class Failed(val reason: String, val full: Boolean = false) : PhotoSave
}

/**
 * The photos of every house: `files/photos/<scene key>/`, a `photos.json` and the pictures beside it, offline.
 *
 * As in [com.buildplan.preview.costs.CostStore], a write replaces the record whole by a rename, equal books are equal
 * bytes, an entry that breaks a rule is left out only after the record has been copied aside, and a damaged record is
 * moved aside. A picture is never deleted because the record does not know it, unless the record was read whole.
 *
 * A house delivered anew comes under a new scene key and the same canonical id; [adopt] brings its photos along.
 */
class PhotoStore(private val root: File) {
    private val lock = Any()
    private class Verified(val digest: ByteArray)
    private val verified = HashMap<String, Verified>()

    fun folder(sceneKey: String): File = File(root, folderName(sceneKey))
    fun picture(sceneKey: String, name: String): File = File(folder(sceneKey), name)
    private fun record(sceneKey: String) = File(folder(sceneKey), RECORD)

    /**
     * The same house's photos kept under an older key move to [sceneKey]. [live] are the keys the phone can still open:
     * photos a living house owns stay with it.
     */
    fun adopt(sceneKey: String, houseId: HouseId, live: Set<String>): Boolean = synchronized(lock) {
        val here = folder(sceneKey)
        if (File(here, RECORD).exists() || pictures(here).isNotEmpty()) return false
        val alive = live.mapTo(HashSet()) { folderName(it) }
        val old = root.listFiles { f -> f.isDirectory && f.name !in alive && f.name != here.name }.orEmpty()
            .filter { f -> document(File(f, RECORD))?.let { it["houseId"] == JsonPrimitive(houseId.value) && versionOf(it) != null } == true }
            .maxByOrNull { File(it, RECORD).lastModified() } ?: return false
        // An empty folder may stand in the way (an import that never finished).
        if (here.exists() && !here.deleteRecursively()) return false
        return old.renameTo(here)
    }

    fun load(sceneKey: String, houseId: HouseId): PhotoLoad = synchronized(lock) {
        verified.remove(sceneKey)
        val file = record(sceneKey)
        if (!file.exists()) {
            val left = pictures(folder(sceneKey))
            return if (left.isEmpty()) PhotoLoad.Missing else PhotoLoad.Rebuilt(rebuilt(sceneKey, houseId, left), null)
        }
        val bytes = try {
            file.readBytes()
        } catch (e: IOException) {
            return PhotoLoad.Unreadable("the record could not be read: ${e.message}")
        }
        val doc = parse(bytes)
        val version = doc?.let(::versionOf)
        if (doc == null || version == null || version <= PhotoBook.SCHEMA_VERSION && (doc["houseId"] != JsonPrimitive(houseId.value) || doc["photos"] !is JsonArray)) {
            val kept = moveAside(file) ?: return PhotoLoad.Unreadable("the damaged record could not be set aside")
            return PhotoLoad.Rebuilt(rebuilt(sceneKey, houseId, pictures(folder(sceneKey))), kept)
        }
        if (version > PhotoBook.SCHEMA_VERSION) return PhotoLoad.Unsupported(version)
        val rows = doc["photos"] as JsonArray
        var torn = 0
        val photos = rows.mapNotNull { row ->
            try {
                val stored = JSON.decodeFromJsonElement(StoredPhoto.serializer(), row)
                stored.toPhoto().also { if (stored.frame != null && it.frame == null || it.lines.size != stored.lines.size) torn++ }
            } catch (_: IllegalArgumentException) {
                null
            }
        }.distinctBy { it.id }.distinctBy { it.file }
        val dropped = rows.size - photos.size + torn
        if (dropped == 0) {
            verified[sceneKey] = Verified(fingerprint(bytes))
            return PhotoLoad.Loaded(PhotoBook(houseId, sceneKey, photos))
        }
        val kept = copyAside(file) ?: return PhotoLoad.Unreadable("the damaged record could not be copied aside")
        verified[sceneKey] = Verified(fingerprint(bytes))
        // A row that could not be read still has its picture: it comes back without its words.
        val known = photos.mapTo(HashSet()) { it.file }
        val found = rebuilt(sceneKey, houseId, pictures(folder(sceneKey)).filter { it.name !in known }).photos.filter { r -> photos.none { it.id == r.id } }
        return PhotoLoad.Loaded(PhotoBook(houseId, sceneKey, photos + found), dropped, kept)
    }

    fun save(book: PhotoBook): PhotoSave = synchronized(lock) {
        val dir = folder(book.sceneKey)
        val file = record(book.sceneKey)
        if (file.exists()) {
            val bytes = try {
                file.readBytes()
            } catch (e: IOException) {
                return PhotoSave.Failed("could not read the previous record: ${e.message}")
            }
            val mine = verified[book.sceneKey] ?: return PhotoSave.Failed("the existing record was never read")
            if (!mine.digest.contentEquals(fingerprint(bytes))) return PhotoSave.Failed("the record changed since it was opened")
        }
        val tmp = File(dir, "$RECORD.tmp")
        return try {
            if (!dir.isDirectory && !dir.mkdirs()) return PhotoSave.Failed("could not make ${dir.name}", isFull(root))
            val bytes = encode(book).toByteArray(Charsets.UTF_8)
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            if (!tmp.renameTo(file)) {
                tmp.delete()
                PhotoSave.Failed("could not replace $RECORD")
            } else {
                verified[book.sceneKey] = Verified(fingerprint(bytes))
                PhotoSave.Saved
            }
        } catch (e: IOException) {
            tmp.delete()
            PhotoSave.Failed("could not write the photos: ${e.message}", isFull(dir) || saysFull(e))
        }
    }

    /**
     * Delete what unfinished imports and finished deletes left: half-written files, and pictures no photo of [book]
     * uses. Only ever called with a book that was read whole.
     */
    fun sweep(book: PhotoBook, keep: Set<String> = emptySet()): Int = synchronized(lock) {
        val used = book.photos.mapTo(HashSet()) { it.file }
        folder(book.sceneKey).listFiles().orEmpty().filter { f ->
            f.isFile && (f.name.endsWith(PART) || f.name == "$RECORD.tmp" || f.name.endsWith(PICTURE) && f.name !in used && f.name !in keep)
        }.count { it.delete() }
    }

    private fun pictures(dir: File): List<File> = dir.listFiles { f -> f.isFile && f.length() > 0 && f.name.endsWith(PICTURE) && HousePhoto.NAME.matches(f.name) }.orEmpty().sortedBy { it.name }

    /** The importer stamps a picture's file with the time it was taken, so even that comes back. */
    private fun rebuilt(sceneKey: String, houseId: HouseId, pictures: List<File>) = PhotoBook(houseId, sceneKey, pictures.mapNotNull { f ->
        val (w, h) = JpegSize.of(f) ?: return@mapNotNull null
        HousePhoto(f.name.removeSuffix(PICTURE), f.name, w, h, null, f.lastModified().coerceAtLeast(0), PhotoPlace(null))
    })

    private fun fingerprint(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun aside(file: File): File = generateSequence(1) { it + 1 }.map { File(file.parentFile, "photos.corrupt-$it.json") }.first { !it.exists() }
    private fun moveAside(file: File): File? = aside(file).takeIf { file.renameTo(it) }
    private fun copyAside(file: File): File? = try {
        aside(file).also { file.copyTo(it) }
    } catch (_: IOException) {
        null
    }

    private fun document(file: File): JsonObject? = try {
        if (file.isFile) parse(file.readBytes()) else null
    } catch (_: IOException) {
        null
    }

    private fun parse(bytes: ByteArray): JsonObject? = try {
        JSON.parseToJsonElement(bytes.toString(Charsets.UTF_8)) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun versionOf(root: JsonObject): Int? {
        if ((root["schema"] as? JsonPrimitive)?.contentOrNull != SCHEMA) return null
        return (root["schemaVersion"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
    }

    companion object {
        const val SCHEMA = "buildplan.photos"
        const val RECORD = "photos.json"
        const val PICTURE = ".jpg"
        /** A picture still being written. */
        const val PART = ".part"

        /** Less than this is left: the phone is full, whatever the error said. */
        private const val FULL_BYTES = 4L * 1024 * 1024

        fun isFull(dir: File): Boolean = generateSequence(dir) { it.parentFile }.firstOrNull { it.exists() }?.usableSpace?.let { it < FULL_BYTES } == true
        fun saysFull(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(6).any { it.message?.contains("ENOSPC") == true || it.message?.contains("No space left") == true }

        private val PLAIN = Regex("""[A-Za-z0-9][A-Za-z0-9._-]{0,63}""")

        /** The key itself where it can name a folder, else what can be read of it and a hash of all of it. */
        fun folderName(sceneKey: String): String {
            if (PLAIN.matches(sceneKey)) return sceneKey
            val readable = sceneKey.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).ifEmpty { "house" }
            val hash = MessageDigest.getInstance("SHA-256").digest(sceneKey.toByteArray(Charsets.UTF_8)).take(6).joinToString("") { "%02x".format(it) }
            return "$readable-$hash"
        }

        private val JSON = Json {
            prettyPrint = true
            encodeDefaults = true
            explicitNulls = false
            ignoreUnknownKeys = true
        }

        fun encode(book: PhotoBook): String = JSON.encodeToString(StoredBook.serializer(), StoredBook.of(book)) + "\n"
    }
}

/** The size written in a JPEG's own header; null for anything that is not a whole one. */
object JpegSize {
    fun of(file: File): Pair<Int, Int>? = try {
        java.io.DataInputStream(file.inputStream().buffered()).use(::read)
    } catch (_: IOException) {
        null
    }

    private fun read(s: java.io.DataInputStream): Pair<Int, Int>? {
        if (s.readUnsignedShort() != 0xFFD8) return null
        while (true) {
            var marker = s.readUnsignedByte()
            if (marker != 0xFF) return null
            while (marker == 0xFF) marker = s.readUnsignedByte()
            val length = s.readUnsignedShort()
            // The frame headers, less the three numbers between them that are tables.
            if (marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                s.readUnsignedByte()
                val h = s.readUnsignedShort(); val w = s.readUnsignedShort()
                return if (w > 0 && h > 0) w to h else null
            }
            if (marker == 0xDA || length < 2 || s.skipBytes(length - 2) != length - 2) return null
        }
    }
}

/** The file format. Renaming or retyping a property needs a version bump. */
@Serializable
private data class StoredBook(val schema: String, val schemaVersion: Int, val houseId: String, val sceneKey: String, val photos: List<StoredPhoto>) {
    companion object {
        fun of(b: PhotoBook) = StoredBook(PhotoStore.SCHEMA, PhotoBook.SCHEMA_VERSION, b.houseId.value, b.sceneKey, b.photos.map(StoredPhoto::of))
    }
}

@Serializable
private data class StoredPlace(val objectId: String? = null, val side: String? = null, val roomId: String? = null, val facingDeg: Double? = null, val was: String? = null)

@Serializable
private data class StoredFrame(
    /** Eight numbers: left top, right top, right bottom, left bottom. */
    val corners: List<Double>, val widthM: Double, val heightM: Double, val leftM: Double? = null, val bottomM: Double? = null,
    val source: String, val openingId: String? = null, val floorRiseM: Double = 0.0, val wallM: Double? = null,
    val measured: Boolean = false, val spanM: Double? = null,
)

@Serializable
private data class StoredLine(val id: String, val kind: String, val name: String? = null, val pointsM: List<Double>)

@Serializable
private data class StoredPhoto(
    val id: String, val file: String, val width: Int, val height: Int, val takenAtEpochMs: Long? = null, val addedAtEpochMs: Long,
    val place: StoredPlace = StoredPlace(), val kinds: List<String> = emptyList(), val note: String? = null,
    val frame: StoredFrame? = null, val lines: List<StoredLine> = emptyList(),
) {
    fun toPhoto(): HousePhoto {
        // A mark or a line that broke is left out; the photo itself stays.
        val f = frame?.let { s -> orNull { PhotoFrame(spots(s.corners), s.widthM, s.heightM, s.leftM, s.bottomM, FrameSource.valueOf(s.source), s.openingId, s.floorRiseM, s.wallM, s.measured, s.spanM) } }
        return HousePhoto(
            id, file, width, height, takenAtEpochMs, addedAtEpochMs,
            PhotoPlace(place.objectId, PhotoSide.entries.firstOrNull { it.name == place.side }, place.roomId, place.facingDeg?.takeIf { it.isFinite() }, place.was),
            kinds.mapNotNullTo(LinkedHashSet()) { k -> PhotoKind.entries.firstOrNull { it.name == k } },
            note, f,
            if (f == null) emptyList() else lines.mapNotNull { l -> orNull { PhotoLine(l.id, LineKind.entries.firstOrNull { it.name == l.kind } ?: LineKind.OTHER, spots(l.pointsM), l.name) } }.distinctBy { it.id },
        )
    }

    companion object {
        fun of(p: HousePhoto) = StoredPhoto(
            p.id, p.file, p.width, p.height, p.takenAtMs, p.addedAtMs,
            StoredPlace(p.place.objectId, p.place.side?.name, p.place.roomId, p.place.facingDeg, p.place.was),
            PhotoKind.entries.filter { it in p.kinds }.map { it.name }, p.note,
            p.frame?.let { f -> StoredFrame(f.corners.flatMap { listOf(it.x, it.y) }, f.widthM, f.heightM, f.left, f.bottom, f.source.name, f.openingId, f.floorRiseM, f.wallM, f.measured, f.spanM) },
            p.lines.map { l -> StoredLine(l.id, l.kind.name, l.name, l.points.flatMap { listOf(it.x, it.y) }) },
        )

        private fun spots(flat: List<Double>): List<Spot> {
            require(flat.size % 2 == 0) { "a point has two numbers" }
            return flat.chunked(2) { (x, y) -> Spot(x, y) }
        }

        private inline fun <T> orNull(make: () -> T): T? = try {
            make()
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
