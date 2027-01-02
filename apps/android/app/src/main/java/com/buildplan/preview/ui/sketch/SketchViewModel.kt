package com.buildplan.preview.ui.sketch

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.buildplan.preview.R
import com.buildplan.preview.edit.EditFiles
import com.buildplan.preview.edit.EditNotice
import com.buildplan.preview.edit.NodeEngine
import com.buildplan.preview.edit.SketchEngineService
import com.buildplan.preview.scene.AnalysisOrigin
import com.buildplan.preview.scene.AnalysisRecord
import com.buildplan.preview.scene.DownloadedScenes
import com.buildplan.preview.scene.SaveResult
import com.buildplan.preview.sketch.SketchAnswer
import com.buildplan.preview.sketch.SketchBuilder
import com.buildplan.preview.sketch.SketchDraft
import com.buildplan.preview.sketch.SketchHand
import com.buildplan.preview.sketch.SketchLevel
import com.buildplan.preview.sketch.SketchPicture
import com.buildplan.preview.sketch.SketchPoint
import com.buildplan.preview.sketch.SketchShapes
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** What the screen waits for. */
enum class SketchWork { READING, BUILDING }

/** What there is to say, once: a string and what it stands in it. */
class SketchWord(val text: Int, val refusal: String? = null)

/** A house built of the sketch; [left]: what the drawing had and the house has not. */
class SketchHouse(val key: String, val left: List<EditNotice>)

/**
 * The house being drawn. The drawing is kept on the disk as it changes, so it is still there after a call, a week or
 * the house built of it; only "Nowy szkic" clears it.
 */
class SketchViewModel(application: Application) : AndroidViewModel(application) {
    private val dir = File(application.filesDir, "sketch")
    private val file = File(dir, "draft.json")
    private fun pictureFile(storey: Int) = File(dir, if (storey == 0) "plan.png" else "plan-$storey.png")
    private val builder = SketchBuilder(NodeEngine.of(application, SketchEngineService::class.java), File(dir, "built"))
    private val scenes = DownloadedScenes(File(application.filesDir, "analyses"), edits = File(application.filesDir, EditFiles.DIR))

    var draft by mutableStateOf(fresh()); private set
    /** The plans' pictures by their storeys. */
    var pictures by mutableStateOf<Map<Int, ImageBitmap>>(emptyMap()); private set
    var working by mutableStateOf<SketchWork?>(null); private set
    var word by mutableStateOf<SketchWord?>(null); private set
    var built by mutableStateOf<SketchHouse?>(null); private set
    /** Grows when the plan is another one altogether: the sheet is laid out anew. */
    var sheet by mutableStateOf(0); private set
    var canUndo by mutableStateOf(false); private set

    private val past = ArrayDeque<SketchDraft>()
    private var saving: Job? = null
    private var job: Job? = null

    init {
        viewModelScope.launch {
            val kept = withContext(Dispatchers.IO) {
                try { if (file.isFile) JSON.decodeFromString<SketchDraft>(file.readText()).takeIf { it.levels.isNotEmpty() && it.levels.all { l -> l.outline.size >= 3 } } else null }
                catch (e: IOException) { null } catch (e: SerializationException) { Log.w(TAG, "the sketch could not be read", e); null } catch (e: IllegalArgumentException) { null }
            } ?: return@launch
            if (past.isNotEmpty()) return@launch
            draft = kept
            sheet++
            pictures = withContext(Dispatchers.IO) { kept.levels.indices.filter { kept.pictureOf(it) != null }.mapNotNull { i -> BitmapFactory.decodeFile(pictureFile(i).path)?.let { i to it.asImageBitmap() } }.toMap() }
        }
    }

    private fun fresh() = SketchDraft(id = "szkic-" + System.currentTimeMillis().toString(36))

    /** [next] in place of the draft. [step]: the owner can go back to what was before it; a drag is one step. */
    fun set(next: SketchDraft, step: Boolean = true) {
        if (next == draft) return
        if (step) remember()
        draft = next
        word = null
        save()
    }

    fun remember() {
        if (past.lastOrNull() == draft) return
        past.addLast(draft)
        if (past.size > 60) past.removeFirst()
        canUndo = true
    }

    fun undo() {
        while (past.isNotEmpty()) {
            val was = past.removeLast()
            canUndo = past.isNotEmpty()
            if (was != draft) { draft = was; save(); return }
        }
    }

    fun level(i: Int, change: (SketchLevel) -> SketchLevel, step: Boolean = true) =
        set(draft.copy(levels = draft.levels.mapIndexed { j, l -> if (j == i) change(l) else l }), step)

    /** The ways between the rooms of storey [i] nobody drew. */
    fun findWays(i: Int) {
        val l = draft.levels[i]
        val next = com.buildplan.preview.sketch.SketchRooms.linked(l)
        if (next != l) level(i, { next })
        word = SketchWord(if (next != l) R.string.sketch_ways_found else R.string.sketch_ways_none)
    }

    fun clear() {
        job?.cancel(); working = null
        past.clear(); canUndo = false
        draft = fresh(); pictures = emptyMap(); word = null
        sheet++
        save()
        viewModelScope.launch(Dispatchers.IO) { for (i in 0..2) pictureFile(i).delete() }
    }

    fun said() { word = null }

    private fun save() {
        saving?.cancel()
        val now = draft
        saving = viewModelScope.launch {
            delay(400)
            withContext(Dispatchers.IO) {
                try {
                    dir.mkdirs()
                    val next = File(dir, "draft.json.new")
                    next.writeText(JSON.encodeToString(SketchDraft.serializer(), now))
                    if (!next.renameTo(file)) throw IOException("the sketch was not put in place")
                } catch (e: IOException) {
                    Log.w(TAG, "the sketch was not kept", e)
                }
            }
        }
    }

    // --- a picture of a plan ----------------------------------------------------------------------------------------

    /** The plan of [storey]; the ground floor's begins a new drawing, a storey above goes on the one there is. */
    fun read(uri: Uri, storey: Int = 0) {
        if (working != null) return
        working = SketchWork.READING
        word = null
        job = viewModelScope.launch {
            try {
                val pixels = File(dir, "plan.rgba")
                val bitmap = withContext(Dispatchers.IO) { try { load(uri).also { keep(it, pixels, storey) } } catch (e: IOException) { Log.w(TAG, "no picture", e); null } catch (e: SecurityException) { null } }
                if (bitmap == null) { word = SketchWord(R.string.sketch_picture_unreadable); return@launch }
                val answer = builder.read(pixels, bitmap.width, bitmap.height)
                remember()
                // what was drawn before can come back, but not on this picture
                for (i in past.indices) past[i] = if (storey == 0) past[i].copy(picture = null) else past[i].copy(levels = past[i].levels.mapIndexed { j, l -> if (j == storey) l.copy(picture = null) else l })
                val proposal = (answer as? SketchAnswer.Done)?.value
                if (storey > 0) {
                    val over = proposal?.over(draft.levels[storey - 1], bitmap.width, bitmap.height)?.takeIf { SketchHand.canStand(it.outline) }
                    if (over != null) { draft = draft.copy(levels = draft.levels.mapIndexed { j, l -> if (j == storey) over.copy(stair = l.stair) else l }); pictures = pictures + (storey to bitmap.asImageBitmap()); save() }
                    word = SketchWord(if (over != null) R.string.sketch_read_over else R.string.sketch_read_over_nothing)
                    withContext(Dispatchers.IO) { pixels.delete() }
                    return@launch
                }
                val on = fresh().copy(name = draft.name)
                val next = proposal?.drawn(on, bitmap.width, bitmap.height)?.takeIf { SketchHand.canStand(it.levels[0].outline) }
                draft = next ?: byHand(on, bitmap)
                pictures = mapOf(0 to bitmap.asImageBitmap())
                word = SketchWord(if (next != null) R.string.sketch_read_done else R.string.sketch_read_nothing)
                sheet++
                save()
                withContext(Dispatchers.IO) { pixels.delete() }
            } finally {
                working = null
            }
        }
    }

    /** Nothing was made out: a plain house in the middle of the picture, to be pulled over the walls. */
    private fun byHand(on: SketchDraft, b: Bitmap): SketchDraft {
        val scale = 18.0 / b.width
        val box = SketchShapes.RECTANGLE
        return on.copy(levels = listOf(SketchLevel(box)), picture = SketchPicture(b.width, b.height, scale, 6 - b.width * scale / 2, 4.5 - b.height * scale / 2))
    }

    private fun load(uri: Uri): Bitmap {
        val drawn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decoded(uri) else decodedBefore28(uri)
        // a plan with a clear background is drawn on white paper
        return Bitmap.createBitmap(drawn.width, drawn.height, Bitmap.Config.ARGB_8888).also { Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(drawn, 0f, 0f, null) } }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decoded(uri: Uri): Bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getApplication<Application>().contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val (w, h) = fitted(info.size.width, info.size.height)
        if (w != info.size.width || h != info.size.height) decoder.setTargetSize(w, h)
    }

    /** The same without the decoder Android 9 brought: brought down to size and turned upright here. */
    private fun decodedBefore28(uri: Uri): Bitmap {
        fun <T> read(use: (InputStream) -> T): T = getApplication<Application>().contentResolver.openInputStream(uri)?.use(use) ?: throw IOException("the picture cannot be opened")
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        read { BitmapFactory.decodeStream(it, null, size) }
        val most = maxOf(size.outWidth, size.outHeight)
        if (most <= 0) throw IOException("not a picture")
        var sample = 1
        while (most / (sample * 2) >= LARGEST) sample *= 2
        val rough = read { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: throw IOException("not a picture")
        val (w, h) = fitted(rough.width, rough.height)
        val turn = when (read { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (turn == 0f && w == rough.width && h == rough.height) return rough
        return Bitmap.createBitmap(rough, 0, 0, rough.width, rough.height, Matrix().apply { postScale(w / rough.width.toFloat(), h / rough.height.toFloat()); postRotate(turn) }, true)
    }

    private fun fitted(w: Int, h: Int): Pair<Int, Int> {
        val most = maxOf(w, h)
        return if (most <= LARGEST) w to h else (w.toLong() * LARGEST / most).toInt().coerceAtLeast(1) to (h.toLong() * LARGEST / most).toInt().coerceAtLeast(1)
    }

    private fun keep(b: Bitmap, pixels: File, storey: Int) {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("no folder for the sketch")
        // ARGB_8888 lies in memory as R, G, B, A
        val all = ByteBuffer.allocate(b.byteCount)
        b.copyPixelsToBuffer(all)
        pixels.writeBytes(all.array())
        pictureFile(storey).outputStream().use { if (!b.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("the picture was not kept") }
    }

    // --- the house --------------------------------------------------------------------------------------------------

    fun build(name: String) {
        if (working != null) return
        working = SketchWork.BUILDING
        word = null
        val now = draft
        job = viewModelScope.launch {
            try {
                when (val a = builder.build(now, name)) {
                    is SketchAnswer.No -> word = SketchWord(R.string.sketch_refused, a.code)
                    SketchAnswer.Broken -> word = SketchWord(R.string.sketch_broken)
                    is SketchAnswer.Done -> {
                        val house = a.value
                        val title = now.name.trim().ifEmpty { name }
                        val record = AnalysisRecord(title = title, label = title, sceneSha256 = house.sceneSha256, sceneContentHash = house.contentHash, candidateHash = "", modelHash = house.modelHash, sourceUrl = "", jobId = now.id,
                            analyzedAt = Instant.now().toString(), qualityL0 = 0, qualityL1 = 0, qualityL2 = 0, unresolvedCount = 0, warningsCount = 0, visionMode = "", origin = if (now.picture != null) AnalysisOrigin.PLAN else AnalysisOrigin.SKETCH)
                        when (val saved = withContext(Dispatchers.IO) { scenes.save(house.scene, house.sceneSha256, record, house.model) }) {
                            is SaveResult.Saved -> built = SketchHouse(saved.entry.key, house.notices)
                            is SaveResult.Rejected -> { Log.w(TAG, "the house was not kept: ${saved.reason}"); word = SketchWord(R.string.sketch_not_kept) }
                        }
                    }
                }
            } finally {
                working = null
            }
        }
    }

    fun stop() { job?.cancel(); working = null }

    fun opened() { built = null }

    private companion object {
        const val TAG = "Sketch"
        /** The longer side a plan is read at: walls are still several pixels thick, and it takes a second or two. */
        const val LARGEST = 1400
        val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }
    }
}
