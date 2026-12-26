package com.buildplan.preview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.photos.HousePhoto
import com.buildplan.preview.photos.PhotoReading
import com.buildplan.preview.photos.PhotoRuler
import com.buildplan.preview.photos.Spot
import com.buildplan.preview.photos.WallFace

/** What the finger does on an open photo: looks and measures, places the marks, or follows a cable. */
internal enum class PhotoMode { LOOK, MARKS, LINE }

/**
 * One photo filling the screen, on the app's own ground: nothing of the house shows through, so nothing here is glass.
 * Turned by a swipe to the next photo of the same element; brought near by two fingers or a double tap.
 */
@Composable
internal fun PhotoViewer(house: HousePhotos, at: PhotoPlaceShown.Open) {
    val photos = house.photos
    val book = photos.book ?: return
    val list = at.among.mapNotNull { book.photo(it) }
    val current = list.firstOrNull { it.id == at.id } ?: return
    var mode by rememberSaveable { mutableStateOf(PhotoMode.LOOK) }
    LaunchedEffect(at.id) { if (at.telling) mode = PhotoMode.LOOK }
    val pane = stringResource(R.string.photo_pane)
    BackHandler { if (mode != PhotoMode.LOOK) mode = PhotoMode.LOOK else photos.close() }
    Box(Modifier.fillMaxSize().background(Palette.Ground).solidToFinger().semantics { paneTitle = pane }) {
        if (mode != PhotoMode.LOOK) {
            PhotoEditor(house, current, mode) { mode = PhotoMode.LOOK }
        } else {
            Looking(house, list, current, onMarks = { mode = PhotoMode.MARKS }, onLine = { mode = PhotoMode.LINE })
        }
        if (at.telling && mode == PhotoMode.LOOK) PhotoDetails(house, current, onMarks = { photos.told(); mode = PhotoMode.MARKS }, onClose = photos::told)
    }
}

/** The faces of the element a photo hangs on: none for what is no wall, null for the moment it takes to work them out. */
@Composable
internal fun HousePhotos.facesSoon(objectId: String?): List<WallFace>? {
    var faces by remember(scene, objectId) { mutableStateOf<List<WallFace>?>(null) }
    LaunchedEffect(scene, objectId) { faces = photos.facesOf(objectId) }
    return faces
}

@Composable
internal fun HousePhotos.faces(objectId: String?): List<WallFace> = facesSoon(objectId).orEmpty()

@Composable
internal fun HousePhotos.isWall(p: HousePhoto): Boolean = scene.objectById(p.place.objectId)?.kind in WallFace.KINDS

/** A picture from the phone, sharper once [side] asks for it; the smaller one stands until the larger is read. */
@Composable
internal fun HousePhotos.picture(p: HousePhoto, side: Int): ImageBitmap? {
    var shown by remember(p.file) { mutableStateOf((photos.cached(p, side) ?: photos.cached(p, PhotosViewModel.SCREEN) ?: photos.cached(p, PhotosViewModel.THUMB))?.asImageBitmap()) }
    LaunchedEffect(p.file, side) { photos.picture(p, side)?.let { b -> if (shown == null || b.width >= shown!!.width) shown = b.asImageBitmap() } }
    return shown
}

/** The picture on one side and its words on the other, or over them on a phone held upright. */
@Composable
internal fun PhotoStageLayout(head: @Composable () -> Unit, picture: @Composable (Modifier) -> Unit, foot: @Composable ColumnScope.() -> Unit) {
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(bars).imePadding()) {
        val tall = maxHeight
        if (maxWidth >= 600.dp && maxHeight < 560.dp) Row(Modifier.fillMaxSize()) {
            picture(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.width(332.dp).fillMaxHeight()) {
                head()
                val scroll = rememberScrollState()
                Column(Modifier.weight(1f).fadeContentBelowFold(scroll).verticalScroll(scroll).padding(horizontal = Space.l).padding(bottom = Space.s), content = foot)
            }
        } else Column(Modifier.fillMaxSize()) {
            head()
            picture(Modifier.weight(1f).fillMaxWidth())
            val scroll = rememberScrollState()
            Column(
                Modifier.fillMaxWidth().align(Alignment.CenterHorizontally).heightIn(max = tall * 0.5f).fadeContentBelowFold(scroll).verticalScroll(scroll)
                    .padding(horizontal = Space.l).padding(top = Space.m, bottom = Space.s), content = foot)
        }
    }
}

@Composable
internal fun PhotoHead(title: String, under: String?, close: String, onClose: () -> Unit, end: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = Space.xs, end = Space.xs, top = Space.xs, bottom = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose, modifier = Modifier.size(Sizes.touch)) {
            Icon(ShellIcons.back, close, tint = Palette.Ink, modifier = Modifier.size(Sizes.icon))
        }
        Column(Modifier.weight(1f).padding(horizontal = Space.xs).semantics(mergeDescendants = true) { heading() }) {
            Text(title, color = Palette.Ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (under != null) Text(under, color = Palette.InkMuted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        end()
    }
}

@Composable
private fun Looking(house: HousePhotos, list: List<HousePhoto>, current: HousePhoto, onMarks: () -> Unit, onLine: () -> Unit) {
    val photos = house.photos
    val index = list.indexOf(current).coerceAtLeast(0)
    val pager = rememberPagerState(index) { list.size }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { i -> photos.shown.let { s -> (s as? PhotoPlaceShown.Open)?.among?.getOrNull(i)?.let(photos::turnedTo) } } }
    LaunchedEffect(current.id, list.size) { if (pager.currentPage != index) pager.scrollToPage(index) }
    val faces = house.faces(current.place.objectId)
    val face = remember(faces, current.place) { WallFace.match(faces, current.place.side, current.place.roomId, current.place.facingDeg) ?: faces.singleOrNull() }
    val ruler = remember(current.frame) { current.ruler() }
    var spot by remember(current.id, current.frame) { mutableStateOf<Spot?>(null) }
    val openings = remember(face, current.frame) { face?.openings.orEmpty() }
    fun read(at: Spot): PhotoReading? = ruler?.read(at, if (current.frame?.stale(face) == true) emptyList() else openings, current.lines)
    val reading = remember(spot, ruler, openings, current.lines) { spot?.let(::read) }
    var deleting by remember { mutableStateOf<String?>(null) }
    deleting?.let { id ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleting = null }, containerColor = Palette.Sheet,
            title = { Text(stringResource(R.string.photo_delete_ask), color = Palette.Ink) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { deleting = null; photos.delete(id) }) { Text(stringResource(R.string.photo_delete), color = Palette.Error) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.photo_cancel), color = Palette.Accent) } },
        )
    }
    PhotoStageLayout(
        head = {
            val count = if (list.size > 1) stringResource(R.string.photo_nth, index + 1, list.size) else null
            PhotoHead(house.titleOf(current), listOfNotNull(photoWhen(current), count).joinToString(" · "), stringResource(R.string.photo_close), photos::close) {
                if (!photos.readOnly) IconButton(onClick = { deleting = current.id }, modifier = Modifier.size(Sizes.touch)) {
                    Icon(CostIcons.trash, stringResource(R.string.photo_delete), tint = Palette.InkMuted, modifier = Modifier.size(Sizes.icon))
                }
            }
        },
        picture = { m ->
            HorizontalPager(pager, m.clipToBounds(), key = { list.getOrNull(it)?.id ?: it }, pageSpacing = Space.m) { page ->
                val p = list.getOrNull(page) ?: return@HorizontalPager
                val mine = p.id == current.id
                LookPage(house, p, if (mine) ruler else null, if (mine) spot else null, face?.width) { if (mine) spot = it }
            }
        },
        foot = {
            Foot(house, current, ruler, reading, spot != null, face, onSample = { read(Spot(0.5, 0.5)) }, onMarks = onMarks)
            if (!photos.readOnly) PhotoActionsRow(house, current, ruler, face, onMarks, onLine)
        },
    )
}

@Composable
private fun LookPage(house: HousePhotos, p: HousePhoto, ruler: PhotoRuler?, spot: Spot?, wall: Double?, onSpot: (Spot?) -> Unit) {
    val zoom = remember(p.id) { PhotoZoom(p.width, p.height) }
    val image = house.picture(p, if (zoom.near) PhotosViewModel.SHARP else PhotosViewModel.SCREEN)
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelMedium.copy(color = Color.White)
    val words = p.lines.map { it.name ?: stringResource(it.kind.label()) }
    val lines = remember(p.lines, ruler) { ruler?.let { r -> p.lines.map { l -> l.points.mapNotNull(r::photo) } }.orEmpty() }
    val reach = with(LocalDensity.current) { 34.dp.toPx() }
    val aim = with(LocalDensity.current) { 11.dp.toPx() }
    var finger by remember(p.id) { mutableStateOf<Offset?>(null) }
    /** From the finger to the point it moves: the point does not jump under it. */
    var hold by remember { mutableStateOf(Offset.Zero) }
    val now by rememberUpdatedState(spot)
    val put by rememberUpdatedState(onSpot)
    val measures = ruler != null
    val seen = stringResource(R.string.photo_picture, house.titleOf(p), photoWhen(p)) + p.note?.let { ". $it" }.orEmpty()
    Canvas(
        Modifier.fillMaxSize()
            .onSizeChanged { zoom.fill(Size(it.width.toFloat(), it.height.toFloat())) }
            .semantics { contentDescription = seen }
            .pointerInput(p.id, measures) {
                photoTouch(
                    zoom,
                    grab = { at -> now?.let { (zoom.screen(it) - at).getDistance() < reach }.let { it == true }.also { if (it) hold = zoom.screen(now!!) - at } },
                    held = measures,
                    drag = { at, _ ->
                        if (at != null) {
                            if (finger == null && (now == null || (zoom.screen(now!!) - at).getDistance() >= reach)) hold = Offset.Zero
                            put(onPhoto(zoom.photo(at + hold)))
                        }
                        finger = at
                    },
                    tap = { at -> if (measures) put(onPhoto(zoom.photo(at))) },
                    double = { zoom.toggle(it) },
                )
            },
    ) {
        val rect = zoom.rect
        if (image == null) return@Canvas
        drawPhoto(image, rect)
        fun runs(way: (Offset) -> Offset, width: Float) = lines.forEachIndexed { i, l -> drawRun(l.map { way(zoom.screen(it)) }, p.lines[i].kind.colour(), width) }
        runs({ it }, 3.dp.toPx())
        lines.forEachIndexed { i, l -> l.getOrNull(l.size / 2)?.let { drawTag(measurer, words[i], label, zoom.screen(it)) } }
        if (spot != null && ruler != null) {
            drawMeasure(zoom, ruler, spot, wall)
            val at = zoom.screen(spot)
            drawAim(at, Palette.Accent, aim, finger != null)
            finger?.let { f -> drawLens(image, rect, at, f) { way -> runs(way, 3.dp.toPx()) } }
        }
    }
}

private fun onPhoto(p: Spot) = Spot(p.x.coerceIn(0.0, 1.0), p.y.coerceIn(0.0, 1.0))

/** From the point to the corner and to the floor, along the wall as the photo shows it. */
private fun DrawScope.drawMeasure(zoom: PhotoZoom, ruler: PhotoRuler, spot: Spot, wall: Double?) {
    val at = ruler.wall(spot) ?: return
    val f = ruler.frame
    val right = if (f.placed) f.wallM ?: wall else f.widthM
    val side = if (right != null && right - at.x < at.x) right else 0.0
    val floor = f.floorRiseM
    val ends = listOf(Spot(side, at.y), Spot(at.x, floor)).mapNotNull(ruler::photo).map(zoom::screen)
    for (e in ends) {
        val from = zoom.screen(spot)
        drawLine(Color.Black, from, e, 4.dp.toPx(), alpha = 0.5f)
        drawLine(Palette.Accent, from, e, 1.6.dp.toPx())
        // A draughtsman's slanted tick where the measure ends.
        val t = 4.5.dp.toPx()
        drawLine(Color.White, e + Offset(-t, t), e + Offset(t, -t), 2.dp.toPx())
    }
}

/** A word on the photo, on its own dark ground: a photo has any colour under it. */
internal fun DrawScope.drawTag(measurer: TextMeasurer, text: String, style: TextStyle, at: Offset) {
    val laid = measurer.measure(text, style, softWrap = false, maxLines = 1)
    val pad = 6.dp.toPx()
    val w = laid.size.width + pad * 2; val h = laid.size.height + pad
    if (w > size.width || h > size.height) return
    val x = (at.x + 8.dp.toPx()).coerceIn(0f, size.width - w)
    val y = (at.y - h / 2).coerceIn(0f, size.height - h)
    drawRoundRect(Color(0xE0101419), Offset(x, y), Size(w, h), androidx.compose.ui.geometry.CornerRadius(h / 2))
    drawText(laid, topLeft = Offset(x + pad, y + pad / 2))
}

@Composable
private fun ColumnScope.Foot(house: HousePhotos, p: HousePhoto, ruler: PhotoRuler?, reading: PhotoReading?, touched: Boolean, face: WallFace?, onSample: () -> PhotoReading?, onMarks: () -> Unit) {
    if (ruler != null) {
        val placed = ruler.frame.placed
        // The words of a touch have their room before there is one, so the photo never moves under the finger.
        val sample = remember(ruler, face, p.lines) { onSample() }
        Box(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
            (reading ?: sample)?.let { Reading(it, placed, Modifier.graphicsLayer { alpha = if (reading != null) 1f else 0f }.then(if (reading == null) Modifier.clearAndSetSemantics { } else Modifier)) }
            if (reading == null) Text(
                stringResource(if (touched) R.string.photo_no_wall_here else R.string.photo_touch_hint), Modifier.align(Alignment.CenterStart),
                color = Palette.InkMuted, style = MaterialTheme.typography.bodyMedium)
        }
        if (ruler.frame.stale(face)) Caution(stringResource(R.string.photo_wall_changed))
    } else if (!house.photos.readOnly) {
        Text(stringResource(if (house.isWall(p)) R.string.photo_marks_why else R.string.photo_marks_why_other), color = Palette.InkMuted, style = MaterialTheme.typography.bodyMedium)
        InkButton(stringResource(if (house.isWall(p)) R.string.photo_marks_do else R.string.photo_marks_do_other), onMarks, Modifier.padding(top = Space.s), icon = PhotoIcons.corners)
    }
    p.note?.let { Text(it, Modifier.padding(top = Space.s), color = Palette.Ink, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun Reading(r: PhotoReading, placed: Boolean, modifier: Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.l)) {
            FigureCell(PhotoDistance.corner(r, placed), Modifier.weight(1f))
            FigureCell(PhotoDistance.floor(r, placed), Modifier.weight(1f))
        }
        r.opening?.let { Text(PhotoDistance.opening(it).text(), color = Palette.Ink, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        r.line?.let { l ->
            val name = l.line.name ?: stringResource(l.line.kind.label())
            if (PhotoDistance.danger(r)) Caution(stringResource(R.string.photo_line_here, name, PhotoDistance.text(l.distance)))
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Box(Modifier.size(width = 14.dp, height = 3.dp).background(l.line.kind.colour(), RoundedCornerShape(2.dp)))
                Text(stringResource(R.string.photo_line_near, name, PhotoDistance.text(l.distance)), color = Palette.Ink, style = MaterialTheme.typography.bodyMedium, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        val sure = PhotoDistance.text(r.error)
        Text(
            stringResource(if (r.error >= PhotoRuler.LOST) R.string.photo_error_lost else if (r.loose) R.string.photo_error_loose else if (r.outside) R.string.photo_error_outside else R.string.photo_error, sure),
            color = if (r.loose) Palette.Error else Palette.InkMuted, style = MaterialTheme.typography.bodySmall, minLines = 2)
    }
}

@Composable
private fun FigureCell(f: PhotoDistance.Figure, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(PhotoDistance.text(f.metres), color = Palette.Ink, style = Measure.amountUnit.copy(fontSize = Measure.amountUnit.fontSize * 1.25f, lineHeight = Measure.amountUnit.lineHeight * 1.2f), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        Text(stringResource(f.words), color = Palette.InkMuted, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Bad news: the mark and the words, never the colour alone. */
@Composable
internal fun Caution(text: String, modifier: Modifier = Modifier) {
    Row(modifier.padding(vertical = Space.xxs), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Icon(ShellIcons.caution, null, tint = Palette.Error, modifier = Modifier.size(Sizes.iconSmall))
        Text(text, color = Palette.Error, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun PhotoActionsRow(house: HousePhotos, p: HousePhoto, ruler: PhotoRuler?, face: WallFace?, onMarks: () -> Unit, onLine: () -> Unit) {
    val photos = house.photos
    val marked = ruler != null
    val needs = stringResource(R.string.photo_needs_marks)
    Row(Modifier.fillMaxWidth().padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        ActionTile(PhotoIcons.corners, stringResource(R.string.photo_do_marks), Modifier.weight(1f), onClick = onMarks)
        ActionTile(PhotoIcons.cable, stringResource(R.string.photo_do_line), Modifier.weight(1f), if (marked) null else needs, onClick = onLine)
        if (house.isWall(p)) ActionTile(PhotoIcons.through, stringResource(R.string.photo_do_through), Modifier.weight(1f),
            if (ruler?.frame?.placed == true && face != null) null else needs) { photos.showThrough(p.id) }
        ActionTile(PhotoIcons.note, stringResource(R.string.photo_do_tell), Modifier.weight(1f), onClick = photos::tell)
    }
}

/** A mark over its name. [off]: why it cannot be done yet. */
@Composable
internal fun ActionTile(icon: ImageVector, text: String, modifier: Modifier = Modifier, off: String? = null, onClick: () -> Unit) {
    val ink = if (off == null) Palette.Ink else Palette.InkFaint
    Column(
        modifier.heightIn(min = Sizes.tile).clip(RoundedCornerShape(Radius.control)).background(Color.White.copy(alpha = if (off == null) 0.06f else 0.025f))
            .clickable(enabled = off == null, role = Role.Button, onClick = onClick)
            .then(if (off != null) Modifier.semantics { disabled(); contentDescription = "$text. $off" } else Modifier)
            .padding(horizontal = 1.dp, vertical = Space.s),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xxs),
    ) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(Sizes.icon))
        Text(text, color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
