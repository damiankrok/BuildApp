package com.buildplan.preview.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.buildplan.preview.R
import com.buildplan.preview.costs.Cost
import com.buildplan.preview.photos.PhotoTurn
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The one file the camera writes a receipt to; it is brought into the costs' own folder and goes. */
private fun cameraFile(context: android.content.Context) = File(File(context.filesDir, "photo-camera"), "receipt.jpg")

private fun decoded(file: File, side: Int): Bitmap? = try {
    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, size)
    if (size.outWidth <= 0) null else BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = PhotoTurn.sample(size.outWidth, size.outHeight, side) })
} catch (_: OutOfMemoryError) {
    null
}

@Composable
private fun rememberPicture(file: File?, side: Int): ImageBitmap? = produceState<ImageBitmap?>(null, file, side) {
    value = file?.let { withContext(Dispatchers.IO) { decoded(it, side) } }?.asImageBitmap()
}.value

/** The receipt of a bill: what is kept of it, and the two ways to add a page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReceiptRow(costs: CostsViewModel, draft: CostDraft) {
    val context = LocalContext.current
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = cameraFile(context)
        if (taken) costs.addReceipts(listOf { file.inputStream() }, after = { file.delete() }) else file.delete()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) costs.addReceipts(uris.map { uri -> { context.contentResolver.openInputStream(uri) } })
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(stringResource(R.string.receipt_title), style = MaterialTheme.typography.labelMedium, color = Palette.InkMutedOnGlass)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            draft.receipts.forEachIndexed { i, name ->
                val word = stringResource(R.string.receipt_show, i + 1)
                val picture = rememberPicture(costs.receiptFile(name), THUMB_PX)
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(Radius.control)).background(Palette.Ink.copy(alpha = 0.08f)).border(1.dp, Palette.GlassRimHigh, RoundedCornerShape(Radius.control))
                    .clickable(role = Role.Button) { opened = name }.semantics { contentDescription = word }, contentAlignment = Alignment.Center) {
                    if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(ShellIcons.receipt, null, tint = Palette.InkMutedOnGlass)
                }
            }
            if (costs.receiptBusy) Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), color = Palette.Accent, strokeWidth = 2.dp) }
            if (draft.receipts.size < Cost.MAX_RECEIPTS) {
                PillChip(stringResource(R.string.receipt_camera), selected = false, role = Role.Button, icon = CostIcons.camera, enabled = !costs.receiptBusy, onClick = {
                    val file = cameraFile(context)
                    file.parentFile?.mkdirs()
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.photos", file)
                    // A phone without a camera app says so instead of ending ours.
                    if (runCatching { camera.launch(uri) }.isFailure) costs.receiptFailed()
                })
                PillChip(stringResource(R.string.receipt_pick), selected = false, role = Role.Button, icon = PhotoIcons.picture, enabled = !costs.receiptBusy, onClick = {
                    if (runCatching { picker.launch("image/*") }.isFailure) costs.receiptFailed()
                })
            }
        }
        costs.receiptProblem?.let { Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall, color = Palette.Error) }
    }
    opened?.let { name ->
        if (name !in draft.receipts) opened = null
        else ReceiptPage(costs.receiptFile(name), onRemove = { draft.receipts = draft.receipts - name; opened = null }, onDismiss = { opened = null })
    }
}

/** One page of a receipt over the whole screen, brought nearer with two fingers. */
@Composable
private fun ReceiptPage(file: File?, onRemove: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Palette.Ground).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(Space.xs), verticalAlignment = Alignment.CenterVertically) {
                val close = stringResource(R.string.costs_close)
                IconButton(onClick = onDismiss, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = close }) { Icon(ShellIcons.close, null, tint = Palette.Ink) }
                Text(stringResource(R.string.receipt_title), Modifier.weight(1f), color = Palette.Ink, style = MaterialTheme.typography.titleMedium)
                val remove = stringResource(R.string.receipt_remove)
                IconButton(onClick = onRemove, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = remove }) { Icon(CostIcons.trash, null, tint = Palette.Error) }
            }
            val picture = rememberPicture(file, PAGE_PX)
            var near by remember { mutableFloatStateOf(1f) }
            var moved by remember { mutableStateOf(Offset.Zero) }
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    near = (near * zoom).coerceIn(1f, 6f)
                    val most = Offset(size.width * (near - 1) / 2, size.height * (near - 1) / 2)
                    moved = Offset((moved.x + pan.x).coerceIn(-most.x, most.x), (moved.y + pan.y).coerceIn(-most.y, most.y))
                }
            }, contentAlignment = Alignment.Center) {
                if (picture != null) Image(picture, stringResource(R.string.receipt_title), Modifier.fillMaxSize().graphicsLayer { scaleX = near; scaleY = near; translationX = moved.x; translationY = moved.y }, contentScale = ContentScale.Fit)
                else CircularProgressIndicator(color = Palette.Accent)
            }
        }
    }
}

/** How long what was bought is under warranty, counted from the day of the bill, or to a day of its own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WarrantyRow(draft: CostDraft) {
    var picking by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(stringResource(R.string.warranty_title), style = MaterialTheme.typography.labelMedium, color = Palette.InkMutedOnGlass)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            PillChip(stringResource(R.string.warranty_none), selected = draft.warrantyUntil == null, onClick = { draft.warranty(null) })
            for ((years, word) in WARRANTY_YEARS) PillChip(stringResource(word), selected = draft.warrantyYears == years, onClick = { draft.warranty(years) })
            val own = draft.warrantyUntil.takeIf { draft.warrantyYears == null }
            PillChip(if (own != null) stringResource(R.string.warranty_until, dayText(own)) else stringResource(R.string.warranty_day), selected = own != null, onClick = { picking = true })
        }
        draft.warrantyUntil?.takeIf { draft.warrantyYears != null }?.let {
            Text(stringResource(R.string.warranty_until, dayText(it)), style = MaterialTheme.typography.bodySmall, color = Palette.InkMutedOnGlass)
        }
    }
    if (picking) DayPicker(draft.warrantyUntil ?: LocalDate.now().plusYears(2), onPick = { draft.warrantyTo(it) }, onDismiss = { picking = false })
}

private val WARRANTY_YEARS = listOf(2 to R.string.warranty_2, 5 to R.string.warranty_5, 10 to R.string.warranty_10)
private const val THUMB_PX = 160
private const val PAGE_PX = 2000
