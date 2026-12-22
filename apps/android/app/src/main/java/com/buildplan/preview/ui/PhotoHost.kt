package com.buildplan.preview.ui

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.photos.ImportResult
import com.buildplan.preview.photos.PhotoPlace

/**
 * The system's camera and picker. They have to be known to the system from the first composition on, before the house
 * is read: their answer may be waiting since before this app was ended.
 */
@Composable
internal fun rememberPhotoActions(photos: PhotosViewModel): PhotoActions {
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { photos.finishCapture(it) }
    // Where the picked ones will hang outlives the app as well.
    val waiting = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<List<String>?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MOST_AT_ONCE)) { uris ->
        val place = waiting.value?.let(::placeOf)
        val waitingFor = waiting.value.orEmpty().drop(5)
        waiting.value = null
        if (place != null) photos.add(uris, place, waitingFor[0], waitingFor[1])
    }
    return remember(photos, camera, picker) {
        PhotoActions(
            take = { place ->
                photos.beginCapture(place)?.let { uri ->
                    try {
                        camera.launch(uri)
                    } catch (_: ActivityNotFoundException) {
                        photos.noCamera()
                    } catch (_: SecurityException) {
                        photos.noCamera()
                    }
                }
            },
            pick = { place ->
                waiting.value = saved(place).apply { add(photos.book?.sceneKey.orEmpty()); add(photos.book?.houseId?.value.orEmpty()) }
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
        )
    }
}

private fun saved(p: PhotoPlace) = arrayListOf(p.objectId.orEmpty(), p.side?.name.orEmpty(), p.roomId.orEmpty(), p.facingDeg?.toString().orEmpty(), p.was.orEmpty())
private fun placeOf(s: List<String>) = PhotoPlace(s[0].ifEmpty { null }, com.buildplan.preview.photos.PhotoSide.entries.firstOrNull { it.name == s[1] }, s[2].ifEmpty { null }, s[3].toDoubleOrNull(), s[4].ifEmpty { null })

/** Everything of the photos that stands over the house, one at a time, and their notice over that. */
@Composable
internal fun BoxScope.PhotoHost(model: PreviewViewModel, house: HousePhotos, noticeInset: androidx.compose.ui.unit.Dp) {
    val photos = house.photos
    val motion = LocalMotionPolicy.current
    when (val s = photos.shown) {
        is PhotoPlaceShown.Open, PhotoPlaceShown.Overview -> {
            // Comes up over the house once; from the overview to a photo and back is a plain change of page.
            val appear = remember { Animatable(0f) }
            LaunchedEffect(Unit) { appear.animateTo(1f, motion.enter()) }
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = appear.value }) {
                if (s is PhotoPlaceShown.Open) PhotoViewer(house, s) else PhotoOverview(house)
            }
        }
        is PhotoPlaceShown.Through -> PhotoThrough(model, house)
        null -> Unit
    }
    if (photos.moving != null && photos.shown == null) MovingBanner(photos)
    photos.notice?.let { n ->
        androidx.compose.runtime.key(n is PhotoNotice.Importing, n.takeIf { it !is PhotoNotice.Importing }) {
            PhotoNoticeBar(photos, n, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                .padding(horizontal = Space.m).padding(bottom = if (photos.shown == null) noticeInset else 84.dp).widthIn(max = 480.dp).fillMaxWidth())
        }
    }
}

/** The house itself is the list to choose from: hold the wall, and its panel offers to hang the photo there. */
@Composable
private fun BoxScope.MovingBanner(photos: PhotosViewModel) {
    GlassSurface(
        Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)).padding(horizontal = Space.m).padding(top = Sizes.touch + Space.xl).widthIn(max = 480.dp),
        shape = RoundedCornerShape(Radius.tile), tint = Palette.GlassNight, reading = true,
    ) {
        Row(Modifier.heightIn(min = Sizes.tile).padding(start = Space.l, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.photo_moving), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color = glassInk(), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = photos::stopMoving, modifier = Modifier.heightIn(min = Sizes.touch)) { Text(stringResource(R.string.photo_cancel), color = glassAccent(), style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun PhotoNoticeBar(photos: PhotosViewModel, n: PhotoNotice, modifier: Modifier) {
    val accessibility = androidx.compose.ui.platform.LocalAccessibilityManager.current
    val gone by rememberUpdatedState(photos::consumeNotice)
    val stays = n is PhotoNotice.Importing || n is PhotoNotice.SaveFailed
    LaunchedEffect(n) {
        if (stays) return@LaunchedEffect
        val ms = if (n is PhotoNotice.Added || n == PhotoNotice.Hung) 3_500L else 8_000L
        kotlinx.coroutines.delay(maxOf(ms, accessibility?.calculateRecommendedTimeoutMillis(ms, containsIcons = false, containsText = true, containsControls = n is PhotoNotice.Deleted) ?: ms))
        gone(n)
    }
    val text = when (n) {
        is PhotoNotice.Importing -> if (n.of == 1) stringResource(R.string.photo_adding_one) else stringResource(R.string.photo_adding, n.done + 1, n.of)
        is PhotoNotice.Added -> pluralStringResource(R.plurals.photo_added, n.count, n.count)
        is PhotoNotice.Deleted -> stringResource(R.string.photo_deleted)
        is PhotoNotice.NotAdded -> when (n.reason) {
            ImportResult.Failed.FULL -> stringResource(R.string.photo_full)
            ImportResult.Failed.NOT_A_PICTURE -> pluralStringResource(R.plurals.photo_not_a_picture, n.count, n.count)
            ImportResult.Failed.UNREADABLE -> pluralStringResource(R.plurals.photo_unreadable, n.count, n.count)
        }
        is PhotoNotice.SaveFailed -> stringResource(if (n.full) R.string.photo_save_full else R.string.photo_save_failed)
        PhotoNotice.NoCamera -> stringResource(R.string.photo_no_camera)
        PhotoNotice.Hung -> stringResource(R.string.photo_hung)
    }
    GlassSurface(modifier, shape = RoundedCornerShape(Radius.tile), tint = Palette.GlassOpaque.copy(alpha = 1f), depth = Depth.panel, liquid = false) {
        Row(Modifier.heightIn(min = Sizes.tile).padding(start = Space.l, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(vertical = Space.s).semantics { liveRegion = LiveRegionMode.Polite }, color = Palette.Ink, style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis)
            if (n is PhotoNotice.Deleted) TextButton(onClick = { photos.undo(n) }, modifier = Modifier.heightIn(min = Sizes.touch)) { Text(stringResource(R.string.costs_undo), color = Palette.Accent, style = MaterialTheme.typography.labelLarge) }
            if (n is PhotoNotice.SaveFailed) TextButton(onClick = photos::retrySave, modifier = Modifier.heightIn(min = Sizes.touch)) { Text(stringResource(R.string.costs_retry), color = Palette.Accent, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/** The photos' two rows of the ⋮ menu: all of them, and whether they show on the house. */
@Composable
internal fun PhotoMenuItems(onPicked: () -> Unit, toggle: @Composable (label: String, on: Boolean, note: String?, change: () -> Unit) -> Unit) {
    val house = LocalHousePhotos.current ?: return
    val book = house.photos.book ?: return
    DropdownMenuItem(
        text = { Text(stringResource(R.string.photo_overview), style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { Icon(CostIcons.camera, null, modifier = Modifier.size(Sizes.icon)) },
        trailingIcon = if (book.photos.isEmpty()) null else ({ Text("${book.photos.size}", style = Measure.numeral.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize)) }),
        colors = MenuDefaults.itemColors(textColor = Palette.Ink, leadingIconColor = Palette.Ink, trailingIconColor = Palette.InkMuted),
        onClick = { onPicked(); house.photos.overview() },
        modifier = Modifier.heightIn(min = Sizes.touch),
    )
    if (book.photos.isNotEmpty()) toggle(stringResource(R.string.photo_pins), house.photos.pinsOn, null) { house.photos.showPins(!house.photos.pinsOn) }
}

private const val MOST_AT_ONCE = 30
