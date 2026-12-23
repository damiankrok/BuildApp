package com.buildplan.preview.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.photos.PhotoPlace
import com.buildplan.preview.scene.SceneObject

/** The held element's photos, in its own panel: what hangs there, and the two ways to hang another. */
@Composable
internal fun PhotoSection(o: SceneObject) {
    val house = LocalHousePhotos.current ?: return
    val photos = house.photos
    val book = photos.book ?: return
    val mine = book.of(o.id)
    if (photos.readOnly && mine.isEmpty()) return
    val place = placeFor(house, o)
    photos.moving?.let { id ->
        if (book.photo(id) != null) {
            InkButton(stringResource(R.string.photo_hang_here), { photos.hangOn(place) }, Modifier.fillMaxWidth(), icon = PhotoIcons.picture)
            return
        }
    }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.photo_section), Modifier.semantics { heading() }, color = glassInk(), style = MaterialTheme.typography.titleSmall)
                Text(if (mine.isEmpty()) stringResource(R.string.photo_section_why) else pluralStringResource(R.plurals.photo_count, mine.size, mine.size),
                    color = glassMuted(), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (!photos.readOnly) {
                RoundAction(CostIcons.camera, stringResource(R.string.photo_take)) { house.actions.take(place) }
                RoundAction(PhotoIcons.picture, stringResource(R.string.photo_pick)) { house.actions.pick(place) }
            }
        }
        if (mine.isNotEmpty()) {
            val scroll = rememberScrollState()
            Row(Modifier.fillMaxWidth().padding(top = Space.xs).fadeContentPastEnd(scroll, alsoBefore = true).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                // A row holds what a glance can; the rest is a swipe away in the open photo.
                for (p in mine.take(12)) PhotoThumb(house, p, Modifier.size(68.dp), 15.dp) { photos.open(p.id) }
            }
        }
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
private fun RoundAction(icon: ImageVector, words: String, onClick: () -> Unit) {
    Box(Modifier.padding(start = Space.s).size(Sizes.touch).clip(RoundedCornerShape(15.dp)).background(glassInk().copy(alpha = 0.09f)).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = words },
        contentAlignment = Alignment.Center) { Icon(icon, null, tint = glassInk(), modifier = Modifier.size(Sizes.icon)) }
}

private const val HOUR_MS = 3_600_000L
