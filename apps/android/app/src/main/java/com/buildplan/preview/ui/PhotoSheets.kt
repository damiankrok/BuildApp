package com.buildplan.preview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.photos.HousePhoto
import com.buildplan.preview.photos.PhotoKind
import com.buildplan.preview.photos.PhotoLine
import com.buildplan.preview.photos.PhotoSide
import com.buildplan.preview.photos.newestFirst

/** An opaque sheet from the foot over whatever is open: its head and its way out stand outside the scroll. */
@Composable
private fun PhotoSheet(title: String, under: String?, close: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = LensControls {
    BackHandler(onBack = onClose)
    val dismiss by rememberUpdatedState(onClose)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Palette.Scrim.copy(alpha = 0.6f)).pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                do {
                    val event = awaitPointerEvent()
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                dismiss()
            }
        }.clearAndSetSemantics { })
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(top = Space.m), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.widthIn(max = Sizes.contentMax).fillMaxWidth().heightIn(max = maxHeight).solidToFinger().semantics { paneTitle = title }
                    .background(Palette.Sheet, RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet)).navigationBarsPadding(),
            ) {
                Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.xs, top = Space.m), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                        Text(title, color = Palette.Ink, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (under != null) Text(under, color = Palette.InkMuted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(Sizes.touch)) { Icon(ShellIcons.close, close, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall)) }
                }
                content()
            }
        }
    }
}

/** What the photo is of, told in taps: the side of the wall, what it shows, a note. Everything is kept as it is said. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhotoDetails(house: HousePhotos, photo: HousePhoto, onMarks: () -> Unit, onClose: () -> Unit) {
    val photos = house.photos
    val faces = house.faces(photo.place.objectId)
    val here = house.scene.objectById(photo.place.objectId)
    // Typed here and written when the typing rests: a note is not a change for every letter.
    var note by rememberSaveable(photo.id) { mutableStateOf(photo.note.orEmpty()) }
    val typed by rememberUpdatedState(note)
    fun keepNote() = photos.change(photo.id) { it.copy(note = typed.trim().ifEmpty { null }) }
    LaunchedEffect(note) { kotlinx.coroutines.delay(800); keepNote() }
    DisposableEffect(photo.id) { onDispose { keepNote() } }
    PhotoSheet(stringResource(R.string.photo_about), photoWhen(photo), stringResource(R.string.photo_done), onClose) {
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f, fill = false).fadeContentBelowFold(scroll).verticalScroll(scroll).padding(horizontal = Space.l).padding(bottom = Space.s)) {
            if (photos.readOnly) Text(stringResource(R.string.photo_trouble_newer), color = Palette.InkMuted, style = MaterialTheme.typography.bodySmall)
            if (faces.size > 1) SideChoice(house, photo, faces)
            Text(stringResource(R.string.photo_kinds_ask), Modifier.padding(top = Space.l), color = Palette.Ink, style = MaterialTheme.typography.titleSmall)
            FlowRow(Modifier.padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                for (k in PhotoKind.entries) PillChip(stringResource(k.label()), k in photo.kinds, {
                    photos.change(photo.id) { it.copy(kinds = if (k in it.kinds) it.kinds - k else it.kinds + k) }
                }, role = Role.Checkbox, enabled = !photos.readOnly)
            }
            GlassField(note, { note = it.take(HousePhoto.MAX_NOTE) }, stringResource(R.string.photo_note), Modifier.padding(top = Space.l), placeholder = stringResource(R.string.photo_note_hint), singleLine = false)
            if (photo.lines.isNotEmpty()) {
                Text(stringResource(R.string.photo_lines_drawn), Modifier.padding(top = Space.l), color = Palette.Ink, style = MaterialTheme.typography.titleSmall)
                for (l in photo.lines) androidx.compose.runtime.key(l.id) { LineRow(house, photo, l) }
            }
            Row(Modifier.fillMaxWidth().padding(top = Space.m), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.photo_hangs), color = Palette.InkMuted, style = MaterialTheme.typography.labelMedium)
                    Text(if (here != null) house.placeWords(here) else photo.place.was?.let { stringResource(R.string.photo_was, it) } ?: stringResource(R.string.photo_loose),
                        color = Palette.Ink, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (!photos.readOnly) LineButton(stringResource(R.string.photo_move), { photos.startMoving(photo.id) })
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            if (photo.frame == null && house.isWall(photo) && !photos.readOnly) LineButton(stringResource(R.string.photo_marks_do), onMarks, Modifier.weight(1f), icon = PhotoIcons.corners)
            InkButton(stringResource(R.string.photo_done), onClose, Modifier.weight(1f))
        }
    }
}

@Composable
private fun LineRow(house: HousePhotos, photo: HousePhoto, line: PhotoLine) {
    var name by rememberSaveable(line.id) { mutableStateOf(line.name.orEmpty()) }
    val kind = stringResource(line.kind.label())
    val typed by rememberUpdatedState(name)
    DisposableEffect(line.id) {
        onDispose { house.photos.change(photo.id) { p -> p.copy(lines = p.lines.map { if (it.id == line.id) it.copy(name = typed.trim().ifEmpty { null }) else it }) } }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        Box(Modifier.size(width = 18.dp, height = 4.dp).background(line.kind.colour(), RoundedCornerShape(2.dp)))
        GlassField(name, { name = it.take(PhotoLine.MAX_NAME) }, stringResource(R.string.photo_line_name, kind), Modifier.weight(1f), placeholder = kind, captionShown = false)
        IconButton(onClick = { house.photos.change(photo.id) { p -> p.copy(lines = p.lines.filter { it.id != line.id }) } }, modifier = Modifier.size(Sizes.touch)) {
            Icon(CostIcons.trash, stringResource(R.string.photo_line_delete, line.name ?: kind), tint = Palette.InkMuted, modifier = Modifier.size(Sizes.icon))
        }
    }
}

/** One small picture; a corner mark says it can be measured on. */
@Composable
internal fun PhotoThumb(house: HousePhotos, photo: HousePhoto, modifier: Modifier, corner: androidx.compose.ui.unit.Dp = Radius.control, onClick: () -> Unit) {
    val image = house.picture(photo, PhotosViewModel.THUMB)
    val kinds = photo.kinds.map { stringResource(it.label()) }
    val words = (listOf(stringResource(R.string.photo_picture, house.titleOf(photo), photoWhen(photo))) + kinds + listOfNotNull(photo.note, if (photo.frame != null) stringResource(R.string.photo_marked) else null)).joinToString(". ")
    Box(modifier.clip(RoundedCornerShape(corner)).background(Color.Black.copy(alpha = 0.18f)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = words }) {
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (photo.frame != null) Box(Modifier.align(Alignment.BottomEnd).padding(Space.xs).background(Color(0xCC101419), RoundedCornerShape(7.dp)).padding(3.dp)) {
            Icon(PhotoIcons.corners, null, tint = Palette.Accent, modifier = Modifier.size(13.dp))
        }
    }
}

private class PhotoGroup(val title: String, val note: String?, val photos: List<HousePhoto>)

/** Every photo of the house: by room or by what it shows, or only those whose words were asked for. */
@Composable
internal fun PhotoOverview(house: HousePhotos) {
    val photos = house.photos
    val book = photos.book ?: return
    var query by rememberSaveable { mutableStateOf("") }
    var byKind by rememberSaveable { mutableStateOf(false) }
    var only by rememberSaveable { mutableStateOf<PhotoKind?>(null) }
    val all = book.photos
    // Every word a photo can be found by: its note, its place, what it shows, its lines, its day.
    val words = all.associate { p ->
        p.id to searchText((listOf(p.note.orEmpty(), house.titleOf(p), p.place.was.orEmpty(), photoWhen(p)) + p.kinds.map { stringResource(it.label()) } +
            p.lines.map { (it.name ?: "") + " " + stringResource(it.kind.label()) } + listOfNotNull(house.scene.objectById(p.place.objectId)?.let { house.placeWords(it) })).joinToString(" "))
    }
    val asked = searchText(query).split(' ').filter { it.isNotBlank() }
    val found = all.newestFirst().filter { p -> (only == null || only in p.kinds) && asked.all { words.getValue(p.id).contains(it) } }
    val groups = groupsOf(house, found, byKind)
    val under = if (all.isEmpty()) null else if (found.size == all.size) pluralStringResource(R.plurals.photo_count, all.size, all.size) else stringResource(R.string.photo_found, found.size, all.size)
    PhotoSheet(stringResource(R.string.photo_overview), under, stringResource(R.string.photo_close), photos::close) {
        photos.trouble?.let { Text(stringResource(it.words()), Modifier.padding(horizontal = Space.l, vertical = Space.xs), color = Palette.InkMuted, style = MaterialTheme.typography.bodySmall) }
        if (all.isEmpty()) {
            Text(stringResource(R.string.photo_none), Modifier.padding(Space.l), color = Palette.InkMuted, style = MaterialTheme.typography.bodyMedium)
            return@PhotoSheet
        }
        Row(Modifier.padding(horizontal = Space.l), verticalAlignment = Alignment.CenterVertically) {
            GlassField(query, { query = it }, stringResource(R.string.photo_search), Modifier.weight(1f), placeholder = stringResource(R.string.photo_search), captionShown = false)
            if (query.isNotEmpty()) IconButton(onClick = { query = "" }, modifier = Modifier.size(Sizes.touch)) { Icon(ShellIcons.close, stringResource(R.string.photo_search_clear), tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall)) }
        }
        val chips = rememberScrollState()
        Row(Modifier.fillMaxWidth().padding(top = Space.s).fadeContentPastEnd(chips, alsoBefore = true).horizontalScroll(chips).padding(horizontal = Space.l), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            PillChip(stringResource(R.string.photo_by_room), !byKind, { byKind = false; only = null })
            PillChip(stringResource(R.string.photo_by_kind), byKind, { byKind = true })
            // Once sorted by what they show, one of those alone.
            if (byKind) for (k in PhotoKind.entries.filter { k -> all.any { k in it.kinds } }) PillChip(stringResource(k.label()), only == k, { only = if (only == k) null else k }, role = Role.Checkbox)
        }
        if (found.isEmpty()) Text(stringResource(R.string.photo_not_found), Modifier.padding(Space.l), color = Palette.InkMuted, style = MaterialTheme.typography.bodyMedium)
        val grid = rememberLazyGridState()
        LazyVerticalGrid(
            GridCells.Adaptive(104.dp), Modifier.fillMaxWidth().weight(1f, fill = false).padding(top = Space.s).fadeContentBelowFold(grid), grid,
            contentPadding = PaddingValues(start = Space.l, end = Space.l, bottom = Space.xl), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            groups.forEachIndexed { g, group ->
                item(key = "g$g", span = { GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.padding(top = if (g == 0) Space.s else Space.l)) {
                        Text(group.title, Modifier.semantics { heading() }, color = Palette.Ink, style = MaterialTheme.typography.titleSmall)
                        if (group.note != null) Text(group.note, color = Palette.InkMuted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                items(group.photos, key = { "$g ${it.id}" }) { p ->
                    Column {
                        PhotoThumb(house, p, Modifier.fillMaxWidth().aspectRatio(1f)) { photos.open(p.id, group.photos.map { it.id }) }
                        Text(p.note ?: photoDay(p.shownAtMs), Modifier.padding(top = Space.xs).clearAndSetSemantics { }, color = Palette.InkMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun groupsOf(house: HousePhotos, found: List<HousePhoto>, byKind: Boolean): List<PhotoGroup> {
    val (here, loose) = found.partition { house.scene.objectById(it.place.objectId) != null }
    val groups = ArrayList<PhotoGroup>()
    if (loose.isNotEmpty()) groups += PhotoGroup(stringResource(R.string.photo_loose), stringResource(R.string.photo_loose_note), loose)
    if (byKind) {
        for (k in PhotoKind.entries) here.filter { k in it.kinds }.takeIf { it.isNotEmpty() }?.let { groups += PhotoGroup(stringResource(k.label()), null, it) }
        here.filter { it.kinds.isEmpty() }.takeIf { it.isNotEmpty() }?.let { groups += PhotoGroup(stringResource(R.string.photo_kind_none), null, it) }
    } else {
        fun roomOf(p: HousePhoto) = p.place.roomId ?: p.place.objectId?.takeIf { house.scene.objectById(it)?.kind == "room" }
        for ((room, list) in here.filter { roomOf(it) != null }.groupBy { roomOf(it)!! }) groups += PhotoGroup(house.roomName(room), null, list)
        val rest = here.filter { roomOf(it) == null }
        rest.filter { it.place.side == PhotoSide.OUTSIDE }.takeIf { it.isNotEmpty() }?.let { groups += PhotoGroup(stringResource(R.string.photo_side_outside), null, it) }
        val other = stringResource(R.string.photo_elsewhere)
        for ((storey, list) in rest.filter { it.place.side != PhotoSide.OUTSIDE }.groupBy { p -> storeyOf(house.scene, house.scene.objectById(p.place.objectId)!!) }) groups += PhotoGroup(storey?.let { storeyText(it) } ?: other, null, list)
    }
    return groups
}

private fun PhotoTrouble.words(): Int = when (this) {
    PhotoTrouble.REBUILT -> R.string.photo_trouble_rebuilt
    PhotoTrouble.DROPPED -> R.string.photo_trouble_dropped
    PhotoTrouble.UNSUPPORTED -> R.string.photo_trouble_newer
    PhotoTrouble.UNREADABLE -> R.string.photo_trouble_unreadable
}
