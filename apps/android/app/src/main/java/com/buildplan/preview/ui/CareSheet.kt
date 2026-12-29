package com.buildplan.preview.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.care.CareReminders
import com.buildplan.preview.care.CareSchedule
import com.buildplan.preview.care.CareTask
import com.buildplan.preview.care.Warranty
import com.buildplan.preview.costs.CostBook
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * What a finished house asks for: its inspections, each with the day it comes round, and the warranties that came with
 * the bills. One touch says "done" and gives the day; the phone reminds by itself.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CareSheet(care: CareViewModel, bills: CostBook?, onBill: (String) -> Unit, onDismiss: () -> Unit) = LensControls {
    val book = care.book
    val today = LocalDate.now()
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(CareReminders.allowed(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = CareReminders.allowed(context) }
    var asked by rememberSaveable { mutableStateOf(false) }
    // Asked once, when there is first something to remind of; never on opening the sheet.
    fun mayRemind() { if (!allowed && Build.VERSION.SDK_INT >= 33 && !asked) { asked = true; ask.launch(Manifest.permission.POST_NOTIFICATIONS) } }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (adding) adding = false else onDismiss() }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Palette.Scrim.copy(alpha = 0.6f)).pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false).consume()
                do { val event = awaitPointerEvent(); event.changes.forEach { it.consume() } } while (event.changes.any { it.pressed })
                onDismiss()
            }
        }.clearAndSetSemantics { })
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().imePadding().padding(top = Space.s), contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.widthIn(max = Sizes.contentMax).fillMaxWidth().heightIn(max = maxHeight).touchLens().solidToFinger()
                .background(Palette.Sheet, RoundedCornerShape(topStart = Radius.sheet, topEnd = Radius.sheet)).navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.xs, top = Space.m), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.care_title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = Palette.Ink)
                    val close = stringResource(R.string.costs_close)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = close }) { Icon(ShellIcons.close, null, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall)) }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = Space.l).padding(bottom = Space.l), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    if (care.trouble) Text(stringResource(R.string.care_trouble), color = Palette.Error, style = MaterialTheme.typography.bodyMedium)
                    val counted = book?.tasks.orEmpty().any { it.last != null } || bills?.costs.orEmpty().any { it.warrantyUntil != null }
                    if (counted && !allowed) Row(Modifier.fillMaxWidth().background(PLATE, RoundedCornerShape(Radius.tile)).padding(start = Space.m, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.care_silent), Modifier.weight(1f).padding(vertical = Space.s), color = Palette.Ink, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = {
                            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                        }) { Text(stringResource(R.string.care_allow), color = Palette.Accent) }
                    }
                    Head(stringResource(R.string.care_inspections))
                    for (t in book?.inOrder.orEmpty()) TaskRow(t, today, onDone = { picking = t.id })
                    if (book != null) {
                        if (adding) OwnTask(onAdd = { name, months -> care.add(name, months); adding = false }, onCancel = { adding = false })
                        else TextButton(onClick = { adding = true }, contentPadding = PaddingValues(end = Space.m)) { Icon(CostIcons.plus, null, tint = Palette.Accent, modifier = Modifier.size(Sizes.iconSmall)); Text(stringResource(R.string.care_add), Modifier.padding(start = Space.xs), color = Palette.Accent) }
                    }
                    Text(stringResource(R.string.care_law), color = Palette.InkMuted, style = MaterialTheme.typography.bodySmall)
                    Head(stringResource(R.string.care_warranties))
                    val warranties = remember(bills, today) { bills?.let { Warranty.of(it, today) }.orEmpty() }
                    if (warranties.isEmpty()) Text(stringResource(R.string.care_warranties_none), color = Palette.InkMuted, style = MaterialTheme.typography.bodyMedium)
                    for (w in warranties) {
                        val over = w.over(today)
                        Row(Modifier.fillMaxWidth().heightIn(min = Sizes.touch).clickable(role = Role.Button) { onBill(w.costId) }.padding(vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(w.name, color = if (over) Palette.InkMuted else Palette.Ink, style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(if (over) R.string.care_warranty_over else R.string.warranty_until, dayText(w.until)), color = if (!over && w.until <= today.plusDays(CareSchedule.WARRANTY_DAYS)) Palette.Accent else Palette.InkMuted, style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(ShellIcons.chevronRight, null, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall))
                        }
                    }
                }
            }
        }
    }
    val chosen = book?.tasks?.firstOrNull { it.id == picking }
    if (chosen != null) DayPicker(chosen.last ?: today, onPick = { care.done(chosen.id, it); mayRemind() }, onDismiss = { picking = null },
        other = when {
            chosen.kind == null -> stringResource(R.string.care_remove) to { care.remove(chosen.id) }
            chosen.last != null -> stringResource(R.string.care_forget) to { care.done(chosen.id, null) }
            else -> null
        })
}

@Composable
private fun Head(text: String) = Text(text, Modifier.padding(top = Space.m).semantics { heading() }, color = Palette.Ink, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

@Composable
private fun taskName(t: CareTask) = t.kind?.let { stringResource(it.labelRes()) } ?: t.name.orEmpty()

@Composable
private fun everyText(months: Int): String = when (months) {
    6 -> stringResource(R.string.care_every_half)
    12 -> stringResource(R.string.care_every_year)
    24 -> stringResource(R.string.care_every_2)
    60 -> stringResource(R.string.care_every_5)
    else -> stringResource(R.string.care_every_months, months)
}

/** The name, and under it when it comes round; one word to say it has been done. */
@Composable
private fun TaskRow(t: CareTask, today: LocalDate, onDone: () -> Unit) {
    val next = t.next
    val days = next?.let { ChronoUnit.DAYS.between(today, it) }
    val more = when {
        next == null -> stringResource(R.string.care_no_day, everyText(t.everyMonths))
        days!! < 0 -> stringResource(R.string.care_late, dayText(next))
        else -> stringResource(R.string.care_next, dayText(next), everyText(t.everyMonths))
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
        Column(Modifier.weight(1f).padding(vertical = Space.xs)) {
            Text(taskName(t), color = Palette.Ink, style = MaterialTheme.typography.bodyLarge)
            Text(more, color = if (days != null && days < 0) Palette.Error else if (days != null && days <= CareSchedule.SOON_DAYS) Palette.Accent else Palette.InkMuted, style = MaterialTheme.typography.bodySmall)
        }
        PillChip(stringResource(if (next == null) R.string.care_set else R.string.care_done), selected = false, role = Role.Button, onClick = onDone)
    }
}

/** An inspection of the owner's own: what it is and how often. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OwnTask(onAdd: (String, Int) -> Unit, onCancel: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var months by rememberSaveable { mutableIntStateOf(12) }
    Column(Modifier.fillMaxWidth().background(PLATE, RoundedCornerShape(Radius.tile)).padding(Space.m), verticalArrangement = Arrangement.spacedBy(Space.s)) {
        GlassField(name, { name = it.take(CareTask.MAX_NAME) }, stringResource(R.string.care_own_name), placeholder = stringResource(R.string.care_own_example))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (m in listOf(6, 12, 24, 60)) PillChip(everyText(m), selected = months == m, onClick = { months = m })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text(stringResource(R.string.costs_cancel), color = Palette.InkMuted) }
            TextButton(onClick = { onAdd(name, months) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.care_own_add), color = if (name.isNotBlank()) Palette.Accent else Palette.InkMuted) }
        }
    }
}

private val PLATE = Palette.Ink.copy(alpha = 0.06f)
