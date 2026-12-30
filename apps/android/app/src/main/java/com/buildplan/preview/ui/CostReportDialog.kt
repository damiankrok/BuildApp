package com.buildplan.preview.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.buildplan.preview.R
import com.buildplan.preview.costs.BoardFilter
import com.buildplan.preview.costs.BoardSide
import com.buildplan.preview.costs.BoardView
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.photos.JpegSize
import com.buildplan.preview.ui.edit.PlanPdf
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The bills the board shows now, as a PDF: kept on the phone or sent on. What is chosen on the board is what the
 * report holds, and it says so.
 */
@Composable
internal fun CostReportDialog(costs: CostsViewModel, book: CostBook, view: BoardView, choices: CostTargetChoices, house: String, filter: BoardFilter, line: (BoardSide, String) -> String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var withReceipts by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val entries = remember(view) { view.entries.sortedWith(compareBy({ it.cost.date }, { it.cost.createdAtEpochMs })) }
    val pictures = entries.sumOf { it.cost.receipts.size }
    val today = LocalDate.now()
    val chosen = filter.chosen.map { (side, key) -> line(side, key) }
    val count = pluralStringResource(R.plurals.costs_list_count, entries.size, entries.size)
    val words = ReportWords(
        title = stringResource(R.string.report_title), house = house, asOf = stringResource(R.string.report_as_of, dayText(today)),
        scope = listOfNotNull(
            if (entries.isEmpty()) count else stringResource(R.string.report_scope, count, dayText(entries.first().cost.date), dayText(entries.last().cost.date)),
            chosen.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.report_chosen, it.joinToString(", ")) }),
        total = stringResource(R.string.report_total), categories = stringResource(R.string.report_categories), stages = stringResource(R.string.report_stages), bills = stringResource(R.string.report_bills),
        columns = listOf(R.string.report_number, R.string.report_day, R.string.report_what, R.string.report_kind, R.string.report_amount).map { stringResource(it) },
        receipt = { n -> context.getString(R.string.report_receipt, n) }, foot = stringResource(R.string.report_foot), page = { n, of -> context.getString(R.string.house_sheet_page, n, of) },
    )
    val rows = entries.map { e ->
        val c = e.cost
        val category = categoryLabel(c.categoryKey, book.customCategories)
        val detail = listOfNotNull(category.takeUnless { it.equals(c.name, ignoreCase = true) }, targetText(c.target, choices), c.stage?.let { stringResource(it.labelRes()) },
            if (e.amount != c.amount) stringResource(R.string.stats_part_of, com.buildplan.preview.costs.MoneyText.format(c.amount)) else null).joinToString(" · ")
        Triple(c, detail, stringResource(c.type.labelRes()))
    }
    fun report(): CostReport {
        val made = rows.mapIndexed { i, (c, detail, kind) ->
            val papers = if (!withReceipts) emptyList() else c.receipts.mapNotNull(costs::receiptFile).flatMap { PaperPages.jpegs(it, java.io.File(context.cacheDir, "report-pages")) }.mapNotNull { f -> JpegSize.of(f)?.let { ReportReceipt(f, it.first, it.second) } }
            ReportRow(SHORT_DAY.format(c.date), c.name, detail, c.note, kind, entries[i].amount, papers)
        }
        // A side that was chosen from has one line left: that is said at the top, not drawn.
        fun shares(side: BoardSide) = if (filter[side] != null) emptyList() else view.lines[side].orEmpty().map { ReportShare(line(side, it.key), it.amount) }
        return CostReport(words, view.total, shares(BoardSide.CATEGORY), shares(BoardSide.STAGE), made, PlanPdf::wide)
    }
    fun run(work: suspend () -> Boolean) {
        busy = true
        failed = false
        scope.launch {
            val done = withContext(Dispatchers.IO) { try { work() } catch (_: IOException) { false } catch (_: OutOfMemoryError) { false } finally { java.io.File(context.cacheDir, "report-pages").deleteRecursively() } }
            busy = false
            if (done) onDismiss() else failed = true
        }
    }
    val keep = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) run { context.contentResolver.openOutputStream(uri, "wt")?.use { report().writeTo(it); true } ?: false }
    }
    val file = stringResource(R.string.report_file, today.toString())
    AlertDialog(
        modifier = Modifier.touchLens(), onDismissRequest = { if (!busy) onDismiss() }, containerColor = Palette.Sheet,
        title = { Text(stringResource(R.string.report_dialog), color = Palette.Ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Text(words.scope.joinToString("\n"), color = Palette.InkMuted, style = MaterialTheme.typography.bodyMedium)
                if (pictures > 0) Row(Modifier.fillMaxWidth().heightIn(min = Sizes.touch).toggleable(withReceipts, enabled = !busy, role = Role.Switch) { withReceipts = it }, verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.report_receipts, pictures), Modifier.weight(1f), color = Palette.Ink, style = MaterialTheme.typography.bodyLarge)
                    Switch(withReceipts, null, enabled = !busy)
                }
                if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = Palette.Accent, strokeWidth = 2.dp)
                if (failed) Text(stringResource(R.string.report_failed), color = Palette.Error, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                run {
                    val send = share(context, file) { report().writeTo(it) }
                    withContext(Dispatchers.Main) { runCatching { context.startActivity(send) }.isSuccess }
                }
            }) { Text(stringResource(R.string.report_send), color = Palette.Accent) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = { if (runCatching { keep.launch(file) }.isFailure) failed = true }) { Text(stringResource(R.string.report_keep), color = Palette.Ink) }
        },
    )
}

private val SHORT_DAY = java.time.format.DateTimeFormatter.ofPattern("d.MM.yyyy", com.buildplan.preview.PRODUCT_LOCALE)

private fun CostReport.writeTo(out: OutputStream) = PlanPdf.write(sheets(), out)

private const val DIR = "shared-reports"

private fun share(context: Context, name: String, write: (OutputStream) -> Unit): Intent {
    val dir = File(context.cacheDir, DIR).apply { mkdirs() }
    // Only the last one sent is kept: another app may still be reading it.
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, name)
    file.outputStream().use(write)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.diagnostics", file)
    return Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, name.removeSuffix(".pdf"))
        clipData = ClipData.newRawUri(name, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }, null)
}
