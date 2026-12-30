package com.buildplan.preview.ui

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
import androidx.compose.runtime.mutableIntStateOf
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
import com.buildplan.preview.costs.PaperResult
import com.buildplan.preview.costs.ReceiptStore
import java.io.File
import java.io.InputStream
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The one file the camera writes a receipt to; it is brought into the papers' own folder and goes. */
private fun cameraFile(context: android.content.Context) = File(File(context.filesDir, "photo-camera"), "receipt.jpg")

internal fun PaperResult.Failed.wordRes(): Int = when (this) {
    PaperResult.Failed.FULL -> R.string.receipt_full
    PaperResult.Failed.BIG -> R.string.receipt_big
    PaperResult.Failed.UNREADABLE -> R.string.receipt_failed
}

/** The receipt of a bill: what is kept of it, and the ways to add a page. */
@Composable
internal fun ReceiptRow(costs: CostsViewModel, draft: CostDraft) = PapersRow(
    stringResource(R.string.receipt_title), draft.receipts, Cost.MAX_RECEIPTS, costs.receiptBusy, costs.receiptProblem, costs::receiptFile,
    onAdd = costs::addReceipts, onFailed = costs::receiptFailed, onRemove = { draft.receipts = draft.receipts - it },
)

/** Papers — a receipt, an invoice, a report, a warranty card: photographed, chosen from the gallery or a PDF file. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PapersRow(
    title: String, papers: List<String>, most: Int, busy: Boolean, problem: Int?, file: (String) -> File?,
    onAdd: (List<() -> InputStream?>, () -> Unit) -> Unit, onFailed: () -> Unit, onRemove: (String) -> Unit,
) {
    val context = LocalContext.current
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val taking = cameraFile(context)
        if (taken) onAdd(listOf { taking.inputStream() }) { taking.delete() } else taking.delete()
    }
    fun chosen(uris: List<android.net.Uri>) { if (uris.isNotEmpty()) onAdd(uris.map { uri -> { context.contentResolver.openInputStream(uri) } }) {} }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { chosen(it) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { chosen(it) }
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = Palette.InkMutedOnGlass)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            papers.forEachIndexed { i, name ->
                val pdf = ReceiptStore.isPdf(name)
                val word = stringResource(if (pdf) R.string.receipt_show_file else R.string.receipt_show, i + 1)
                val picture = rememberPicture(file(name), THUMB_PX)
                Box(Modifier.size(56.dp).clip(RoundedCornerShape(Radius.control)).background(Palette.Ink.copy(alpha = 0.08f)).border(1.dp, Palette.GlassRimHigh, RoundedCornerShape(Radius.control))
                    .clickable(role = Role.Button) { opened = name }.semantics { contentDescription = word }, contentAlignment = Alignment.Center) {
                    if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(if (pdf) ShellIcons.page else ShellIcons.receipt, null, tint = Palette.InkMutedOnGlass)
                    if (pdf) Text("PDF", Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Palette.Ground.copy(alpha = 0.78f)), color = Palette.Ink, style = MaterialTheme.typography.labelSmall,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            if (busy) Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), color = Palette.Accent, strokeWidth = 2.dp) }
            if (papers.size < most) {
                PillChip(stringResource(R.string.receipt_camera), selected = false, role = Role.Button, icon = CostIcons.camera, enabled = !busy, onClick = {
                    val taking = cameraFile(context)
                    taking.parentFile?.mkdirs()
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.photos", taking)
                    // A phone without a camera app says so instead of ending ours.
                    if (runCatching { camera.launch(uri) }.isFailure) onFailed()
                })
                PillChip(stringResource(R.string.receipt_pick), selected = false, role = Role.Button, icon = PhotoIcons.picture, enabled = !busy, onClick = {
                    if (runCatching { picker.launch("image/*") }.isFailure) onFailed()
                })
                PillChip(stringResource(R.string.receipt_file), selected = false, role = Role.Button, icon = ShellIcons.page, enabled = !busy, onClick = {
                    if (runCatching { files.launch(arrayOf("application/pdf", "image/*")) }.isFailure) onFailed()
                })
            }
        }
        problem?.let { Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodySmall, color = Palette.Error) }
    }
    opened?.let { name ->
        if (name !in papers) opened = null
        else PaperView(title, file(name), onRemove = { onRemove(name); opened = null }, onDismiss = { opened = null })
    }
}

/** One paper over the whole screen, brought nearer with two fingers; a PDF is turned page by page. */
@Composable
private fun PaperView(title: String, file: File?, onRemove: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Palette.Ground).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(Space.xs), verticalAlignment = Alignment.CenterVertically) {
                val close = stringResource(R.string.costs_close)
                IconButton(onClick = onDismiss, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = close }) { Icon(ShellIcons.close, null, tint = Palette.Ink) }
                Text(title, Modifier.weight(1f), color = Palette.Ink, style = MaterialTheme.typography.titleMedium)
                val remove = stringResource(R.string.receipt_remove)
                IconButton(onClick = onRemove, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = remove }) { Icon(CostIcons.trash, null, tint = Palette.Error) }
            }
            var page by rememberSaveable { mutableIntStateOf(0) }
            // Pages of the paper; 0: it cannot be shown (a PDF with a password, or broken).
            val pages = produceState<Int?>(null, file) { value = file?.let { withContext(Dispatchers.IO) { PaperPages.count(it) } } ?: 0 }.value
            val picture = rememberPicture(file, PAGE_PX, page)
            var near by remember(page) { mutableFloatStateOf(1f) }
            var moved by remember(page) { mutableStateOf(Offset.Zero) }
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().pointerInput(page) {
                detectTransformGestures { _, pan, zoom, _ ->
                    near = (near * zoom).coerceIn(1f, 6f)
                    val most = Offset(size.width * (near - 1) / 2, size.height * (near - 1) / 2)
                    moved = Offset((moved.x + pan.x).coerceIn(-most.x, most.x), (moved.y + pan.y).coerceIn(-most.y, most.y))
                }
            }, contentAlignment = Alignment.Center) {
                when {
                    picture != null -> Image(picture, title, Modifier.fillMaxSize().graphicsLayer { scaleX = near; scaleY = near; translationX = moved.x; translationY = moved.y }, contentScale = ContentScale.Fit)
                    pages == 0 -> Text(stringResource(R.string.receipt_unshown), Modifier.padding(Space.l), color = Palette.InkMuted, style = MaterialTheme.typography.bodyLarge)
                    else -> CircularProgressIndicator(color = Palette.Accent)
                }
            }
            if (pages != null && pages > 1) Row(Modifier.fillMaxWidth().padding(Space.xs), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                val before = stringResource(R.string.receipt_page_before)
                val after = stringResource(R.string.receipt_page_after)
                IconButton(onClick = { page-- }, enabled = page > 0, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = before }) { Icon(ShellIcons.chevronRight, null, Modifier.graphicsLayer { rotationZ = 180f }, tint = if (page > 0) Palette.Ink else Palette.InkFaint) }
                Text(stringResource(R.string.receipt_page, page + 1, pages), Modifier.padding(horizontal = Space.m), color = Palette.Ink, style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { page++ }, enabled = page < pages - 1, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = after }) { Icon(ShellIcons.chevronRight, null, tint = if (page < pages - 1) Palette.Ink else Palette.InkFaint) }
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
