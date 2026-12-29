package com.buildplan.preview.ui

import android.content.ClipboardManager
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.photos.PhotoPlace
import com.buildplan.preview.scene.SceneObject

/** The held element's photos, first in its own panel: what hangs there, each to be opened or thrown out. */
@Composable
internal fun ElementPhotos(o: SceneObject) {
    val house = LocalHousePhotos.current ?: return
    val photos = house.photos
    val mine = photos.book?.of(o.id).orEmpty()
    if (mine.isEmpty()) return
    var asked by remember(o.id) { mutableStateOf<String?>(null) }
    asked?.let { id -> PhotoDeleteAsk(photos, id) { asked = null } }
    val scroll = rememberScrollState()
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(pluralStringResource(R.plurals.photo_count, mine.size, mine.size), Modifier.semantics { heading() }, color = glassMuted(), style = MaterialTheme.typography.labelMedium)
        Row(Modifier.fillMaxWidth().fadeContentPastEnd(scroll, alsoBefore = true).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            // A row holds what a glance can; the rest is a swipe away in the open photo.
            for (p in mine.take(12)) Box {
                PhotoThumb(house, p, Modifier.size(if (mine.size == 1) 148.dp else 104.dp, 104.dp), 15.dp) { photos.open(p.id) }
                if (!photos.readOnly) Box(
                    Modifier.align(Alignment.TopEnd).size(Sizes.touch).clickable(role = Role.Button) { asked = p.id },
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Icon(ShellIcons.close, stringResource(R.string.photo_delete), tint = Color.White,
                        modifier = Modifier.padding(6.dp).size(26.dp).clip(CircleShape).background(Color(0xCC101419)).padding(6.dp))
                }
            }
        }
    }
}

/** A photo thrown out is asked about beforehand, wherever it is thrown out. */
@Composable
internal fun PhotoDeleteAsk(photos: PhotosViewModel, id: String, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone, containerColor = Palette.Sheet,
        title = { Text(stringResource(R.string.photo_delete_ask), color = Palette.Ink) },
        confirmButton = { TextButton(onClick = { onDone(); photos.delete(id) }) { Text(stringResource(R.string.photo_delete), color = Palette.Error) } },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.photo_cancel), color = Palette.Accent) } },
    )
}

/**
 * What the owner holds an element for, in words and always in sight at the panel's foot (1432): to write down what it
 * cost and to hang a photo on it. "Dodaj zdjęcie" unfolds its ways in place: the camera, the phone's pictures, and a
 * picture copied elsewhere.
 */
@Composable
internal fun ElementAdds(o: SceneObject, onAddCost: ((Rect) -> Unit)?, modifier: Modifier = Modifier) {
    val house = LocalHousePhotos.current?.takeIf { it.photos.book != null && !it.photos.readOnly }
    if (house == null && onAddCost == null) return
    val photos = house?.photos
    val place = house?.let { placeFor(it, o) }
    val moved = photos?.moving
    if (moved != null && place != null && photos.book?.photo(moved) != null) {
        InkButton(stringResource(R.string.photo_hang_here), { photos.hangOn(place) }, modifier.fillMaxWidth(), icon = PhotoIcons.picture)
        return
    }
    val motion = LocalMotionPolicy.current
    var ways by rememberSaveable(o.id) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        if (house != null && place != null) AnimatedVisibility(ways, enter = motion.foldEnter(), exit = motion.foldExit()) {
            val copied = copiedPicture()
            var none by remember { mutableStateOf(false) }
            Column(Modifier.padding(bottom = Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Text(stringResource(if (none) R.string.photo_paste_none else R.string.photo_section_why), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = glassMuted(), style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    WayTile(CostIcons.camera, stringResource(R.string.photo_way_take), Modifier.weight(1f)) { ways = false; house.actions.take(place) }
                    WayTile(PhotoIcons.picture, stringResource(R.string.photo_way_pick), Modifier.weight(1f)) { ways = false; house.actions.pick(place) }
                    WayTile(PhotoIcons.paste, stringResource(R.string.photo_way_paste), Modifier.weight(1f)) {
                        val uri = copied()
                        none = uri == null
                        if (uri != null) photos?.book?.let { ways = false; photos.add(listOf(uri), place, it.sceneKey, it.houseId.value) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            if (onAddCost != null) {
                var at by remember { mutableStateOf(Rect.Zero) }
                AddTile(CostIcons.plus, stringResource(R.string.costs_menu_add), null, Modifier.weight(1f).onGloballyPositioned { at = it.boundsInRoot() }) { onAddCost(at) }
            }
            if (house != null) AddTile(CostIcons.camera, stringResource(R.string.photo_add),
                stringResource(if (ways) R.string.element_unfolded else R.string.element_folded), Modifier.weight(1f)) { ways = !ways }
        }
    }
}

/** What was copied elsewhere, when it is a picture: read only when it is asked for, for the system tells of every reading. */
@Composable
private fun copiedPicture(): () -> Uri? {
    val context = LocalContext.current
    return {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        if (clipboard?.primaryClipDescription?.hasMimeType("image/*") != true) null
        else clipboard.primaryClip?.let { clip -> (0 until clip.itemCount).firstNotNullOfOrNull { clip.getItemAt(it).uri } }
    }
}

/** Where a new photo of [o] will hang. Taken within the hour on the same wall, it shows the side the last one did. */
@Composable
private fun placeFor(house: HousePhotos, o: SceneObject): PhotoPlace {
    val was = house.placeWords(o)
    val faces = house.faces(o.id)
    val last = house.photos.book?.photos.orEmpty().filter { it.place.objectId == o.id && it.place.side != null && System.currentTimeMillis() - it.addedAtMs < HOUR_MS }.maxByOrNull { it.addedAtMs }?.place
    val only = faces.singleOrNull()
    return PhotoPlace(o.id, last?.side ?: only?.side, last?.roomId ?: only?.roomId, last?.facingDeg ?: only?.facingDeg, was)
}

@Composable
private fun AddTile(icon: ImageVector, words: String, state: String?, modifier: Modifier, onClick: () -> Unit) {
    val accent = glassAction()
    val on = glassOnAction()
    Row(modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(16.dp)).background(accent).clickable(role = Role.Button, onClick = onClick)
        .semantics { if (state != null) stateDescription = state }.padding(horizontal = Space.s, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterHorizontally)) {
        Icon(icon, null, tint = on, modifier = Modifier.size(Sizes.icon))
        Text(words, Modifier.weight(1f, fill = false), color = on, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun WayTile(icon: ImageVector, words: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 64.dp).clip(RoundedCornerShape(15.dp)).background(glassInk().copy(alpha = 0.09f)).clickable(role = Role.Button, onClick = onClick).padding(Space.xs),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.xxs, Alignment.CenterVertically)) {
        Icon(icon, null, tint = glassInk(), modifier = Modifier.size(Sizes.icon))
        Text(words, color = glassInk(), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private const val HOUR_MS = 3_600_000L
