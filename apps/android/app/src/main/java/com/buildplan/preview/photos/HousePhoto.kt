package com.buildplan.preview.photos

import com.buildplan.preview.progress.HouseId
import kotlin.math.hypot

/** What a photo shows. More than one at a time. */
enum class PhotoKind { ELECTRIC, WATER, HEATING, VENT, STRUCTURE, OTHER }

/** What runs along a drawn line. */
enum class LineKind { ELECTRIC, WATER, DRAIN, HEATING, VENT, DATA, OTHER }

/** A cable or a pipe as it was seen: metres on the wall, from its left corner and from the floor in the photo. */
data class PhotoLine(val id: String, val kind: LineKind, val points: List<Spot>, val name: String? = null) {
    init {
        require(points.size in 2..MAX_POINTS && points.all { it.isFinite }) { "a line has its points" }
    }

    /** From [at] to the nearest place of the line. */
    fun distance(at: Spot): Double? = points.zipWithNext().minOfOrNull { (a, b) ->
        val dx = b.x - a.x; val dy = b.y - a.y
        val l = dx * dx + dy * dy
        val t = if (l < 1e-12) 0.0 else (((at.x - a.x) * dx + (at.y - a.y) * dy) / l).coerceIn(0.0, 1.0)
        hypot(at.x - a.x - dx * t, at.y - a.y - dy * t)
    }

    companion object {
        const val MAX_POINTS = 200
        const val MAX_NAME = 60
    }
}

/** Where a photo hangs. */
data class PhotoPlace(
    /** The element; null once the owner has let it go. The element itself may be gone from the house. */
    val objectId: String?,
    val side: PhotoSide? = null,
    val roomId: String? = null,
    /** Which way the photographed face looks, degrees; it finds the face again when rooms change. */
    val facingDeg: Double? = null,
    /** What it was called when the photo was hung: the only words left when the element is gone. */
    val was: String? = null,
)

data class HousePhoto(
    val id: String,
    /** The picture's name in the house's folder. */
    val file: String,
    val width: Int,
    val height: Int,
    /** From the picture itself; null when it did not say. */
    val takenAtMs: Long?,
    val addedAtMs: Long,
    val place: PhotoPlace,
    val kinds: Set<PhotoKind> = emptySet(),
    val note: String? = null,
    val frame: PhotoFrame? = null,
    val lines: List<PhotoLine> = emptyList(),
) {
    init {
        require(id.isNotBlank()) { "a photo has an id" }
        require(NAME.matches(file)) { "a photo's file is a plain name" }
        require(width > 0 && height > 0) { "a photo has a size" }
        require(note == null || note.length <= MAX_NOTE) { "the note is too long" }
        // Lines are said in metres, and without marks there are none.
        require(lines.isEmpty() || frame != null) { "lines need marks" }
        require(lines.map { it.id }.distinct().size == lines.size) { "line ids are unique" }
    }

    val shownAtMs: Long get() = takenAtMs ?: addedAtMs

    fun ruler(): PhotoRuler? = frame?.let { PhotoRuler.of(it, width, height) }

    /** Marked anew (or no longer at all): what was drawn stays where it was drawn. */
    fun framed(next: PhotoFrame?): HousePhoto {
        if (next == null) return copy(frame = null, lines = emptyList())
        val from = ruler() ?: return copy(frame = next, lines = emptyList())
        val to = PhotoRuler.of(next, width, height) ?: return this
        return copy(frame = next, lines = PhotoRuler.moved(lines, from, to))
    }

    companion object {
        const val MAX_NOTE = 2000
        val NAME = Regex("""[A-Za-z0-9][A-Za-z0-9._-]{0,79}""")
    }
}

/** One house's photos, in the order they were added. */
data class PhotoBook(val houseId: HouseId, val sceneKey: String, val photos: List<HousePhoto> = emptyList()) {
    init {
        require(photos.map { it.id }.distinct().size == photos.size) { "photo ids are unique" }
        require(photos.map { it.file }.distinct().size == photos.size) { "one picture, one photo" }
    }

    fun photo(id: String): HousePhoto? = photos.firstOrNull { it.id == id }

    /** Of one element, the newest first. */
    fun of(objectId: String): List<HousePhoto> = photos.filter { it.place.objectId == objectId }.newestFirst()

    /** Hung on nothing, or on something the house no longer has. */
    fun loose(exists: (String) -> Boolean): List<HousePhoto> = photos.filter { p -> p.place.objectId?.let(exists) != true }.newestFirst()

    fun add(p: HousePhoto): PhotoBook = copy(photos = photos + p)

    /** Back to where it was: an undone delete does not change the order. */
    fun insert(index: Int, p: HousePhoto): PhotoBook = copy(photos = photos.toMutableList().apply { add(index.coerceIn(0, size), p) })

    fun change(id: String, edit: (HousePhoto) -> HousePhoto): PhotoBook = copy(photos = photos.map { if (it.id == id) edit(it) else it })

    fun remove(id: String): PhotoBook = copy(photos = photos.filter { it.id != id })

    companion object {
        const val SCHEMA_VERSION = 1
    }
}

fun List<HousePhoto>.newestFirst(): List<HousePhoto> = sortedWith(compareByDescending<HousePhoto> { it.shownAtMs }.thenByDescending { it.addedAtMs })
