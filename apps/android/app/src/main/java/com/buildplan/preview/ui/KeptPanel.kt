package com.buildplan.preview.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.buildplan.preview.BuildConfig
import com.buildplan.preview.PRODUCT_LOCALE
import com.buildplan.preview.R
import com.buildplan.preview.kept.KeptRead
import com.buildplan.preview.ui.edit.EditIcons
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The page of the ⋮ menu behind "Dane i licencje": a copy out, a copy in, and whose work is in the app. */
@Composable
internal fun DataRows(colors: MenuItemColors, onSteps: () -> Unit, onWrite: () -> Unit, onRead: () -> Unit, onLicences: () -> Unit) {
    val rows = listOf(
        Triple(R.string.steps_again, ShellIcons.house, onSteps),
        Triple(R.string.data_write, ShellIcons.receipt, onWrite),
        Triple(R.string.data_read, EditIcons.restore, onRead),
        Triple(R.string.data_licences, ShellIcons.page, onLicences),
    )
    for ((label, icon, act) in rows) DropdownMenuItem(
        text = { Text(stringResource(label), style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { Icon(icon, null, modifier = Modifier.size(Sizes.icon)) },
        colors = colors, onClick = act, modifier = Modifier.heightIn(min = Sizes.touch),
    )
    Text(stringResource(R.string.data_hint, BuildConfig.VERSION_NAME), Modifier.widthIn(max = 280.dp).padding(horizontal = Space.l, vertical = Space.s),
        color = Palette.InkMutedOnGlass, style = MaterialTheme.typography.bodySmall)
}

/** What the two rows open: the phone's own file window. */
internal class KeptDoors(val write: () -> Unit, val read: () -> Unit)

@Composable
internal fun keptDoors(kept: KeptViewModel): KeptDoors {
    val write = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(kept::write) }
    val read = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(kept::read) }
    return KeptDoors(
        write = { write.launch("BuildPlan-${SimpleDateFormat("yyyy-MM-dd", PRODUCT_LOCALE).format(Date())}.zip") },
        // Some file apps know a .zip only as bytes.
        read = { read.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
    )
}

@Composable
internal fun KeptDialog(kept: KeptViewModel) {
    val step = kept.step ?: return
    val busy = step == KeptStep.Writing || step == KeptStep.Reading
    val asking = step is KeptStep.Asking
    val (title, text) = when (step) {
        KeptStep.Writing -> stringResource(R.string.data_writing) to null
        KeptStep.Reading -> stringResource(R.string.data_reading) to null
        is KeptStep.Written -> stringResource(R.string.data_written) to stringResource(R.string.data_written_text, String.format(PRODUCT_LOCALE, "%.1f MB", step.bytes / (1024.0 * 1024.0)))
        KeptStep.NotWritten -> stringResource(R.string.data_not_written) to stringResource(R.string.data_not_written_text)
        is KeptStep.Asking -> stringResource(R.string.data_replace) to stringResource(R.string.data_replace_text, SimpleDateFormat("d MMMM yyyy, HH:mm", PRODUCT_LOCALE).format(Date(step.madeAt)))
        is KeptStep.NotRead -> stringResource(R.string.data_not_read) to stringResource(when (step.why) {
            KeptRead.Newer -> R.string.data_newer
            KeptRead.Full -> R.string.data_full
            KeptRead.NotOurs -> R.string.data_not_ours
            else -> R.string.data_unreadable
        })
    }
    LensControls {
        AlertDialog(
            modifier = Modifier.touchLens(), onDismissRequest = { if (!busy) kept.close() }, containerColor = Palette.Sheet,
            title = { Text(title, color = Palette.Ink) },
            text = { if (busy) CircularProgressIndicator(Modifier.size(28.dp), color = Palette.Accent, strokeWidth = 3.dp) else if (text != null) Text(text, color = Palette.InkMuted) },
            confirmButton = {
                if (!busy) TextButton(onClick = { if (asking) kept.startAnew() else kept.close() }) { Text(stringResource(if (asking) R.string.data_replace_yes else R.string.data_ok), color = Palette.Accent) }
            },
            dismissButton = if (asking) ({ TextButton(onClick = kept::close) { Text(stringResource(R.string.house_edit_cancel), color = Palette.Ink) } }) else null,
        )
    }
}

/** Whose work is in the app: what it is, its licence, and where its text lies among the assets. */
internal class Licence(val name: String, val licence: String, val text: String)

internal val LICENCES = listOf(
    Licence("Android Jetpack, Jetpack Compose, Material 3", "Apache 2.0", "Apache-2.0.txt"),
    Licence("Kotlin, kotlinx.coroutines, kotlinx.serialization", "Apache 2.0", "Apache-2.0.txt"),
    Licence("Filament", "Apache 2.0", "Apache-2.0.txt"),
    Licence("Javet", "Apache 2.0", "Apache-2.0.txt"),
    Licence("Node.js", "MIT i inne", "Node.js-LICENSE.txt"),
    Licence("V8", "BSD", "V8-LICENSE.txt"),
    Licence("ONNX Runtime", "MIT", "onnxruntime-LICENSE.txt"),
    Licence("ONNX Runtime: biblioteki w nim użyte", "różne", "onnxruntime-ThirdPartyNotices.txt"),
    Licence("PaddleOCR", "Apache 2.0", "PaddleOCR-LICENSE-Apache-2.0.txt"),
    Licence("PP-OCRv6", "Apache 2.0", "PaddleOCR-PP-OCRv6-NOTICE.txt"),
    Licence("libwebp", "BSD", "libwebp-NOTICE.txt"),
    Licence("resvg", "MPL 2.0", "resvg-NOTICE.txt"),
    Licence("Biblioteki JavaScript", "MIT, BSD, Apache 2.0", "javascript-LICENSES.txt"),
    Licence("Barlow", "SIL Open Font License 1.1", "barlow-OFL.txt"),
    Licence("Barlow Condensed", "SIL Open Font License 1.1", "barlow-condensed-OFL.txt"),
)

/** The list, and over it the text of the one that was touched. */
@Composable
internal fun LicencesDialog(onDismiss: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val back = { if (open != null) open = null else onDismiss() }
    val context = LocalContext.current
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Palette.Ground).safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(Space.xs), verticalAlignment = Alignment.CenterVertically) {
                val word = stringResource(R.string.analyzer_back)
                IconButton(onClick = back, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = word }) { Icon(ShellIcons.back, null, tint = Palette.Ink) }
                Text(LICENCES.firstOrNull { it.name == open }?.name ?: stringResource(R.string.data_licences), Modifier.weight(1f).semantics { heading() },
                    color = Palette.Ink, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val shown = LICENCES.firstOrNull { it.name == open }
            if (shown == null) LazyColumn(Modifier.fillMaxSize()) {
                items(LICENCES) { l ->
                    Column(Modifier.fillMaxWidth().heightIn(min = Sizes.touch).clickable(role = Role.Button) { open = l.name }.padding(horizontal = Space.l, vertical = Space.s), verticalArrangement = Arrangement.Center) {
                        Text(l.name, color = Palette.Ink, style = MaterialTheme.typography.bodyLarge)
                        Text(l.licence, color = Palette.InkMuted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else {
                // Some are thousands of lines long: only those on the screen are laid out.
                val lines by produceState(emptyList<String>(), shown) { value = withContext(Dispatchers.IO) { linesOf(context, shown.text) } }
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = Space.l)) { items(lines) { Text(it, color = Palette.InkMuted, style = MaterialTheme.typography.bodySmall) } }
            }
        }
    }
}

private fun linesOf(context: Context, name: String): List<String> = try {
    context.assets.open("licenses/$name").bufferedReader().use { it.readLines() }
} catch (e: IOException) {
    listOf(e.message ?: name)
}
