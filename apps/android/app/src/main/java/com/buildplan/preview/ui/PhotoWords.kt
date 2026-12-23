package com.buildplan.preview.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.buildplan.preview.PRODUCT_LOCALE
import com.buildplan.preview.R
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.photos.FaceOpening
import com.buildplan.preview.photos.HousePhoto
import com.buildplan.preview.photos.LineKind
import com.buildplan.preview.photos.MarkProblem
import com.buildplan.preview.photos.OpeningDistance
import com.buildplan.preview.photos.PhotoKind
import com.buildplan.preview.photos.PhotoReading
import com.buildplan.preview.photos.PhotoSide
import com.buildplan.preview.photos.WallFace
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/** The open house's photos and what its rooms are called, for anything on the workspace that shows a photo. */
internal class HousePhotos(val photos: PhotosViewModel, val scene: ModelScene, val choices: CostTargetChoices, val actions: PhotoActions)

/** The ways out to the system: its camera and its picker. */
internal class PhotoActions(val take: (com.buildplan.preview.photos.PhotoPlace) -> Unit, val pick: (com.buildplan.preview.photos.PhotoPlace) -> Unit)

internal val LocalHousePhotos = staticCompositionLocalOf<HousePhotos?> { null }

/** Distances on a wall, in the words of someone holding a tape measure: whole centimetres, metres from three up. */
internal object PhotoDistance {
    fun text(m: Double): String {
        val cm = (abs(m) * 100).roundToInt()
        return if (cm < 300) "$cm cm" else String.format(PRODUCT_LOCALE, "%.2f m", cm / 100.0)
    }

    /** A distance and what it is counted from: the number stands large, the words under it. */
    data class Figure(val metres: Double, @StringRes val words: Int)

    /** One line of words with the numbers in them. */
    data class Said(@StringRes val words: Int, val numbers: List<Double>)

    fun corner(r: PhotoReading, placed: Boolean): Figure = Figure(r.fromCorner, when {
        // The nearer corner is behind the place touched: it is off the end of the wall.
        r.fromCorner < -BEYOND -> if (placed) R.string.photo_past_corner else R.string.photo_past_marks
        r.nearLeft -> if (placed) R.string.photo_from_left else R.string.photo_from_left_marks
        else -> if (placed) R.string.photo_from_right else R.string.photo_from_right_marks
    })

    fun floor(r: PhotoReading, placed: Boolean): Figure = Figure(r.fromFloor, when {
        r.fromFloor < -BEYOND -> if (placed) R.string.photo_under_floor else R.string.photo_under_marks
        else -> if (placed) R.string.photo_from_floor else R.string.photo_from_bottom_marks
    })

    /** "18 cm w prawo od okna", "10 cm nad drzwiami", both when it is off the corner. */
    fun opening(d: OpeningDistance): Said {
        val door = d.opening.kind == "door"
        val window = d.opening.kind == "window"
        fun pick(w: Int, dr: Int, o: Int) = if (window) w else if (door) dr else o
        val beside = abs(d.across) >= CENTIMETRE
        val over = abs(d.up) >= CENTIMETRE
        return when {
            !beside && !over -> Said(pick(R.string.photo_in_window, R.string.photo_in_door, R.string.photo_in_opening), emptyList())
            !over -> Said(
                if (d.across > 0) pick(R.string.photo_right_of_window, R.string.photo_right_of_door, R.string.photo_right_of_opening)
                else pick(R.string.photo_left_of_window, R.string.photo_left_of_door, R.string.photo_left_of_opening), listOf(d.across))
            !beside -> Said(
                if (d.up > 0) pick(R.string.photo_over_window, R.string.photo_over_door, R.string.photo_over_opening)
                else pick(R.string.photo_under_window, R.string.photo_under_door, R.string.photo_under_opening), listOf(d.up))
            else -> Said(
                when {
                    d.across > 0 && d.up > 0 -> pick(R.string.photo_right_over_window, R.string.photo_right_over_door, R.string.photo_right_over_opening)
                    d.across > 0 -> pick(R.string.photo_right_under_window, R.string.photo_right_under_door, R.string.photo_right_under_opening)
                    d.up > 0 -> pick(R.string.photo_left_over_window, R.string.photo_left_over_door, R.string.photo_left_over_opening)
                    else -> pick(R.string.photo_left_under_window, R.string.photo_left_under_door, R.string.photo_left_under_opening)
                }, listOf(d.across, d.up))
        }
    }

    /** A drawn line so near that the error of the numbers may put the drill into it. */
    fun danger(r: PhotoReading): Boolean = r.line?.let { it.distance <= r.error + CLEAR } == true

    private const val BEYOND = 0.02
    private const val CENTIMETRE = 0.005
    /** What an electrician keeps from a cable besides. */
    private const val CLEAR = 0.05
}

@Composable
internal fun PhotoDistance.Said.text(): String = when (numbers.size) {
    0 -> stringResource(words)
    1 -> stringResource(words, PhotoDistance.text(numbers[0]))
    else -> stringResource(words, PhotoDistance.text(numbers[0]), PhotoDistance.text(numbers[1]))
}

@StringRes
internal fun PhotoKind.label(): Int = when (this) {
    PhotoKind.ELECTRIC -> R.string.photo_kind_electric
    PhotoKind.WATER -> R.string.photo_kind_water
    PhotoKind.HEATING -> R.string.photo_kind_heating
    PhotoKind.VENT -> R.string.photo_kind_vent
    PhotoKind.STRUCTURE -> R.string.photo_kind_structure
    PhotoKind.OTHER -> R.string.photo_kind_other
}

@StringRes
internal fun LineKind.label(): Int = when (this) {
    LineKind.ELECTRIC -> R.string.photo_line_electric
    LineKind.WATER -> R.string.photo_line_water
    LineKind.DRAIN -> R.string.photo_line_drain
    LineKind.HEATING -> R.string.photo_line_heating
    LineKind.VENT -> R.string.photo_line_vent
    LineKind.DATA -> R.string.photo_line_data
    LineKind.OTHER -> R.string.photo_line_other
}

/** Told apart by the word beside the line first; the colour only helps the eye along it. Mint stays the measure's. */
internal fun LineKind.colour(): Color = when (this) {
    LineKind.ELECTRIC -> Color(0xFFFFC94D)
    LineKind.WATER -> Color(0xFF62B8FF)
    LineKind.DRAIN -> Color(0xFFD2A679)
    LineKind.HEATING -> Color(0xFFFF8A65)
    LineKind.VENT -> Color(0xFFC9BBFF)
    LineKind.DATA -> Color(0xFFF495D2)
    LineKind.OTHER -> Color(0xFFF2F4F6)
}

@StringRes
internal fun MarkProblem.words(): Int = when (this) {
    MarkProblem.CROSSED -> R.string.photo_marks_crossed
    MarkProblem.TOO_SMALL -> R.string.photo_marks_small
    MarkProblem.IN_LINE -> R.string.photo_marks_line
    MarkProblem.OUTSIDE -> R.string.photo_marks_outside
}

/** "12 maja 2026" — or the day it was added, said as such, when the picture does not know when it was taken. */
internal fun photoDay(ms: Long): String = DateTimeFormatter.ofPattern("d MMMM yyyy", PRODUCT_LOCALE).format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

@Composable
internal fun photoWhen(p: HousePhoto): String = p.takenAtMs?.let { photoDay(it) } ?: stringResource(R.string.photo_added_day, photoDay(p.addedAtMs))

/** A room by the best name there is: the owner's, the published table's, its area. */
@Composable
internal fun HousePhotos.roomName(roomId: String): String {
    LocalOwnerNames.current[roomId]?.let { return it }
    choices.plan.region(roomId)?.let { return regionLabel(it, choices, short = true) }
    return scene.objectById(roomId)?.let { elementTitle(it) } ?: stringResource(R.string.photo_room_gone)
}

@Composable
internal fun HousePhotos.sideName(side: PhotoSide?, roomId: String?): String? = when (side) {
    PhotoSide.ROOM -> roomId?.let { roomName(it) }
    PhotoSide.OUTSIDE -> stringResource(R.string.photo_side_outside)
    PhotoSide.UNNAMED -> stringResource(R.string.photo_side_other)
    null -> null
}

@Composable
internal fun HousePhotos.faceName(f: WallFace): String = sideName(f.side, f.roomId).orEmpty()

/** What an element is and where, in one line: the only words left if the house later loses it. */
@Composable
internal fun HousePhotos.placeWords(o: SceneObject): String =
    listOfNotNull(if (o.kind == "room") roomName(o.id) else elementTitle(o), storeyOf(scene, o)?.let { storeyText(it) }).joinToString(", ")

/** The head of an open photo: its element as the house has it now, or as it was called when it had it. */
@Composable
internal fun HousePhotos.titleOf(p: HousePhoto): String {
    val o = scene.objectById(p.place.objectId)
    val name = if (o != null) (if (o.kind == "room") roomName(o.id) else elementTitle(o)) else stringResource(R.string.photo_loose)
    return listOfNotNull(name, if (o == null) null else sideName(p.place.side, p.place.roomId)).joinToString(", ")
}

/** "Okno 120 × 140 cm": two windows of a wall are told apart by their size. */
@Composable
internal fun openingWords(o: FaceOpening): String {
    fun cm(m: Double) = (m * 100).roundToInt().toString()
    return stringResource(when (o.kind) {
        "window" -> R.string.photo_ref_window
        "door" -> R.string.photo_ref_door
        else -> R.string.photo_ref_opening
    }, cm(o.width), cm(o.height))
}
