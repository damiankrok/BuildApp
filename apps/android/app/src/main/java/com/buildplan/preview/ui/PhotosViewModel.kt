package com.buildplan.preview.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.photos.CaptureDesk
import com.buildplan.preview.photos.HousePhoto
import com.buildplan.preview.photos.ImportResult
import com.buildplan.preview.photos.ImportedPicture
import com.buildplan.preview.photos.PhotoBook
import com.buildplan.preview.photos.PhotoFrame
import com.buildplan.preview.photos.PhotoImport
import com.buildplan.preview.photos.PhotoLoad
import com.buildplan.preview.photos.PhotoPanel
import com.buildplan.preview.photos.PhotoPlace
import com.buildplan.preview.photos.newestFirst
import com.buildplan.preview.photos.PhotoSave
import com.buildplan.preview.photos.PhotoStore
import com.buildplan.preview.photos.PhotoTurn
import com.buildplan.preview.photos.Rectify
import com.buildplan.preview.photos.Spot
import com.buildplan.preview.photos.WallFace
import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.scene.ModelScene
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the last change to the photos was, for the notice that leaves by itself. */
sealed interface PhotoNotice {
    data class Importing(val done: Int, val of: Int) : PhotoNotice
    data class Added(val count: Int) : PhotoNotice
    data class Deleted(val photo: HousePhoto, val index: Int) : PhotoNotice
    data class NotAdded(val reason: ImportResult.Failed, val count: Int) : PhotoNotice
    data class SaveFailed(val full: Boolean) : PhotoNotice
    data object NoCamera : PhotoNotice
    data object Hung : PhotoNotice
}

/** Why the photos of the open house are not simply all there. */
enum class PhotoTrouble { REBUILT, DROPPED, UNSUPPORTED, UNREADABLE }

/** What of the photos stands over the house now: one thing at a time. */
sealed interface PhotoPlaceShown {
    /** [among]: what a swipe turns to, in this order. */
    data class Open(val id: String, val among: List<String>, val telling: Boolean = false, val from: PhotoPlaceShown? = null) : PhotoPlaceShown
    data object Overview : PhotoPlaceShown
    data class Through(val id: String) : PhotoPlaceShown
}

/** Where a badge stands on the house, and for whom. */
class PhotoPin(val objectId: String, val at: Vec3, val count: Int)

/** A photo straightened onto its wall, ready to be laid there. */
class ThroughWall(val photo: HousePhoto, val face: WallFace, val picture: Bitmap, val height: Double) {
    /** A place counted on the photo, where the model has it. */
    fun onFace(p: Spot): Spot = Spot(p.x * (photo.frame?.toModel ?: 1.0), p.y - (photo.frame?.floorRiseM ?: 0.0))
}

/**
 * The open house's photos for the screens, in the manner of [CostsViewModel]: one book, bound to the house, changed on
 * the main thread and written off it, one write at a time. Pictures come and go off the main thread as well.
 */
class PhotosViewModel(application: Application) : AndroidViewModel(application) {
    private val store = PhotoStore(File(application.filesDir, "photos"))
    private val desk = CaptureDesk(File(application.filesDir, "photo-camera"))
    private val prefs = application.getSharedPreferences("photos", Context.MODE_PRIVATE)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(1)

    var book: PhotoBook? by mutableStateOf(null)
        private set
    var trouble: PhotoTrouble? by mutableStateOf(null)
        private set
    var readOnly by mutableStateOf(false)
        private set
    var notice: PhotoNotice? by mutableStateOf(null)
        private set
    var shown: PhotoPlaceShown? by mutableStateOf(null)
        private set
    /** The photo waiting for the owner to hold the element it should hang on. */
    var moving: String? by mutableStateOf(null)
        private set
    var pins: List<PhotoPin> by mutableStateOf(emptyList())
        private set
    var pinsOn by mutableStateOf(prefs.getBoolean(KEY_PINS, false))
        private set
    /** The photos with marked corners, straightened, each for the piece of wall it was taken of; none while they are not to be seen on the house. */
    internal var laid: List<com.buildplan.preview.render.LaidPhoto> by mutableStateOf(emptyList())
        private set
    var through: ThroughWall? by mutableStateOf(null)
        private set

    val enabled: Boolean get() = book != null

    private var scene: ModelScene? = null
    private var binding: Job? = null
    /** The last book known to be on the disk: a picture goes only when that no longer names it. */
    private var saved: PhotoBook? = null
    /** Pictures brought in and not yet in a saved record: not rubbish. */
    private val fresh = HashSet<String>()

    /** The open house changed, or was edited: its photos stay, and are looked for on the walls it has now. */
    fun bind(next: ModelScene?, development: Boolean, liveKeys: Set<String>) {
        val house = next?.takeIf { !development }?.let { HouseId.of(it) }
        if (next === scene) return
        val same = next != null && house != null && book?.sceneKey == next.key && book?.houseId == house
        scene = next
        synchronized(faces) { faces.clear() }
        if (same) {
            placePins()
            (shown as? PhotoPlaceShown.Through)?.let { showThrough(it.id) }
            return
        }
        binding?.cancel()
        say(null)
        book = null; saved = null; trouble = null; readOnly = false; shown = null; moving = null; through = null; pins = emptyList(); laying?.cancel(); laid = emptyList()
        if (next == null || house == null) return
        binding = viewModelScope.launch {
            val keep = fresh.toSet()
            val found = withContext(io) {
                store.adopt(next.key, house, liveKeys)
                store.load(next.key, house).also { load ->
                    if (load is PhotoLoad.Loaded && load.dropped == 0) store.sweep(load.book, keep)
                }
            }
            val empty = PhotoBook(house, next.key)
            when (found) {
                PhotoLoad.Missing -> book = empty
                is PhotoLoad.Loaded -> { if (found.dropped > 0) trouble = PhotoTrouble.DROPPED; saved = found.book; book = found.book }
                is PhotoLoad.Rebuilt -> { trouble = PhotoTrouble.REBUILT; book = found.book }
                is PhotoLoad.Unsupported -> { trouble = PhotoTrouble.UNSUPPORTED; readOnly = true; book = empty }
                is PhotoLoad.Unreadable -> { trouble = PhotoTrouble.UNREADABLE; readOnly = true; book = empty }
            }
            placePins()
            // A photo was being taken when the phone ended this app: it is here, whole, and belongs somewhere.
            if (withContext(io) { desk.taken() } != null) finishCapture(true)
        }
    }

    // ---- adding ------------------------------------------------------------------------------------------------

    /** Where the camera should write, or null when it cannot; said to the owner here. */
    fun beginCapture(place: PhotoPlace): Uri? {
        val b = book ?: return null
        if (readOnly) return null
        return try {
            val (_, file) = desk.begin(b.sceneKey, b.houseId.value, place)
            androidx.core.content.FileProvider.getUriForFile(getApplication(), "${getApplication<Application>().packageName}.photos", file)
        } catch (e: IOException) {
            say(PhotoNotice.NotAdded(if (PhotoStore.isFull(getApplication<Application>().filesDir) || PhotoStore.saysFull(e)) ImportResult.Failed.FULL else ImportResult.Failed.UNREADABLE, 1))
            null
        }
    }

    fun noCamera() {
        viewModelScope.launch(io) { desk.clear() }
        say(PhotoNotice.NoCamera)
    }

    /** The camera has closed. The picture may belong to a house that is not open any more; it goes there all the same. */
    fun finishCapture(taken: Boolean) {
        val bound = binding
        viewModelScope.launch {
            // Told by the system before the house is read: the book first, then its new photo.
            bound?.join()
            val pending = withContext(io) { if (taken) desk.written() else null.also { desk.clear() } } ?: return@launch
            say(PhotoNotice.Importing(0, 1))
            val result = withContext(io) {
                PhotoImport.run(store.folder(pending.sceneKey)) { desk.file(pending).inputStream() }
            }
            binding?.join()
            when (result) {
                is ImportResult.Failed -> {
                    say(PhotoNotice.NotAdded(result, 1))
                    // On a full phone the camera's file waits, and is tried again at the next start.
                    if (result != ImportResult.Failed.FULL) withContext(io) { desk.clear() }
                }
                is ImportResult.Done -> {
                    val kept = if (book?.sceneKey == pending.sceneKey) {
                        hang(listOf(result.picture), pending.place)?.join()
                        saved?.photo(result.picture.id) != null
                    } else withContext(io) { hangElsewhere(pending.sceneKey, HouseId(pending.houseId), result.picture, pending.place) }.also { say(if (it) PhotoNotice.Added(1) else PhotoNotice.SaveFailed(false)) }
                    // Only once the record names the picture is the camera's own file let go.
                    if (kept) withContext(io) { desk.clear() }
                }
            }
        }
    }

    private fun hangElsewhere(key: String, house: HouseId, picture: ImportedPicture, place: PhotoPlace): Boolean {
        val there = when (val l = store.load(key, house)) {
            PhotoLoad.Missing -> PhotoBook(house, key)
            is PhotoLoad.Loaded -> l.book
            is PhotoLoad.Rebuilt -> l.book.remove(picture.id)
            is PhotoLoad.Unsupported, is PhotoLoad.Unreadable -> return false
        }
        return store.save(there.add(photoOf(picture, place))) is PhotoSave.Saved
    }

    /** [key] and [house] are of the house that was open when the picker was; it may not be read yet, or any more. */
    fun add(uris: List<Uri>, place: PhotoPlace, key: String, house: String) {
        if (uris.isEmpty() || key.isBlank() || house.isBlank() || readOnly && book?.sceneKey == key) return
        val folder = store.folder(key)
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            val done = ArrayList<ImportedPicture>()
            var failed: ImportResult.Failed? = null
            var lost = 0
            for ((i, uri) in uris.withIndex()) {
                say(PhotoNotice.Importing(i, uris.size))
                when (val r = withContext(io) { PhotoImport.run(folder) { resolver.openInputStream(uri) } }) {
                    is ImportResult.Done -> { fresh += r.picture.file.name; done += r.picture }
                    is ImportResult.Failed -> { failed = r; lost++ }
                }
                if (failed == ImportResult.Failed.FULL) { lost = uris.size - done.size; break }
            }
            // A house being read at this moment is read first: its book would not know of these.
            binding?.join()
            if (book?.sceneKey != key) {
                withContext(io) { done.forEach { hangElsewhere(key, HouseId(house), it, place) } }
                say(null)
                return@launch
            }
            val trouble = failed?.let { PhotoNotice.NotAdded(it, lost) }
            if (done.isNotEmpty()) hang(done, place, trouble ?: PhotoNotice.Added(done.size)) else say(trouble)
        }
    }

    private fun photoOf(p: ImportedPicture, place: PhotoPlace) = HousePhoto(p.id, p.file.name, p.width, p.height, p.takenAtMs, System.currentTimeMillis(), place)

    private fun hang(pictures: List<ImportedPicture>, place: PhotoPlace, n: PhotoNotice? = null): Job? {
        val b = book ?: return null
        val next = pictures.fold(b) { sum, p -> sum.add(photoOf(p, place)) }
        // One photo is told about at once, while the owner still stands before the wall; that says enough.
        val one = pictures.size == 1
        return commit(next, n.takeUnless { one && it is PhotoNotice.Added }).also { if (one) open(pictures[0].id, telling = true) }
    }

    // ---- changing ----------------------------------------------------------------------------------------------

    fun change(id: String, edit: (HousePhoto) -> HousePhoto) {
        val b = book ?: return
        if (readOnly || b.photo(id) == null) return
        val next = b.change(id, edit)
        if (next != b) commit(next, null)
    }

    fun frame(id: String, frame: PhotoFrame?) = change(id) { it.framed(frame) }

    fun delete(id: String) {
        val b = book ?: return
        val index = b.photos.indexOfFirst { it.id == id }
        if (readOnly || index < 0) return
        commit(b.remove(id), PhotoNotice.Deleted(b.photos[index], index))
        val at = shown as? PhotoPlaceShown.Open ?: return
        val rest = at.among - id
        shown = if (rest.isEmpty()) at.from else at.copy(id = rest[at.among.indexOf(id).coerceIn(0, rest.size - 1)], among = rest, telling = false)
    }

    fun retrySave() { book?.let { commit(it, null) } }

    fun consumeNotice(n: PhotoNotice) { if (notice === n) say(null) }

    /** The picture of a deleted photo goes once the record without it has been written. */
    private fun say(n: PhotoNotice?) {
        val before = notice
        notice = n
        val gone = (before as? PhotoNotice.Deleted)?.photo ?: return
        val b = book ?: return
        val file = store.picture(b.sceneKey, gone.file)
        viewModelScope.launch {
            val kept = withContext(io) { saved.let { it == null || it.photo(gone.id) != null } } || book?.photo(gone.id) != null
            if (!kept) withContext(io) { file.delete() }
        }
    }

    private fun commit(next: PhotoBook, n: PhotoNotice?): Job {
        val before = book
        book = next
        say(null)
        if (before?.photos?.map { it.place to it.frame } != next.photos.map { it.place to it.frame }) placePins()
        return viewModelScope.launch {
            val result = withContext(io) { store.save(next).also { if (it is PhotoSave.Saved) saved = next } }
            if (result is PhotoSave.Saved) next.photos.forEach { fresh -= it.file }
            if (book === next) (if (result is PhotoSave.Failed) PhotoNotice.SaveFailed(result.full) else n)?.let(::say)
        }
    }

    // ---- looking -----------------------------------------------------------------------------------------------

    fun open(id: String, among: List<String>? = null, telling: Boolean = false) {
        val b = book ?: return
        val p = b.photo(id) ?: return
        val from = shown.takeIf { it is PhotoPlaceShown.Overview }
        through = null
        shown = PhotoPlaceShown.Open(id, among ?: p.place.objectId?.let { o -> b.of(o).map { it.id } } ?: listOf(id), telling, from)
    }

    /** The photo a swipe has come to. */
    fun turnedTo(id: String) {
        val at = shown as? PhotoPlaceShown.Open ?: return
        if (at.id != id && id in at.among) shown = at.copy(id = id, telling = false)
    }

    fun told() { (shown as? PhotoPlaceShown.Open)?.let { shown = it.copy(telling = false) } }
    fun tell() { (shown as? PhotoPlaceShown.Open)?.let { shown = it.copy(telling = true) } }
    fun overview() { shown = PhotoPlaceShown.Overview }

    fun close() {
        shown = (shown as? PhotoPlaceShown.Open)?.from
        through = null
    }

    fun closeAll() { shown = null; through = null; moving = null }

    fun startMoving(id: String) { moving = id; shown = null }
    fun stopMoving() { moving = null }

    fun hangOn(place: PhotoPlace) {
        val id = moving ?: return
        moving = null
        val before = book?.photo(id) ?: return
        if (before.place == place) return
        viewModelScope.launch {
            rehang(id, place)
            say(PhotoNotice.Hung)
            open(id)
        }
    }

    /** It shows another wall, or the other side of this one: the marks and lines stay on the photo and count from there. */
    suspend fun rehang(id: String, place: PhotoPlace) {
        val face = faceOf(place)
        change(id) { p -> p.frame?.let { p.copy(place = place).framed(it.on(face)) } ?: p.copy(place = place) }
    }

    fun showPins(on: Boolean) {
        pinsOn = on
        prefs.edit().putBoolean(KEY_PINS, on).apply()
        layPhotos()
    }

    // ---- the walls ---------------------------------------------------------------------------------------------

    private val faces = HashMap<String, List<WallFace>>()

    /** The faces of a wall as the house stands now; worked out once, off the main thread. */
    suspend fun facesOf(objectId: String?): List<WallFace> {
        val s = scene ?: return emptyList()
        val o = s.objectById(objectId) ?: return emptyList()
        synchronized(faces) { faces[o.id] }?.let { return it }
        val made = withContext(Dispatchers.Default) { WallFace.of(o, s) }
        if (scene === s) synchronized(faces) { faces[o.id] = made }
        return made
    }

    suspend fun faceOf(p: PhotoPlace): WallFace? = facesOf(p.objectId).let { all -> WallFace.match(all, p.side, p.roomId, p.facingDeg) ?: all.singleOrNull() }

    private var laying: Job? = null

    /**
     * Spread the photos over their walls (OWNER, 1434), the newest first and each as soon as it is ready. What has not
     * changed keeps the object it had, and so its place on the card. Where two cover each other the newer one is seen.
     */
    private fun layPhotos() {
        laying?.cancel()
        val b = book
        if (!pinsOn || b == null) { laid = emptyList(); return }
        laying = viewModelScope.launch {
            val before = laid
            val made = ArrayList<com.buildplan.preview.render.LaidPhoto>()
            val taken = ArrayList<PhotoPanel>()
            for (p in b.photos.newestFirst()) {
                if (made.size == MOST_LAID) break
                val frame = p.frame?.takeIf { it.placed } ?: continue
                val face = faceOf(p.place) ?: continue
                val panel = PhotoPanel.of(frame, face) ?: continue
                if (taken.any { it.covers(panel) }) continue
                taken += panel
                made += before.firstOrNull { it.photoId == p.id && it.panel == panel } ?: spread(p, panel) ?: continue
                laid = made.toList() + before.filter { old -> made.none { it.photoId == old.photoId } && b.photo(old.photoId)?.frame != null }
            }
            laid = made
        }
    }

    private suspend fun spread(p: HousePhoto, panel: PhotoPanel): com.buildplan.preview.render.LaidPhoto? {
        val ruler = p.ruler() ?: return null
        val picture = picture(p, LAID) ?: return null
        return withContext(Dispatchers.Default) {
            val pixels = IntArray(picture.width * picture.height)
            picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
            val job = this
            val straight = Rectify.of(pixels, picture.width, picture.height, ruler, panel.left, panel.right, panel.bottom, panel.top, LAID) { !job.isActive } ?: return@withContext null
            ensureActive()
            com.buildplan.preview.render.LaidPhoto(p.id, p.place.objectId ?: return@withContext null, panel, Bitmap.createBitmap(straight.pixels, straight.width, straight.height, Bitmap.Config.ARGB_8888))
        }
    }

    private var pinning: Job? = null
    private fun placePins() {
        val b = book ?: return
        val s = scene ?: return
        layPhotos()
        pinning?.cancel()
        pinning = viewModelScope.launch {
            pins = b.photos.groupBy { it.place.objectId }.mapNotNull { (id, photos) ->
                val o = s.objectById(id)?.takeIf { it.hasGeometry } ?: return@mapNotNull null
                val p = photos.newest()
                val face = faceOf(p.place)
                val at = face?.let { f ->
                    val middle = p.frame?.takeIf { it.placed }?.let { Spot((it.left!! + it.widthM / 2) * it.toModel, it.bottom!! - it.floorRiseM + it.heightM / 2) }
                    f.point(middle ?: Spot(f.width / 2, (f.height ?: minOf(f.reach, 2.6)) / 2), 0.05)
                } ?: o.bounds.center
                PhotoPin(o.id, at, photos.size)
            }
        }
    }

    private fun List<HousePhoto>.newest() = maxBy { it.shownAtMs }

    private var straightening: Job? = null

    /** Lay the photo on its wall. False when it is not marked, or its wall is gone. */
    fun showThrough(id: String) {
        val p = book?.photo(id) ?: return
        straightening?.cancel()
        shown = PhotoPlaceShown.Through(id)
        straightening = viewModelScope.launch {
            val made = straighten(p)
            if (shown != PhotoPlaceShown.Through(id)) return@launch
            if (made == null) { shown = null; through = null } else through = made
        }
    }

    private suspend fun straighten(p: HousePhoto): ThroughWall? {
        val ruler = p.ruler()?.takeIf { it.frame.placed } ?: return null
        val face = faceOf(p.place) ?: return null
        val picture = picture(p, SHARP) ?: return null
        return withContext(Dispatchers.Default) {
            val rise = p.frame?.floorRiseM ?: 0.0
            val height = maxOf(face.height ?: 0.0, p.frame!!.let { (it.bottom ?: 0.0) - rise + it.heightM }).coerceAtMost(maxOf(face.reach, 0.5))
            val pixels = IntArray(picture.width * picture.height)
            picture.getPixels(pixels, 0, picture.width, 0, 0, picture.width, picture.height)
            val job = this
            val straight = Rectify.of(pixels, picture.width, picture.height, ruler, 0.0, face.width / ruler.frame.toModel, rise, rise + height, STRAIGHT) { !job.isActive } ?: return@withContext null
            ensureActive()
            ThroughWall(p, face, Bitmap.createBitmap(straight.pixels, straight.width, straight.height, Bitmap.Config.ARGB_8888), height)
        }
    }

    // ---- pictures ---------------------------------------------------------------------------------------------

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    fun cached(p: HousePhoto, side: Int): Bitmap? = cache.get("${p.file}@$side")

    /** The picture, at least [side] pixels long where it has as many; null when the file is gone or broken. */
    suspend fun picture(p: HousePhoto, side: Int): Bitmap? {
        val key = "${p.file}@$side"
        cache.get(key)?.let { return it }
        val file = store.picture(book?.sceneKey ?: return null, p.file)
        return withContext(Dispatchers.IO) {
            try {
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
                    inSampleSize = PhotoTurn.sample(p.width, p.height, side)
                    if (side <= THUMB) inPreferredConfig = Bitmap.Config.RGB_565
                })
            } catch (_: OutOfMemoryError) {
                null
            }
        }?.also { cache.put(key, it) }
    }

    override fun onCleared() {
        cache.evictAll()
    }

    companion object {
        private const val KEY_PINS = "onHouse"
        private const val CACHE_BYTES = 72 * 1024 * 1024
        /** A picture in a row, one filling the screen, and one under a lens. */
        const val THUMB = 320
        const val SCREEN = 1500
        const val SHARP = 3000
        /** The long side of a photo laid on a wall, pixels. */
        private const val STRAIGHT = 1400
        /** The longer side of a photo lying on its wall, pixels, and how many lie there at once: a hundred megabytes at most. */
        private const val LAID = 1024
        private const val MOST_LAID = 24
    }
}
