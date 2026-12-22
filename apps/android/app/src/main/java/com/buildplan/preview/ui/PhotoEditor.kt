package com.buildplan.preview.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.photos.HousePhoto
import com.buildplan.preview.photos.Homography
import com.buildplan.preview.photos.LineKind
import com.buildplan.preview.photos.MarkDraft
import com.buildplan.preview.photos.MarkLack
import com.buildplan.preview.photos.MarkTarget
import com.buildplan.preview.photos.Marks
import com.buildplan.preview.photos.PhotoLine
import com.buildplan.preview.photos.PhotoRuler
import com.buildplan.preview.photos.Spot
import com.buildplan.preview.photos.WallFace
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The marks and the cables: one photo, still, and a finger with a lens over it. */
@Composable
internal fun PhotoEditor(house: HousePhotos, photo: HousePhoto, mode: PhotoMode, onDone: () -> Unit) {
    // A wall's faces take a moment to work out; the fields must not start empty and then fill themselves.
    val faces = house.facesSoon(photo.place.objectId) ?: return
    val face = remember(faces, photo.place) { WallFace.match(faces, photo.place.side, photo.place.roomId, photo.place.facingDeg) ?: faces.singleOrNull() }
    if (mode == PhotoMode.MARKS) MarksEditor(house, photo, faces, face, onDone) else LineEditor(house, photo, onDone)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarksEditor(house: HousePhotos, photo: HousePhoto, faces: List<WallFace>, face: WallFace?, onDone: () -> Unit) {
    // A turned phone keeps the marks where the owner has put them.
    var draft by rememberSaveable(photo.id, face?.side, face?.roomId, stateSaver = DraftSaver) { mutableStateOf(MarkDraft.of(photo, face)) }
    val aspect = photo.width.toDouble() / photo.height
    val problem = Marks.problem(draft.corners, aspect)
    var asked by remember(photo.id) { mutableStateOf(false) }
    val lack = draft.lack()
    PhotoStageLayout(
        head = { PhotoHead(stringResource(R.string.photo_marks_title), null, stringResource(R.string.photo_back), onDone) },
        picture = { m -> MarksPicture(house, photo, draft.corners, problem == null, m) { draft = draft.copy(corners = it) } },
        foot = {
            if (faces.size > 1 && face == null) {
                SideChoice(house, photo, faces)
                return@PhotoStageLayout
            }
            Text(stringResource(problem?.words() ?: when (draft.target) {
                MarkTarget.Wall -> R.string.photo_marks_hint_wall
                is MarkTarget.Opening -> R.string.photo_marks_hint_opening
                MarkTarget.Other -> R.string.photo_marks_hint_other
            }), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = if (problem == null) Palette.InkMuted else Palette.Error, style = MaterialTheme.typography.bodyMedium, minLines = 2)
            if (face != null) {
                val scroll = rememberScrollState()
                Row(Modifier.fillMaxWidth().padding(top = Space.s).fadeContentPastEnd(scroll, alsoBefore = true).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    PillChip(stringResource(R.string.photo_ref_wall), draft.target == MarkTarget.Wall, { draft = draft.aimedAt(MarkTarget.Wall, face) })
                    for (o in face.openings) PillChip(openingWords(o), draft.target == MarkTarget.Opening(o.objectId), { draft = draft.aimedAt(MarkTarget.Opening(o.objectId), face) })
                    PillChip(stringResource(R.string.photo_ref_other), draft.target == MarkTarget.Other, { draft = draft.aimedAt(MarkTarget.Other, face) })
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
                SizeField(draft.width, { draft = draft.copy(width = it) }, stringResource(R.string.photo_width), Modifier.weight(1f), if (asked && lack == MarkLack.WIDTH) stringResource(R.string.photo_size_needed) else null)
                SizeField(draft.height, { draft = draft.copy(height = it) }, stringResource(R.string.photo_height), Modifier.weight(1f), if (asked && lack == MarkLack.HEIGHT) stringResource(R.string.photo_size_needed) else null)
            }
            if (face != null && draft.target == MarkTarget.Other) Row(Modifier.fillMaxWidth().padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
                SizeField(draft.left, { draft = draft.copy(left = it) }, stringResource(R.string.photo_place_left), Modifier.weight(1f), null)
                SizeField(draft.bottom, { draft = draft.copy(bottom = it) }, stringResource(R.string.photo_place_bottom), Modifier.weight(1f), null)
            }
            if (face != null) {
                if (draft.target == MarkTarget.Wall) Text(stringResource(if (face.height == null) R.string.photo_height_unknown else R.string.photo_size_model), Modifier.padding(top = Space.xs), color = Palette.InkMuted, style = MaterialTheme.typography.bodySmall)
                FlowRow(Modifier.fillMaxWidth().padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.l), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    PillChip(stringResource(R.string.photo_raw_floor), draft.rawFloor, { draft = draft.copy(rawFloor = !draft.rawFloor) }, role = androidx.compose.ui.semantics.Role.Checkbox)
                    if (draft.rawFloor) SizeField(draft.rise, { draft = draft.copy(rise = it) }, stringResource(R.string.photo_rise), Modifier.weight(1f), if (asked && lack == MarkLack.RISE) stringResource(R.string.photo_rise_needed) else null)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                LineButton(stringResource(R.string.photo_cancel), onDone, Modifier.weight(1f))
                InkButton(stringResource(R.string.photo_save), {
                    val frame = draft.frame(face)
                    if (frame == null) asked = true else if (problem == null) { house.photos.frame(photo.id, frame); onDone() }
                }, Modifier.weight(1f), enabled = problem == null)
            }
        },
    )
}

@Composable
private fun SizeField(value: String, onChange: (String) -> Unit, caption: String, modifier: Modifier, problem: String?) =
    GlassField(value, { onChange(it.take(8)) }, caption, modifier, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), problem = problem)

@Composable
private fun MarksPicture(house: HousePhotos, photo: HousePhoto, corners: List<Spot>, good: Boolean, modifier: Modifier, onMove: (List<Spot>) -> Unit) {
    val density = LocalDensity.current
    val zoom = remember(photo.id) { PhotoZoom(photo.width, photo.height) }
    zoom.margin = with(density) { 28.dp.toPx() }
    val image = house.picture(photo, PhotosViewModel.SHARP)
    var held by remember { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    var hold by remember { mutableStateOf(Offset.Zero) }
    val now by rememberUpdatedState(corners)
    val move by rememberUpdatedState(onMove)
    val reach = with(density) { 40.dp.toPx() }
    val ring = with(density) { 13.dp.toPx() }
    val haptics = LocalHapticFeedback.current
    val names = listOf(R.string.photo_mark_left_top, R.string.photo_mark_right_top, R.string.photo_mark_right_bottom, R.string.photo_mark_left_bottom).map { stringResource(it) }
    Box(modifier.clipToBounds()) {
        Canvas(Modifier.fillMaxSize().onSizeChanged { zoom.fill(Size(it.width.toFloat(), it.height.toFloat())) }.pointerInput(photo.id) {
            photoTouch(
                zoom,
                grab = { at ->
                    val i = now.indices.minBy { (zoom.screen(now[it]) - at).getDistance() }
                    ((zoom.screen(now[i]) - at).getDistance() < reach).also { if (it) { held = i; hold = zoom.screen(now[i]) - at; haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) } }
                },
                held = false,
                drag = { at, _ ->
                    val i = held
                    if (at != null && i != null) move(now.toMutableList().also { it[i] = Marks.clamp(zoom.photo(at + hold)) }) else held = null
                    finger = at
                },
                tap = {},
                double = { zoom.toggle(it) },
            )
        }) {
            if (image == null) return@Canvas
            val rect = zoom.rect
            drawPhoto(image, rect)
            val at = corners.map(zoom::screen)
            fun grid(way: (Offset) -> Offset) = drawGrid(corners, at.map(way), good) { way(zoom.screen(it)) }
            grid { it }
            at.forEachIndexed { i, p -> drawAim(p, if (good) Palette.Accent else Palette.Error, ring, held == i) }
            val i = held; val f = finger
            if (i != null && f != null) drawLens(image, rect, at[i], f) { way -> grid(way) }
        }
        // For whoever cannot aim a finger: each mark is a thing of its own, moved a hundredth of the photo at a time.
        val ways = listOf(R.string.photo_move_left to Spot(-0.01, 0.0), R.string.photo_move_right to Spot(0.01, 0.0), R.string.photo_move_up to Spot(0.0, -0.01), R.string.photo_move_down to Spot(0.0, 0.01)).map { (r, s) -> stringResource(r) to s }
        for (i in corners.indices) Box(
            Modifier.offset { zoom.screen(now[i]).let { IntOffset((it.x - 24.dp.toPx()).roundToInt(), (it.y - 24.dp.toPx()).roundToInt()) } }.size(Sizes.touch)
                .semantics {
                    contentDescription = names[i]
                    customActions = ways.map { (words, d) -> CustomAccessibilityAction(words) { move(now.toMutableList().also { it[i] = Marks.clamp(Spot(it[i].x + d.x, it[i].y + d.y)) }); true } }
                }.focusable(),
        )
    }
}

/** The rectangle in the photo's own perspective: thirds of it, so a crooked mark shows at once. */
private fun DrawScope.drawGrid(corners: List<Spot>, at: List<Offset>, good: Boolean, screen: (Spot) -> Offset) {
    val edge = Path().apply { moveTo(at[0].x, at[0].y); for (p in at.drop(1)) lineTo(p.x, p.y); close() }
    drawPath(edge, Color.Black, alpha = 0.5f, style = Stroke(4.dp.toPx()))
    drawPath(edge, if (good) Palette.Accent else Palette.Error, style = Stroke(1.6.dp.toPx()))
    if (!good) return
    val h = Homography.of(listOf(Spot(0.0, 0.0), Spot(1.0, 0.0), Spot(1.0, 1.0), Spot(0.0, 1.0)), corners) ?: return
    for (k in 1..2) for ((a, b) in listOf(Spot(k / 3.0, 0.0) to Spot(k / 3.0, 1.0), Spot(0.0, k / 3.0) to Spot(1.0, k / 3.0))) {
        val p = h.map(a)?.let(screen) ?: continue
        val q = h.map(b)?.let(screen) ?: continue
        drawLine(Palette.Accent, p, q, 1.dp.toPx(), alpha = 0.55f)
    }
}

/** Which side of the wall a photo shows, asked in the rooms' names. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.SideChoice(house: HousePhotos, photo: HousePhoto, faces: List<WallFace>) {
    val scope = rememberCoroutineScope()
    val chosen = remember(faces, photo.place) { WallFace.match(faces, photo.place.side, photo.place.roomId, photo.place.facingDeg) }
    Text(stringResource(R.string.photo_side_ask), Modifier.padding(top = Space.s), color = Palette.Ink, style = MaterialTheme.typography.titleSmall)
    FlowRow(Modifier.padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        val names = faces.map { house.faceName(it) }
        // One room on both sides of a wall that ends in it: told apart by number at least.
        faces.forEachIndexed { i, f -> PillChip(if (names.count { it == names[i] } > 1) "${names[i]} ${names.take(i + 1).count { it == names[i] }}" else names[i], f === chosen, {
            if (f !== chosen) scope.launch { house.photos.rehang(photo.id, photo.place.copy(side = f.side, roomId = f.roomId, facingDeg = f.facingDeg)) }
        }) }
    }
}

@Composable
private fun LineEditor(house: HousePhotos, photo: HousePhoto, onDone: () -> Unit) {
    val ruler = remember(photo.frame) { photo.ruler() }
    if (ruler == null) { LaunchedEffect(Unit) { onDone() }; return }
    var kind by rememberSaveable(photo.id) { mutableStateOf(photo.lines.lastOrNull()?.kind ?: LineKind.ELECTRIC) }
    var points by rememberSaveable(photo.id, stateSaver = SpotsSaver) { mutableStateOf<List<Spot>>(emptyList()) }
    fun keep() {
        val line = PhotoLine(UUID.randomUUID().toString(), kind, points)
        house.photos.change(photo.id) { it.copy(lines = it.lines + line) }
        points = emptyList()
    }
    PhotoStageLayout(
        head = { PhotoHead(stringResource(R.string.photo_line_title), null, stringResource(R.string.photo_back), { if (points.size >= 2) keep(); onDone() }) },
        picture = { m -> LinePicture(house, photo, ruler, kind, points, m) { points = it } },
        foot = {
            Text(stringResource(if (points.isEmpty()) R.string.photo_line_hint else R.string.photo_line_hint_on), color = Palette.InkMuted, style = MaterialTheme.typography.bodyMedium, minLines = 2)
            val scroll = rememberScrollState()
            Row(Modifier.fillMaxWidth().padding(top = Space.s).fadeContentPastEnd(scroll, alsoBefore = true).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                for (k in LineKind.entries) PillChip(stringResource(k.label()), k == kind, { kind = k }, dot = k.colour())
            }
            Row(Modifier.fillMaxWidth().padding(top = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                LineButton(stringResource(R.string.photo_line_undo), { points = points.dropLast(1) }, Modifier.weight(1f), enabled = points.isNotEmpty())
                InkButton(stringResource(if (points.size >= 2) R.string.photo_line_done else R.string.photo_line_leave), { if (points.size >= 2) keep() else onDone() }, Modifier.weight(1f))
            }
        },
    )
}

@Composable
private fun LinePicture(house: HousePhotos, photo: HousePhoto, ruler: PhotoRuler, kind: LineKind, points: List<Spot>, modifier: Modifier, onPoints: (List<Spot>) -> Unit) {
    val zoom = remember(photo.id) { PhotoZoom(photo.width, photo.height) }
    val image = house.picture(photo, PhotosViewModel.SHARP)
    var held by remember { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    var hold by remember { mutableStateOf(Offset.Zero) }
    val now by rememberUpdatedState(points)
    val put by rememberUpdatedState(onPoints)
    val density = LocalDensity.current
    val reach = with(density) { 30.dp.toPx() }
    val ring = with(density) { 8.dp.toPx() }
    val old = remember(photo.lines, ruler) { photo.lines.map { it.kind.colour() to it.points.mapNotNull(ruler::photo) } }
    fun wall(at: Offset): Spot? = zoom.photo(at).let { ruler.wall(Spot(it.x.coerceIn(0.0, 1.0), it.y.coerceIn(0.0, 1.0))) }
    val seen = stringResource(R.string.photo_line_picture)
    Canvas(modifier.clipToBounds().fillMaxSize().semantics { contentDescription = seen }.onSizeChanged { zoom.fill(Size(it.width.toFloat(), it.height.toFloat())) }.pointerInput(photo.id, ruler) {
        photoTouch(
            zoom,
            grab = { at ->
                val i = now.indices.minByOrNull { k -> ruler.photo(now[k])?.let { (zoom.screen(it) - at).getDistance() } ?: Float.MAX_VALUE }
                val d = i?.let { k -> ruler.photo(now[k])?.let { zoom.screen(it) - at } }
                (d != null && d.getDistance() < reach).also { if (it) { held = i; hold = d!! } }
            },
            // A finger held still sets the next place down under the lens; a quick one sets it where it touched.
            held = true,
            drag = { at, whole ->
                val i = held
                if (at != null) {
                    if (i == null && now.size < PhotoLine.MAX_POINTS) { wall(at)?.let { held = now.size; hold = Offset.Zero; put(now + it) } }
                    else if (i != null && i < now.size) wall(at + hold)?.let { p -> put(now.toMutableList().also { it[i] = p }) }
                } else {
                    held = null
                    if (!whole && i != null && i == now.size - 1 && finger != null && hold == Offset.Zero) put(now.dropLast(1))
                }
                finger = at
            },
            tap = { at -> if (now.size < PhotoLine.MAX_POINTS) wall(at)?.let { put(now + it) } },
            double = null,
        )
    }.background(Palette.Ground)) {
        if (image == null) return@Canvas
        val rect = zoom.rect
        drawPhoto(image, rect)
        val mine = points.mapNotNull(ruler::photo).map(zoom::screen)
        fun runs(way: (Offset) -> Offset) {
            for ((c, l) in old) drawRun(l.map { way(zoom.screen(it)) }, c, 2.5.dp.toPx())
            drawRun(mine.map(way), kind.colour(), 3.5.dp.toPx())
        }
        runs { it }
        mine.forEachIndexed { i, p -> drawAim(p, kind.colour(), ring, held == i) }
        val i = held; val f = finger
        if (i != null && f != null) mine.getOrNull(i)?.let { drawLens(image, rect, it, f) { way -> runs(way) } }
    }
}

private val SpotsSaver = Saver<List<Spot>, DoubleArray>(
    save = { l -> DoubleArray(l.size * 2) { if (it % 2 == 0) l[it / 2].x else l[it / 2].y } },
    restore = { a -> List(a.size / 2) { Spot(a[it * 2], a[it * 2 + 1]) } },
)

private val DraftSaver = Saver<MarkDraft, ArrayList<String>>(
    save = { d ->
        val target = when (val t = d.target) { MarkTarget.Wall -> "W"; MarkTarget.Other -> "-"; is MarkTarget.Opening -> "O" + t.objectId }
        arrayListOf(target, d.width, d.height, d.left, d.bottom, d.rawFloor.toString(), d.rise).apply { d.corners.forEach { add(it.x.toString()); add(it.y.toString()) } }
    },
    restore = { s ->
        val target = when { s[0] == "W" -> MarkTarget.Wall; s[0] == "-" -> MarkTarget.Other; else -> MarkTarget.Opening(s[0].drop(1)) }
        MarkDraft(List(Marks.COUNT) { Spot(s[7 + it * 2].toDouble(), s[8 + it * 2].toDouble()) }, target, s[1], s[2], s[3], s[4], s[5].toBoolean(), s[6])
    },
)
