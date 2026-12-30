package com.buildplan.preview.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buildplan.preview.PRODUCT_LOCALE
import com.buildplan.preview.R
import com.buildplan.preview.care.CareBook
import com.buildplan.preview.care.CareKind
import com.buildplan.preview.care.CareReminders
import com.buildplan.preview.care.CareSchedule
import com.buildplan.preview.care.CareTask
import com.buildplan.preview.care.Warranty
import com.buildplan.preview.costs.CostBook
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.absoluteValue

/**
 * What a finished house asks for (1433), as one card with "Dodaj koszt" (1435): the same glass growing out of the place
 * it was asked from, the same figure on its dimension line, the same tiles and chips. The figure is the days to the
 * nearest term; the tiles are the inspections and the warranties; a tile opens what is written of it, in the same glass.
 *
 * @param about the element of the house it was asked for from: its name and what is looked at there.
 */
@Composable
internal fun CareCardHost(care: CareViewModel, bills: CostBook?, overHouse: Boolean, about: CareAbout?, nameOf: @Composable (String) -> String?, onBill: (String) -> Unit) {
    val motion = LocalMotionPolicy.current
    val open = care.open
    val progress = remember { Animatable(if (open) 1f else 0f) }
    LaunchedEffect(open) {
        if (open) {
            care.alive = true
            if (motion.reduced) progress.snapTo(1f) else progress.animateTo(1f, motion.morphOpen())
        } else {
            if (motion.reduced) progress.snapTo(0f) else progress.animateTo(0f, motion.morphClose())
            care.alive = false
        }
    }
    if (!open && !care.alive) return
    val book = care.book
    val end = remember(care.origin) { care.origin?.let { MorphEnd(it, Palette.GlassLight, Radius.tile, Depth.panel) } }
    var asking by rememberSaveable { mutableStateOf<Asking?>(null) }
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(CareReminders.allowed(context)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = CareReminders.allowed(context) }
    var asked by rememberSaveable { mutableStateOf(false) }
    // Asked once, when there is first something to remind of; never on opening the card.
    fun saved() { if (!allowed && Build.VERSION.SDK_INT >= 33 && !asked) { asked = true; ask.launch(Manifest.permission.POST_NOTIFICATIONS) } }
    fun back() { if (care.draft?.changed == true) asking = Asking.LEAVE else care.back() }
    BackHandler(enabled = open) { back() }
    asking?.let { what ->
        val draft = care.draft
        if (draft == null) asking = null
        else LensControls {
            AlertDialog(
                modifier = Modifier.touchLens(), onDismissRequest = { asking = null }, containerColor = Palette.Sheet,
                title = { Text(stringResource(when { what == Asking.LEAVE -> R.string.care_leave_title; draft.known != null -> R.string.care_forget_title; draft.warranty -> R.string.care_warranty_remove; else -> R.string.care_remove }), color = Palette.Ink) },
                text = { Text(if (what == Asking.LEAVE) stringResource(R.string.costs_discard_detail) else draft.known?.let { stringResource(it.labelRes()) } ?: draft.name, color = Palette.InkMuted) },
                confirmButton = {
                    TextButton(onClick = { asking = null; if (what == Asking.LEAVE) care.leave() else care.remove() }) {
                        Text(stringResource(if (what == Asking.LEAVE) R.string.costs_discard else R.string.costs_delete), color = Palette.Error)
                    }
                },
                dismissButton = { TextButton(onClick = { asking = null }) { Text(stringResource(R.string.costs_resume), color = Palette.Accent) } },
            )
        }
    }
    GlassCard(progress, open, end, overHouse, onAway = { if (care.open) back() }) { live, _ ->
        AnimatedContent(
            targetState = care.draft,
            contentAlignment = Alignment.BottomStart,
            transitionSpec = { (fadeIn(motion.enterDelayed()) togetherWith fadeOut(motion.exit())).using(SizeTransform(clip = true) { _, _ -> motion.reframe() }) },
            label = "care",
        ) { draft ->
            if (draft != null) CareForm(care, draft, nameOf, onSaved = ::saved, onRemove = { asking = Asking.REMOVE }, onCancel = ::back)
            else CareOverview(care, book, bills, about, silent = !allowed, live = live, onBill = onBill)
        }
    }
}

private enum class Asking { LEAVE, REMOVE }

/** The element the card stands open for. */
internal class CareAbout(val id: String, val name: String, val kinds: List<CareKind>)

private val DAY = DateTimeFormatter.ofPattern("d.MM.yyyy", PRODUCT_LOCALE)
private val MONTH = DateTimeFormatter.ofPattern("LLL yyyy", PRODUCT_LOCALE)

/** How near a term is, in as few words as a tile has room for. */
@Composable
internal fun termText(day: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, day)
    return when {
        days < 0 -> stringResource(R.string.care_term_late)
        days == 0L -> stringResource(R.string.care_term_today)
        days <= NEAR_DAYS -> pluralStringResource(R.plurals.care_term_days, days.toInt(), days.toInt())
        else -> MONTH.format(day)
    }
}

private const val NEAR_DAYS = 60L

@Composable
internal fun taskName(t: CareTask) = t.kind?.let { stringResource(it.labelRes()) } ?: t.name.orEmpty()

internal val CareKind.emoji: String get() = when (this) {
    CareKind.CHIMNEY -> "🧹"
    CareKind.GAS -> "🔥"
    CareKind.HEATING -> "♨️"
    CareKind.BUILDING -> "🏠"
    CareKind.ELECTRICAL -> "⚡"
}
private const val OWN_TASK = "🔧"
private const val WARRANTY = "🛡️"

/** The figure of the card, as the amount is of the cost card: large, on a dimension line, its unit quieter after it. */
@Composable
private fun Figure(figure: String, unit: String?, wrong: Boolean, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val room = with(density) { maxWidth.toPx() } - (unit?.let { measurer.measure(it, Measure.amountUnit, maxLines = 1).size.width + with(density) { Space.s.toPx() } } ?: 0f)
        val style = remember(figure, room, measurer) {
            val size = listOf(44.sp, 40.sp, 36.sp, 32.sp, 28.sp, 24.sp).firstOrNull { measurer.measure(figure, Measure.amount.copy(fontSize = it), maxLines = 1).size.width <= room } ?: 20.sp
            Measure.amount.copy(fontSize = size, lineHeight = size * 1.1f)
        }
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Text(figure, style = style, color = if (wrong) Palette.Error else Palette.Ink, maxLines = 1)
                if (unit != null) Text(unit, Modifier.offset(y = (-3).dp), style = Measure.amountUnit, color = Palette.InkMutedOnGlass, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DimensionLine(focused = false, error = wrong, ticks = true, modifier = Modifier.padding(top = Space.xxs))
        }
    }
}

/** The nearest term there is: an inspection, or the end of a warranty still running. */
private class Nearest(val name: String, val day: LocalDate, val open: () -> Unit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CareOverview(care: CareViewModel, book: CareBook?, bills: CostBook?, about: CareAbout?, silent: Boolean, live: Boolean, onBill: (String) -> Unit) {
    val today = LocalDate.now()
    val context = LocalContext.current
    val title = stringResource(R.string.care_title)
    val tasks = book?.inOrder.orEmpty().filter { about == null || it.kind in about.kinds || it.objectId == about.id }
    val every = remember(bills, book, today) { Warranty.of(bills, book, today) }
    val warranties = every.filter { about == null || it.objectId == about.id }
    fun show(w: Warranty) { if (w.costId != null) onBill(w.costId) else book?.warranties?.firstOrNull { it.id == w.id }?.let(care::write) }
    val nearest = (tasks.mapNotNull { t -> t.next?.let { Nearest(taskName(t), it) { care.write(t) } } } + warranties.filter { !it.over(today) }.map { w -> Nearest(w.name, w.until) { show(w) } }).minByOrNull { it.day }
    Column(Modifier.fillMaxWidth().semantics { paneTitle = title }) {
        val scroll = rememberScrollState()
        Column(
            Modifier.weight(1f, fill = false).fadeContentBelowFold(scroll).verticalScroll(scroll).padding(horizontal = Space.l).padding(top = Space.m, bottom = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // What it was opened for; put away, the card is of the whole house.
                if (about != null) Row(
                    Modifier.widthIn(max = 190.dp).heightIn(min = 40.dp).clip(RoundedCornerShape(Radius.pill)).background(Palette.AccentWash).border(1.dp, Palette.Accent, RoundedCornerShape(Radius.pill))
                        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.care_whole_house)) { care.about = null }.padding(start = Space.m, end = Space.s),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs),
                ) {
                    Text(about.name, Modifier.weight(1f, fill = false), color = Palette.Ink, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(ShellIcons.close, null, tint = Palette.InkMutedOnGlass, modifier = Modifier.size(16.dp))
                }
            }
            if (nearest != null) {
                val days = ChronoUnit.DAYS.between(today, nearest.day).toInt()
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.control)).clickable(role = Role.Button, enabled = live, onClick = nearest.open).semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                        Figure(days.absoluteValue.toString(), pluralStringResource(if (days < 0) R.plurals.care_days_late else R.plurals.care_days, days.absoluteValue), wrong = days < 0)
                        Text(nearest.name, color = Palette.InkMutedOnGlass, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DayChip(DAY.format(nearest.day))
                }
            } else Text(stringResource(R.string.care_nothing_yet), color = Palette.InkMutedOnGlass, style = MaterialTheme.typography.bodyMedium)
            if (care.trouble) Text(stringResource(R.string.care_trouble), color = Palette.Error, style = MaterialTheme.typography.bodyMedium)
            if (silent && nearest != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.control)).background(Palette.Ink.copy(alpha = 0.06f)).padding(start = Space.m), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.care_silent), Modifier.weight(1f).padding(vertical = Space.s), color = Palette.Ink, style = MaterialTheme.typography.bodySmall)
                CardTextAction(stringResource(R.string.care_allow), color = Palette.Accent, onClick = {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                })
            }
            if (book != null) {
                FieldLabel(stringResource(R.string.care_inspections), Modifier.padding(top = Space.xs))
                Tiles(tasks.map { t ->
                    val next = t.next
                    Tile(t.kind?.emoji ?: OWN_TASK, taskName(t), if (next == null) stringResource(R.string.care_set) else termText(next, today),
                        when { next == null -> Mood.EMPTY; next < today -> Mood.LATE; next <= today.plusDays(CareSchedule.SOON_DAYS) -> Mood.SOON; else -> Mood.FINE }, t.papers.isNotEmpty()) { care.write(t) }
                } + Tile(null, stringResource(R.string.care_add), null, Mood.EMPTY, false) { care.writeNew(warranty = false) })
                FieldLabel(stringResource(R.string.care_warranties), Modifier.padding(top = Space.xs))
                val pictures = remember(bills) { bills?.costs.orEmpty().associate { it.id to CategoryIcons.of(it.categoryKey) } }
                Tiles(warranties.map { w ->
                    Tile(w.costId?.let(pictures::get) ?: WARRANTY, w.name, if (w.over(today)) stringResource(R.string.care_term_over) else termText(w.until, today),
                        when { w.over(today) -> Mood.OVER; w.until <= today.plusDays(CareSchedule.WARRANTY_DAYS) -> Mood.SOON; else -> Mood.FINE }, w.papers > 0) { show(w) }
                } + Tile(null, stringResource(R.string.care_warranty_add), null, Mood.EMPTY, false) { care.writeNew(warranty = true, name = about?.name.orEmpty()) })
                if (about == null) Text(stringResource(R.string.care_law), Modifier.padding(top = Space.xs), color = Palette.InkMutedOnGlass, style = MaterialTheme.typography.bodySmall)
            }
        }
        Foot {
            Spacer(Modifier.weight(1f))
            InkButton(stringResource(R.string.costs_close), onClick = care::back, modifier = Modifier.widthIn(min = 120.dp))
        }
    }
}

/** The day at the end of the figure's line, in the look of the cost card's own. */
@Composable
private fun DayChip(text: String) {
    val shape = RoundedCornerShape(Radius.pill)
    Row(Modifier.border(1.dp, Palette.GlassRimHigh, shape).padding(start = Space.s, end = Space.m, top = Space.xs, bottom = Space.xs), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        if (LocalDensity.current.fontScale < 1.15f) Icon(CostIcons.calendar, null, tint = Palette.InkMutedOnGlass, modifier = Modifier.size(Sizes.iconSmall))
        Text(text, style = MaterialTheme.typography.labelLarge, color = Palette.Ink, maxLines = 1)
    }
}

/** The card's foot: a hairline where the scroll ends, and the actions, always in reach. */
@Composable
private fun Foot(actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.GlassRimLow))
    Row(Modifier.fillMaxWidth().padding(start = Space.xs, end = Space.m, top = Space.xs, bottom = Space.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xxs), content = actions)
}

private enum class Mood { EMPTY, FINE, SOON, LATE, OVER }
private class Tile(val emoji: String?, val name: String, val state: String?, val mood: Mood, val papers: Boolean, val onClick: () -> Unit)

/** The tiles of the categories, with a second line that says when. */
@Composable
private fun Tiles(tiles: List<Tile>) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val columns = (maxWidth / (104.dp * LocalDensity.current.fontScale.coerceAtMost(1.35f))).toInt().coerceIn(2, 5)
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        for (row in tiles.chunked(columns)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            for (t in row) CareTile(t, Modifier.weight(1f))
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun CareTile(t: Tile, modifier: Modifier) {
    val shape = RoundedCornerShape(Radius.control)
    val rim = when (t.mood) { Mood.LATE -> Palette.Error; Mood.SOON -> Palette.Accent; else -> null }
    Column(
        modifier.heightIn(min = 92.dp).clip(shape).background(if (t.mood == Mood.SOON) Palette.AccentWash else Palette.Ink.copy(alpha = 0.06f))
            .then(if (rim != null) Modifier.border(1.5.dp, rim, shape) else Modifier)
            .clickable(role = Role.Button, onClick = t.onClick).padding(horizontal = Space.xs, vertical = Space.s),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box {
            if (t.emoji != null) EmojiGlyph(t.emoji, 24.dp) else Icon(CostIcons.plus, null, tint = Palette.Accent, modifier = Modifier.size(24.dp))
            if (t.papers) Icon(ShellIcons.receipt, stringResource(R.string.care_has_papers), tint = Palette.InkMutedOnGlass, modifier = Modifier.align(Alignment.TopEnd).offset(x = 18.dp).size(14.dp))
        }
        Text(t.name, color = if (t.emoji == null) Palette.Accent else if (t.mood == Mood.OVER) Palette.InkMutedOnGlass else Palette.Ink, style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (t.state != null) Text(t.state, color = when (t.mood) { Mood.LATE -> Palette.Error; Mood.EMPTY -> Palette.Accent; Mood.OVER -> Palette.InkMutedOnGlass; else -> Palette.Ink },
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One inspection or one warranty, written down as a cost is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CareForm(care: CareViewModel, draft: CareDraft, nameOf: @Composable (String) -> String?, onSaved: () -> Unit, onRemove: () -> Unit, onCancel: () -> Unit) {
    val today = LocalDate.now()
    var picking by rememberSaveable { mutableStateOf<Picking?>(null) }
    val title = draft.known?.let { stringResource(it.labelRes()) } ?: stringResource(if (draft.warranty) R.string.warranty_title else R.string.care_own)
    Column(Modifier.fillMaxWidth().semantics { paneTitle = title }) {
        val scroll = rememberScrollState()
        Column(
            Modifier.weight(1f, fill = false).fadeContentBelowFold(scroll).verticalScroll(scroll).padding(horizontal = Space.l).padding(top = Space.m, bottom = Space.m),
            verticalArrangement = Arrangement.spacedBy(Space.s),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                EmojiGlyph(draft.known?.emoji ?: if (draft.warranty) WARRANTY else OWN_TASK, 24.dp)
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Palette.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val end = draft.end
            Figure(end?.let(DAY::format) ?: "–", if (end == null) null else stringResource(if (draft.warranty) R.string.care_figure_until else R.string.care_figure_next), wrong = end != null && end < today)
            if (draft.known == null) GlassField(draft.name, { draft.name = it.take(CareTask.MAX_NAME) }, stringResource(if (draft.warranty) R.string.care_warranty_name else R.string.care_own_name),
                placeholder = stringResource(if (draft.warranty) R.string.care_warranty_example else R.string.care_own_example))
            Section(stringResource(if (draft.warranty) R.string.care_from else R.string.care_last))  {
                PillChip(stringResource(R.string.care_today), selected = draft.day == today, onClick = { draft.day = today })
                val other = draft.day?.takeIf { it != today }
                PillChip(other?.let { dayText(it) } ?: stringResource(R.string.care_other_day), selected = other != null, icon = CostIcons.calendar, onClick = { picking = Picking.DAY })
            }
            if (draft.warranty) Section(stringResource(R.string.care_how_long)) {
                for ((years, word) in CARE_YEARS) PillChip(stringResource(word), selected = draft.years == years, onClick = { draft.years = years; if (draft.day == null) draft.day = today })
                val own = draft.lastDay.takeIf { draft.years == null }
                PillChip(if (own != null) stringResource(R.string.warranty_until, dayText(own)) else stringResource(R.string.warranty_day), selected = own != null, onClick = { picking = Picking.UNTIL })
            } else Section(stringResource(R.string.care_how_often)) {
                for (m in (listOf(6, 12, 24, 60) + draft.everyMonths).distinct().sorted()) PillChip(everyText(m), selected = draft.everyMonths == m, onClick = { draft.everyMonths = m })
            }
            PapersRow(stringResource(if (draft.warranty) R.string.care_papers_warranty else R.string.care_papers), draft.papers, CareTask.MAX_PAPERS, care.paperBusy, care.paperProblem, care::paperFile,
                onAdd = care::addPapers, onFailed = care::paperFailed, onRemove = { draft.papers = draft.papers - it })
            draft.objectId?.let { id -> nameOf(id) }?.let { name ->
                Section(stringResource(R.string.care_of)) { PillChip(name, selected = true, role = Role.Button, onClick = { draft.objectId = null }) }
            }
        }
        val hint = when { draft.nameMissing -> R.string.care_name_missing; !draft.canSave -> R.string.care_end_wrong; else -> null }
        if (hint != null) Text(stringResource(hint), Modifier.padding(horizontal = Space.l, vertical = Space.xs), style = MaterialTheme.typography.bodySmall, color = Palette.InkMutedOnGlass)
        Foot {
            Spacer(Modifier.weight(1f))
            if (draft.id != null && (draft.known == null || draft.day != null)) IconAction(CostIcons.trash, stringResource(if (draft.known != null) R.string.care_forget else if (draft.warranty) R.string.care_warranty_remove else R.string.care_remove), tint = Palette.Error, onClick = onRemove)
            CardTextAction(stringResource(R.string.costs_cancel), color = Palette.Ink, onClick = onCancel)
            InkButton(stringResource(R.string.costs_save), onClick = { if (care.save()) onSaved() }, enabled = draft.canSave && !care.paperBusy,
                disabledContainer = Color.Transparent, disabledBorder = Palette.RuleEmpty, modifier = Modifier.widthIn(min = 120.dp))
        }
    }
    when (picking) {
        Picking.DAY -> DayPicker(draft.day ?: today, onPick = { draft.day = it }, onDismiss = { picking = null })
        Picking.UNTIL -> DayPicker(draft.end ?: today.plusYears(2), onPick = { draft.years = null; draft.lastDay = it }, onDismiss = { picking = null })
        null -> Unit
    }
}

private enum class Picking { DAY, UNTIL }
private val CARE_YEARS = listOf(1 to R.string.warranty_1, 2 to R.string.warranty_2, 5 to R.string.warranty_5, 10 to R.string.warranty_10, 30 to R.string.warranty_30)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Section(label: String, chips: @Composable () -> Unit) {
    FieldLabel(label, Modifier.padding(top = Space.xs))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs), verticalArrangement = Arrangement.spacedBy(Space.xs)) { chips() }
}

@Composable
internal fun everyText(months: Int): String = when (months) {
    6 -> stringResource(R.string.care_every_half)
    12 -> stringResource(R.string.care_every_year)
    24 -> stringResource(R.string.care_every_2)
    60 -> stringResource(R.string.care_every_5)
    else -> stringResource(R.string.care_every_months, months)
}

/** What is looked at where [o] stands. */
@Composable
internal fun careAbout(o: com.buildplan.preview.scene.SceneObject): CareAbout {
    val name = elementTitle(o)
    val usage = o.metadata?.facts.orEmpty().firstOrNull { it.label == "Usage" }?.value.orEmpty()
    return remember(o.id, name, usage) { CareAbout(o.id, name, CareKind.at(o.kind, "$name $usage")) }
}

/**
 * In the panel of a held element (1435): when it was last looked at and how long it is under warranty, in one plate that
 * opens the card out of itself.
 */
@Composable
internal fun ElementCare(care: CareViewModel, about: CareAbout, bills: CostBook?) {
    val book = care.book ?: return
    val today = LocalDate.now()
    val lines = book.inOrder.filter { it.kind in about.kinds || it.objectId == about.id }.map { t ->
        Triple(t.kind?.emoji ?: OWN_TASK, taskName(t), t.next?.let { it to termText(it, today) })
    } + remember(bills, book, today) { Warranty.of(bills, book, today) }.filter { it.objectId == about.id }.map { w ->
        Triple(WARRANTY, stringResource(R.string.care_line_warranty, w.name), w.until to if (w.over(today)) stringResource(R.string.care_term_over) else termText(w.until, today))
    }
    var at by remember { mutableStateOf(Rect.Zero) }
    val title = stringResource(R.string.care_title)
    Column(
        Modifier.fillMaxWidth().onGloballyPositioned { at = it.boundsInRoot() }.clip(RoundedCornerShape(15.dp)).background(glassInk().copy(alpha = 0.09f))
            .clickable(role = Role.Button) { care.open(about.id, at) }.padding(horizontal = Space.m, vertical = Space.s),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = glassInk(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(ShellIcons.chevronRight, null, tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
        }
        for ((emoji, name, term) in lines.sortedBy { it.third?.first ?: LocalDate.MAX }.take(MOST_LINES)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            EmojiGlyph(emoji, 18.dp)
            Text(name, Modifier.weight(1f), color = glassMuted(), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(term?.second ?: stringResource(R.string.care_set), color = if (term != null && term.first < today) glassError() else glassInk(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        if (lines.isEmpty()) Text(stringResource(R.string.care_line_none), color = glassMuted(), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

private const val MOST_LINES = 3
