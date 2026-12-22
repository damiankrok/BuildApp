package com.buildplan.preview.photos

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** What the four marks stand on, and so how well their distances are known. */
enum class FrameSource {
    /** The wall itself, its size from the model. */
    WALL,
    /** A window or a door in it, its size and place from the model. */
    OPENING,
    /** A rectangle the owner measured. */
    TYPED,
}

/**
 * Four marks on a photo and the rectangle they are the corners of. Metres on the wall count from its left corner and
 * from its floor; a rectangle whose place on the wall is not known ([left] or [bottom] null) counts from its own.
 */
data class PhotoFrame(
    /** Left top, right top, right bottom, left bottom; fractions of the photo's width and height. */
    val corners: List<Spot>,
    val widthM: Double,
    val heightM: Double,
    val left: Double?,
    val bottom: Double?,
    val source: FrameSource,
    /** The window or door, for [FrameSource.OPENING]. */
    val openingId: String? = null,
    /** How much higher the finished floor lies than the floor in the photo: photos of pipes are older than the screed. */
    val floorRiseM: Double = 0.0,
    /** The wall's length between its corners, as it is counted here; null where the photo is of no wall. */
    val wallM: Double? = null,
    /** The owner took the size with a tape: surer than the model's. */
    val measured: Boolean = false,
    /** What the model said of that length when this was marked; it tells a wall that has been changed since. */
    val spanM: Double? = null,
) {
    /** Whether distances are said from the wall's corner and floor, or only from the rectangle's own edges. */
    val placed: Boolean get() = left != null && bottom != null

    init {
        require(corners.size == Marks.COUNT && corners.all { it.isFinite }) { "a frame has four marks" }
        require(widthM.isFinite() && heightM.isFinite() && widthM in SIZES && heightM in SIZES) { "a frame has a size" }
        require(listOfNotNull(left, bottom, wallM, spanM).all { it.isFinite() && abs(it) <= 200 }) { "a frame has a place" }
        require(floorRiseM.isFinite() && floorRiseM in 0.0..MAX_RISE) { "a floor rises a little" }
    }

    /** From the wall's metres as counted here to the model's: a tape and a drawing never quite agree. */
    val toModel: Double get() = if (wallM != null && spanM != null && wallM > 0) spanM / wallM else 1.0

    /** Whether the wall has another length now than when it was marked. */
    fun stale(face: WallFace?): Boolean = face != null && placed && spanM != null && abs(face.width - spanM) > CHANGED

    /**
     * The same marks for a photo that turns out to show another face. A whole wall takes the new one's size, an opening
     * its place there; what cannot be known any more is let go, never the marks themselves.
     */
    fun on(face: WallFace?): PhotoFrame {
        val o = face?.openings?.firstOrNull { it.objectId == openingId }
        return when {
            face != null && source == FrameSource.WALL -> if (measured) copy(spanM = face.width) else
                copy(widthM = face.width, heightM = face.height?.plus(floorRiseM) ?: heightM, wallM = face.width, spanM = face.width)
            face != null && o != null -> copy(left = o.left, bottom = o.bottom + floorRiseM, wallM = face.width, spanM = face.width)
            else -> copy(source = FrameSource.TYPED, left = null, bottom = null, wallM = null, spanM = null, openingId = null, measured = true)
        }
    }

    companion object {
        val SIZES = 0.05..100.0
        private const val CHANGED = 0.05
        const val MAX_RISE = 0.6
    }
}

/** What a touch on a marked photo says. Metres. */
data class PhotoReading(
    /** On the wall: from its left corner, from the floor as it is in the photo. */
    val at: Spot,
    val fromLeft: Double,
    /** Null where the wall's length is not known. */
    val fromRight: Double?,
    /** From the finished floor. */
    val fromFloor: Double,
    val opening: OpeningDistance?,
    val line: LineDistance?,
    /** The likely error of these numbers, metres, rounded up to a centimetre. */
    val error: Double,
    /** Outside the marks the photo is only guessed at. */
    val outside: Boolean,
) {
    val nearLeft: Boolean get() = fromRight == null || fromLeft <= fromRight
    val fromCorner: Double get() = if (nearLeft) fromLeft else fromRight ?: fromLeft
    /** Too loose to drill by, whatever the numbers say. */
    val loose: Boolean get() = error > LOOSE

    companion object { const val LOOSE = 0.08 }
}

/** The nearest opening: [across] beside it (negative: to its left), [up] over it (negative: under it); both zero inside it. */
data class OpeningDistance(val opening: FaceOpening, val across: Double, val up: Double) {
    val inside: Boolean get() = across == 0.0 && up == 0.0
}

data class LineDistance(val line: PhotoLine, val distance: Double)

/** The marks made ready to measure with: worked out once, then every touch is a few multiplications. */
class PhotoRuler private constructor(
    val frame: PhotoFrame,
    private val toWall: Homography,
    private val toPhoto: Homography,
    /** The same with each mark off by a finger's error, both ways of the photo. */
    private val shaken: List<Homography>,
) {
    fun wall(photo: Spot): Spot? = toWall.map(photo)
    fun photo(wall: Spot): Spot? = toPhoto.map(wall)
    internal fun photoMatrix(): DoubleArray = toPhoto.values()

    /** Where the rectangle's own left bottom corner is. */
    private val left get() = frame.left ?: 0.0
    private val bottom get() = frame.bottom ?: 0.0

    fun read(photo: Spot, openings: List<FaceOpening> = emptyList(), lines: List<PhotoLine> = emptyList()): PhotoReading? {
        val at = wall(photo) ?: return null
        val right = when {
            frame.wallM != null && frame.placed -> frame.wallM - at.x
            !frame.placed -> frame.widthM - at.x
            else -> null
        }
        return PhotoReading(
            at, at.x, right, at.y - frame.floorRiseM,
            // The openings are known from the finished floor, the photo from the floor it shows.
            opening = if (frame.placed) nearest(at, if (frame.floorRiseM == 0.0) openings else openings.map { it.copy(bottom = it.bottom + frame.floorRiseM) }) else null,
            line = lines.mapNotNull { l -> l.distance(at)?.let { LineDistance(l, it) } }.minByOrNull { it.distance },
            error = error(photo, at, min(abs(at.x), right?.let { abs(it) } ?: abs(at.x))),
            outside = at.x < left - EDGE || at.x > left + frame.widthM + EDGE || at.y < bottom - EDGE || at.y > bottom + frame.heightM + EDGE,
        )
    }

    private fun error(photo: Spot, at: Spot, across: Double): Double {
        var sum = 0.0
        for (h in shaken) {
            val p = h.map(photo) ?: return LOST
            val d = hypot(p.x - at.x, p.y - at.y)
            sum += d * d
        }
        // The size of the rectangle is known only so well, and its error grows with the way from the corner.
        val size = if (frame.measured || frame.source == FrameSource.TYPED) TYPED_M else MODEL_M
        val sx = size * across / frame.widthM
        val sy = size * abs(at.y - bottom) / frame.heightM
        sum += sx * sx + sy * sy
        if (frame.source == FrameSource.OPENING) sum += 2 * MODEL_M * MODEL_M
        // A phone's wide lens bends a straight wall, and plaster moves its corners.
        val lens = LENS * max(frame.widthM, frame.heightM)
        sum += lens * lens + PLASTER_M * PLASTER_M
        return (ceil(sqrt(sum) * SURE * 100 - 1e-9) / 100).coerceIn(0.01, LOST)
    }

    companion object {
        /** How far a careful finger misses a corner under the lens, as a share of the photo's long side. */
        private const val FINGER = 0.0028
        private const val MODEL_M = 0.03
        private const val TYPED_M = 0.01
        private const val PLASTER_M = 0.012
        private const val LENS = 0.003
        /** From a usual error to one that is seldom passed. */
        private const val SURE = 1.6
        const val LOST = 9.99
        private const val EDGE = 0.02

        /** Null where the marks fix nothing; [Marks.problem] says why. */
        fun of(frame: PhotoFrame, photoWidth: Int, photoHeight: Int): PhotoRuler? {
            if (photoWidth <= 0 || photoHeight <= 0) return null
            val aspect = photoWidth.toDouble() / photoHeight
            if (Marks.problem(frame.corners, aspect) != null) return null
            val x = frame.left ?: 0.0
            val y = frame.bottom ?: 0.0
            val wall = listOf(Spot(x, y + frame.heightM), Spot(x + frame.widthM, y + frame.heightM), Spot(x + frame.widthM, y), Spot(x, y))
            val h = Homography.of(frame.corners, wall) ?: return null
            val back = h.inverse() ?: return null
            // Turned the right way round for the photo as well: the middle of the rectangle must come back to itself.
            val middle = Spot(x + frame.widthM / 2, y + frame.heightM / 2)
            if (back.map(middle)?.let { h.map(it) }?.let { hypot(it.x - middle.x, it.y - middle.y) < 1e-6 } != true) return null
            val dx = if (aspect >= 1) FINGER else FINGER / aspect
            val dy = if (aspect >= 1) FINGER * aspect else FINGER
            val shaken = (0 until Marks.COUNT).flatMap { i ->
                listOf(Spot(dx, 0.0), Spot(0.0, dy)).mapNotNull { d ->
                    Homography.of(frame.corners.mapIndexed { k, c -> if (k == i) Spot(c.x + d.x, c.y + d.y) else c }, wall)
                }
            }
            return PhotoRuler(frame, h, back, shaken)
        }

        /** The opening whose edge is nearest to [at]. */
        fun nearest(at: Spot, openings: List<FaceOpening>): OpeningDistance? = openings.map { o ->
            OpeningDistance(
                o,
                if (at.x < o.left) at.x - o.left else if (at.x > o.right) at.x - o.right else 0.0,
                if (at.y < o.bottom) at.y - o.bottom else if (at.y > o.top) at.y - o.top else 0.0,
            )
        }.minByOrNull { hypot(it.across, it.up) }

        /**
         * New marks on the same photo: the lines were drawn on the photo, so they stay on it and get new metres. Null
         * where one of them would fall off the wall's plane.
         */
        fun moved(lines: List<PhotoLine>, from: PhotoRuler, to: PhotoRuler): List<PhotoLine> = lines.mapNotNull { l ->
            val points = l.points.mapNotNull { p -> from.photo(p)?.let { to.wall(it) } }
            if (points.size == l.points.size) l.copy(points = points) else null
        }
    }
}
