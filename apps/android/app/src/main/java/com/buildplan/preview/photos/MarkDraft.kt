package com.buildplan.preview.photos

import java.util.Locale
import kotlin.math.roundToInt

/** What the marks are put on: the corners of what. */
sealed interface MarkTarget {
    data object Wall : MarkTarget
    data class Opening(val objectId: String) : MarkTarget
    data object Other : MarkTarget
}

/** What is still missing or wrong before marks can be saved. */
enum class MarkLack { WIDTH, HEIGHT, RISE }

/**
 * The marks being placed: four corners and the size of what they are the corners of, as the owner types it. Plain
 * values; the screen keeps one and replaces it.
 */
data class MarkDraft(
    val corners: List<Spot>,
    val target: MarkTarget,
    /** As typed; metres. Empty where the model does not know and the owner has not said. */
    val width: String,
    val height: String,
    val left: String = "",
    val bottom: String = "",
    /** The floor in the photo is not the finished one yet. */
    val rawFloor: Boolean = false,
    /** Centimetres, as typed. */
    val rise: String = "",
) {
    /** The size of [target] as the model has it, for the fields to start from. */
    fun aimedAt(next: MarkTarget, face: WallFace?): MarkDraft {
        val (w, h) = sizeOf(next, face)
        return copy(target = next, width = w?.let(::metresText).orEmpty(), height = h?.let(::metresText).orEmpty(), left = "", bottom = "")
    }

    private val riseM: Double? get() = if (!rawFloor) 0.0 else rise.trim().replace(',', '.').toDoubleOrNull()?.div(100)?.takeIf { it > 0 && it <= PhotoFrame.MAX_RISE }

    fun lack(): MarkLack? = when {
        size(width) == null -> MarkLack.WIDTH
        size(height) == null -> MarkLack.HEIGHT
        riseM == null -> MarkLack.RISE
        else -> null
    }

    /** Null while something is missing. The marks themselves are judged by [Marks.problem]. */
    fun frame(face: WallFace?): PhotoFrame? {
        val w = size(width) ?: return null
        val h = size(height) ?: return null
        val up = riseM ?: return null
        val (modelW, modelH) = sizeOf(target, face)
        val mine = modelW == null || modelH == null || metresText(modelW) != width.trim() || metresText(modelH) != height.trim()
        return when (val t = target) {
            // From the raw floor the same wall is higher by what will be laid on it; a height taken with a tape already is.
            MarkTarget.Wall -> PhotoFrame(corners, w, if (modelH != null && metresText(modelH) == height.trim()) h + up else h, 0.0, 0.0, FrameSource.WALL, null, up, w, mine, face?.width ?: w)
            is MarkTarget.Opening -> {
                val o = face?.openings?.firstOrNull { it.objectId == t.objectId } ?: return null
                PhotoFrame(corners, w, h, o.left, o.bottom + up, FrameSource.OPENING, o.objectId, up, face.width, mine, face.width)
            }
            MarkTarget.Other -> {
                val x = place(left); val y = place(bottom)
                val placed = x != null && y != null && face != null
                PhotoFrame(corners, w, h, if (placed) x else null, if (placed) y else null, FrameSource.TYPED, null, if (placed) up else 0.0, if (placed) face!!.width else null, true, if (placed) face!!.width else null)
            }
        }
    }

    companion object {
        fun of(photo: HousePhoto, face: WallFace?): MarkDraft {
            val f = photo.frame
            val start = MarkDraft(Marks.START, MarkTarget.Other, "", "")
            if (f == null) return start.aimedAt(if (face != null) MarkTarget.Wall else MarkTarget.Other, face)
            val target = when (f.source) {
                FrameSource.WALL -> MarkTarget.Wall
                FrameSource.OPENING -> f.openingId?.takeIf { id -> face?.openings?.any { it.objectId == id } == true }?.let { MarkTarget.Opening(it) } ?: MarkTarget.Other
                FrameSource.TYPED -> MarkTarget.Other
            }
            // The model's own height is shown without what was added to it for the raw floor.
            val fromModel = target == MarkTarget.Wall && face?.height?.let { kotlin.math.abs(it + f.floorRiseM - f.heightM) < 0.005 } == true
            return MarkDraft(
                f.corners, target, metresText(f.widthM), metresText(if (fromModel) f.heightM - f.floorRiseM else f.heightM),
                if (target == MarkTarget.Other) f.left?.let(::metresText).orEmpty() else "", if (target == MarkTarget.Other) f.bottom?.let(::metresText).orEmpty() else "",
                f.floorRiseM > 0, if (f.floorRiseM > 0) (f.floorRiseM * 100).roundToInt().toString() else "",
            )
        }

        private fun sizeOf(t: MarkTarget, face: WallFace?): Pair<Double?, Double?> = when (t) {
            MarkTarget.Wall -> face?.width to face?.height
            is MarkTarget.Opening -> face?.openings?.firstOrNull { it.objectId == t.objectId }.let { it?.width to it?.height }
            MarkTarget.Other -> null to null
        }

        fun metresText(m: Double): String = String.format(Locale.ROOT, "%.2f", m).replace('.', ',')

        /** "4,1" and "4.10" are metres; nobody has a wall of "410" but in centimetres. */
        fun size(text: String): Double? = number(text)?.takeIf { it in PhotoFrame.SIZES }
        private fun place(text: String): Double? = number(text)?.takeIf { it in 0.0..100.0 }
        private fun number(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }?.let { if (it >= 20) it / 100 else it }
    }
}
