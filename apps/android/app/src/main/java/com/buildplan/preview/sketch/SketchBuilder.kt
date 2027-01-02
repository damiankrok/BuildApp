package com.buildplan.preview.sketch

import com.buildplan.preview.edit.EDIT_JSON
import com.buildplan.preview.edit.EditNotice
import com.buildplan.preview.edit.EngineGone
import com.buildplan.preview.edit.EngineLauncher
import com.buildplan.preview.edit.EngineLink
import com.buildplan.preview.edit.EngineReply
import java.io.File
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

/** The house the engine built of a sketch: the same two files an analysed house comes as. */
class BuiltSketch(val scene: ByteArray, val model: ByteArray, val sceneSha256: String, val contentHash: String, val modelHash: String, val notices: List<EditNotice>)

sealed interface SketchAnswer<out T> {
    class Done<T>(val value: T) : SketchAnswer<T>
    /** The engine says no: its code (`EditWords.refusals`). */
    class No(val code: String) : SketchAnswer<Nothing>
    /** No engine, or it went silent. */
    data object Broken : SketchAnswer<Nothing>
}

/**
 * Houses out of drawings, by the engine that edits them (`packages/editing/src/sketch.ts`, `plan-picture.ts`). An engine
 * of its own for each question: a sketch is built once in a while, and the open house's engine is not disturbed.
 */
class SketchBuilder(private val launcher: EngineLauncher?, private val work: File, private val io: CoroutineContext = Dispatchers.IO) {
    @Serializable
    private class Sketched(val model: String, val scene: String, val sceneSha256: String, val contentHash: String, val modelHash: String = "", val notices: List<EditNotice> = emptyList())

    suspend fun build(draft: SketchDraft, fallbackName: String): SketchAnswer<BuiltSketch> =
        ask("SKETCH", mapOf("sketch" to draft.toJson(fallbackName), "work" to JsonPrimitive(work.absolutePath))) { reply ->
            val s = EDIT_JSON.decodeFromJsonElement<Sketched>(reply.body.getValue("sketched"))
            BuiltSketch(File(s.scene).readBytes(), File(s.model).readBytes(), s.sceneSha256, s.contentHash, s.modelHash, s.notices)
        }

    /** What the picture of a plan draws: [rgba] holds [width] × [height] pixels. Done with null: nothing that is a plan. */
    suspend fun read(rgba: File, width: Int, height: Int): SketchAnswer<PlanProposal?> =
        ask("READ_PLAN", mapOf("picture" to JsonPrimitive(rgba.absolutePath), "width" to JsonPrimitive(width), "height" to JsonPrimitive(height))) { reply ->
            reply.body["read"]?.takeIf { it != JsonNull }?.let { EDIT_JSON.decodeFromJsonElement<PlanProposal>(it) }
        }

    /** An engine that fell is started once more: a phone short of memory takes one away, and rarely twice. */
    private suspend fun <T> ask(op: String, fields: Map<String, JsonElement>, take: (EngineReply) -> T): SketchAnswer<T> =
        once(op, fields, take) ?: once(op, fields, take) ?: SketchAnswer.Broken

    /** Null: the engine fell. */
    private suspend fun <T> once(op: String, fields: Map<String, JsonElement>, take: (EngineReply) -> T): SketchAnswer<T>? = withContext(io) {
        val starter = launcher ?: return@withContext SketchAnswer.Broken
        var link: EngineLink? = null
        try {
            if (!work.isDirectory && !work.mkdirs()) throw IOException("no folder for the sketch")
            link = EngineLink(starter)
            if (link.greeted(START_MS) != PROTOCOL) return@withContext SketchAnswer.Broken
            val reply = link.ask(op, ANSWER_MS, fields)
            val no = reply.refusal
            if (no != null) SketchAnswer.No(no.code) else SketchAnswer.Done(take(reply))
        } catch (e: EngineGone) {
            null
        } catch (e: IOException) {
            SketchAnswer.Broken
        } catch (e: SerializationException) {
            SketchAnswer.Broken
        } catch (e: NoSuchElementException) {
            SketchAnswer.Broken
        } finally {
            withContext(NonCancellable) { link?.end() }
        }
    }

    private companion object {
        const val PROTOCOL = 1
        const val START_MS = 90_000L
        const val ANSWER_MS = 120_000L
    }
}

/** What the engine read off a picture, in its pixels, z up from the lower edge. */
@Serializable
class PlanProposal(val outline: List<SketchPoint>, val partitions: List<SketchWall> = emptyList(), val openings: List<Hole> = emptyList(), val metresPerPixel: Double,
    /** How far the sheet leant on the picture, degrees clockwise; the points are on it set upright. */
    val turned: Double = 0.0) {
    @Serializable
    class Hole(val kind: SketchHole, val at: SketchPoint, val width: Double)

    /** The plan in metres with the house's lower left corner at 0, and its picture under it. */
    fun drawn(on: SketchDraft, width: Int, height: Int): SketchDraft {
        val (level, picture) = storey(width, height)
        return on.copy(levels = listOf(level) + on.levels.drop(1), picture = picture)
    }

    /** The plan of a storey over [below]: as wide as that one where it nearly is, and in the middle of it. */
    fun over(below: SketchLevel, width: Int, height: Int): SketchLevel {
        val (read, sheet) = storey(width, height)
        fun box(l: SketchLevel) = listOf(l.outline.minOf { it.x }, l.outline.maxOf { it.x }, l.outline.minOf { it.z }, l.outline.maxOf { it.z })
        val a = box(below); val b = box(read)
        val by = ((a[1] - a[0]) / (b[1] - b[0])).takeIf { it in 0.75..1.33 } ?: 1.0
        val move = SketchPoint((a[0] + a[1]) / 2 - by * (b[0] + b[1]) / 2, (a[2] + a[3]) / 2 - by * (b[2] + b[3]) / 2)
        fun m(p: SketchPoint) = p * by + move
        return SketchLevel(read.outline.map(::m), read.walls.map { SketchWall(m(it.a), m(it.b), it.thickness?.times(by)) }, read.openings.map { SketchOpening(it.kind, m(it.at), it.width * by) },
            picture = sheet.scaled(by).let { it.copy(x = it.x + move.x, z = it.z + move.z) })
    }

    private fun storey(width: Int, height: Int): Pair<SketchLevel, SketchPicture> {
        val x0 = outline.minOf { it.x }; val z0 = outline.minOf { it.z }
        fun m(p: SketchPoint) = SketchPoint((p.x - x0) * metresPerPixel, (p.z - z0) * metresPerPixel)
        val level = SketchLevel(outline.map(::m), partitions.map { SketchWall(m(it.a), m(it.b), it.thickness?.times(metresPerPixel)) }, openings.map { SketchOpening(it.kind, m(it.at), it.width * metresPerPixel) })
        return SketchRooms.linked(level) to SketchPicture(width, height, metresPerPixel, -x0 * metresPerPixel, -z0 * metresPerPixel, turned)
    }
}
