package com.buildplan.preview.ui.edit

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.edit.DrawnPlan
import com.buildplan.preview.edit.EditorStatus
import com.buildplan.preview.edit.HouseChanges
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.ui.ElementWords
import com.buildplan.preview.ui.GlassSurface
import com.buildplan.preview.ui.LocalMotionPolicy
import com.buildplan.preview.ui.LocalSceneBright
import com.buildplan.preview.ui.LocalTouchSound
import com.buildplan.preview.ui.Palette
import com.buildplan.preview.ui.PillChip
import com.buildplan.preview.ui.Radius
import com.buildplan.preview.ui.Sizes
import com.buildplan.preview.ui.Space
import com.buildplan.preview.ui.Touch
import com.buildplan.preview.ui.fadeContentBelowFold
import com.buildplan.preview.ui.glassAccent
import com.buildplan.preview.ui.glassInk
import com.buildplan.preview.ui.glassMuted
import com.buildplan.preview.ui.glassWash
import com.buildplan.preview.ui.storeyText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What a storey is called, by its id. */
@Composable
internal fun storeyNames(scene: ModelScene): Map<String, String> = scene.levels.associate { l -> l.id to (ElementWords.storey(l.label, l.index)?.let { storeyText(it) } ?: l.label) }

/** At the head of the screen while the house is edited: the whole house or one storey of it from above, and from above the storeys. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.EditBar(session: EditSession, scene: ModelScene, onSide: (String) -> Unit, onBuild: () -> Unit, progress: () -> Float) {
    val motion = LocalMotionPolicy.current
    val speak = LocalTouchSound.current
    val sides = WindowInsetsSides.Top + WindowInsetsSides.Horizontal
    Column(Modifier.align(Alignment.TopStart).windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(sides)).padding(Space.m)
        .graphicsLayer { alpha = progress().coerceIn(0f, 1f) }, verticalArrangement = Arrangement.spacedBy(Space.s)) {
        // "Dopasuj" and the menu keep the end of the row.
        Row(Modifier.padding(end = Sizes.touch * 2 + Space.m), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
            if (session.draft != null) DraftNext(session, scene, onSide, onBuild)
            else EditPane(session) {
                Row(Modifier.selectableGroup()) {
                    for ((how, word) in listOf(Seen.SKETCH to R.string.house_edit_drawn, Seen.ABOVE to R.string.house_edit_lies, Seen.WHOLE to R.string.house_edit_stands)) {
                        val on = session.seen == how
                        Box(Modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(Radius.pill)).background(if (on) glassWash() else Color.Transparent)
                            .selectable(on, role = Role.RadioButton) { speak(Touch.SWITCH); session.see(how) }.padding(horizontal = Space.m), contentAlignment = Alignment.Center) {
                            Text(stringResource(word), color = if (on) glassAccent() else glassInk(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        }
                    }
                }
            }
        }
        val levels = session.plan?.levels.orEmpty()
        val names = storeyNames(scene)
        val side = EditPick.sideOf(session.chosen)
        if (session.draft != null) {
            // What is approved and what comes next, each a tap away.
            FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                if (session.draft == Draft.PLANS) for (l in levels.filter(::drawn)) PillChip(names[l.id] ?: l.name.orEmpty(), session.flat && l.id == session.storey, { session.sheetOf(l.id) })
                if (session.draft == Draft.PLANS) PillChip(stringResource(R.string.house_edit_front), !session.flat, { session.sheetOf(null); onSide(EditPick.FRONT_SIDE) })
            }
        } else AnimatedVisibility(!session.flat && side == null && !session.painting && session.page == EditPage.Sheet, enter = fadeIn(motion.enter()), exit = fadeOut(motion.quickExit())) {
            PillChip(stringResource(R.string.house_edit_front), false, { session.front(EditPick.FRONT_SIDE); onSide(EditPick.FRONT_SIDE) })
        }
        AnimatedVisibility(!session.flat && side != null, enter = fadeIn(motion.enter()), exit = fadeOut(motion.quickExit())) {
            FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                for (s in EditPick.SIDES) PillChip(stringResource(SIDE_WORDS.getValue(s)), s == side, { session.front(s); onSide(s) })
            }
        }
        AnimatedVisibility(session.draft == null && session.flat && levels.size > 1, enter = fadeIn(motion.enter()), exit = fadeOut(motion.quickExit())) {
            FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                for (l in levels) PillChip(names[l.id] ?: l.name.orEmpty(), l.id == session.storey, { session.show(l.id) })
            }
        }
    }
}

private val SIDE_WORDS = mapOf("minZ" to R.string.house_edit_side_front, "maxX" to R.string.house_edit_side_right, "maxZ" to R.string.house_edit_side_rear, "minX" to R.string.house_edit_side_left)

/** A storey with anything on it to approve: the one under a bare attic roof has nothing. */
private fun drawn(l: com.buildplan.preview.edit.DrawnLevel) = l.walls.isNotEmpty() || l.rooms.isNotEmpty()

/** The one step on from a sheet of a house that is not built yet: the next storey, its front and roof, the building. */
@Composable
private fun DraftNext(session: EditSession, scene: ModelScene, onSide: (String) -> Unit, onBuild: () -> Unit) {
    val storeys = session.plan?.levels.orEmpty().filter(::drawn)
    val at = storeys.indexOfFirst { it.id == session.storey }
    val word = if (!session.flat) R.string.house_edit_build else R.string.house_edit_approve
    MainButton(stringResource(word), {
        when {
            !session.flat -> onBuild()
            at >= 0 && at + 1 < storeys.size -> session.sheetOf(storeys[at + 1].id)
            else -> { session.sheetOf(null); onSide(EditPick.FRONT_SIDE) }
        }
    }, enabled = !session.flat || storeys.isNotEmpty())
}

/** Glass over the house; a plain dark pane over what is drawn on the open storey, which is not behind the glass. */
@Composable
private fun EditPane(session: EditSession, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) =
    GlassSurface(modifier, shape = RoundedCornerShape(Radius.pill), tint = if (session.flat) Palette.GlassOpaque else Palette.GlassNight, liquid = !session.flat, bright = !session.flat && LocalSceneBright.current, content = content)

// ---------------------------------------------------------------------------------------------------------- the changes

/** What was made of the house, and the way to the designer. */
@Composable
internal fun ChangesPage(session: EditSession, scene: ModelScene, names: Map<String, String>) {
    val context = LocalContext.current
    val storeys = storeyNames(scene)
    val changes = session.changes
    val words = remember(names, storeys, context) { ChangeWords({ id, a -> context.getString(id, *a) }, names, storeys) }
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(changes) { failed = false }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        PageHead(stringResource(R.string.house_changes), session::home)
        val scroll = rememberScrollState()
        Column(Modifier.weight(1f, fill = false).heightIn(max = 300.dp).fadeContentBelowFold(scroll).verticalScroll(scroll).padding(horizontal = 18.dp)) {
            if (changes == null) Line(stringResource(R.string.house_changes_looking), "")
            else {
                val sections = words.sections(changes)
                if (sections.isEmpty()) Line(stringResource(R.string.house_changes_none), "")
                else for (s in words.sums(changes)) Line(s, "")
                val asked = words.checks(changes)
                if (asked.isNotEmpty()) {
                    Head(stringResource(R.string.house_changes_checks))
                    for (c in asked) Line(c, "")
                }
                for (s in sections) {
                    Head(s.title)
                    for (l in s.lines) Line(l.title, l.more, l.target?.let { t -> { session.choose(t) } })
                }
            }
        }
        if (failed) Text(stringResource(R.string.house_changes_unsent), Modifier.padding(horizontal = 18.dp, vertical = Space.xs).semantics { liveRegion = LiveRegionMode.Polite }, color = glassInk(), style = MaterialTheme.typography.bodyMedium)
        val plan = session.plan
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = Space.s, bottom = Space.xs), horizontalArrangement = Arrangement.End) {
            MainButton(stringResource(if (sending) R.string.house_changes_sending else R.string.house_changes_send), {
                if (changes != null && plan != null) {
                    sending = true
                    failed = false
                    scope.launch {
                        val send = PlanShare.make(context, scene.title, plan, session.delivered, changes, words, names, storeys, session.source())
                        failed = send == null || runCatching { context.startActivity(send) }.isFailure
                        sending = false
                    }
                }
            }, enabled = changes != null && plan != null && !sending)
        }
    }
}

@Composable
private fun Head(text: String) = Text(text, Modifier.padding(top = Space.m, bottom = 2.dp).semantics { heading() }, color = glassMuted(), style = MaterialTheme.typography.labelLarge)

@Composable
private fun Line(title: String, more: String, onClick: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = Sizes.touch) else Modifier).padding(vertical = 5.dp).semantics(mergeDescendants = true) { },
        verticalArrangement = Arrangement.Center) {
        Text(title, color = glassInk(), style = MaterialTheme.typography.bodyMedium)
        if (more.isNotEmpty()) Text(more, color = glassMuted(), style = MaterialTheme.typography.bodySmall)
    }
}

/** Two files for the designer: the plans to read, and the drawing to work on. */
internal object PlanShare {
    /** The way to send them, or null when they could not be written. */
    suspend fun make(context: Context, house: String, plan: DrawnPlan, delivered: DrawnPlan?, changes: HouseChanges, words: ChangeWords, names: Map<String, String>, storeys: Map<String, String>, source: String?): Intent? = withContext(Dispatchers.IO) {
        try {
            val dir = java.io.File(context.cacheDir, DIR).apply { mkdirs() }
            // Only the last ones sent are kept: another app may still be reading them.
            dir.listFiles()?.forEach { it.delete() }
            val name = java.text.Normalizer.normalize(house.replace('ł', 'l').replace('Ł', 'L'), java.text.Normalizer.Form.NFD).replace(Regex("[^A-Za-z0-9 ]"), "").trim().replace(Regex(" +"), "-").ifEmpty { "dom" }
            val pdf = java.io.File(dir, "$name-rzuty.pdf")
            val dxf = java.io.File(dir, "$name-rzuty.dxf")
            val foot = listOfNotNull(context.getString(R.string.house_sheet_foot), source?.let { context.getString(R.string.house_source_page, it) + "." }).joinToString(" ")
            val sheets = PlanSheets(plan, delivered, names, storeys, sheetWords(context, house, foot), words.sections(changes), words.checks(changes), words.sums(changes), PlanPdf::wide).sheets()
            pdf.outputStream().use { PlanPdf.write(sheets, it) }
            dxf.writeText(PlanDxf.of(plan, delivered, names, storeys, foot), Charsets.US_ASCII)
            val uris = arrayListOf(pdf, dxf).mapTo(ArrayList()) { androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.diagnostics", it) }
            val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/pdf", "application/dxf"))
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.house_send_subject, house))
                putExtra(Intent.EXTRA_TEXT, context.getString(R.string.house_send_text))
                clipData = android.content.ClipData.newUri(context.contentResolver, name, uris[0]).apply { addItem(android.content.ClipData.Item(uris[1])) }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Intent.createChooser(send, context.getString(R.string.house_changes_send))
        } catch (e: java.io.IOException) {
            android.util.Log.w("PlanShare", "the plans could not be written", e)
            null
        }
    }

    private fun sheetWords(context: Context, house: String, foot: String) = SheetWords(house,
        java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("d.MM.yyyy")), { context.getString(R.string.house_sheet_scale, it) },
        context.getString(R.string.house_sheet_rooms), context.getString(R.string.house_sheet_together), context.getString(R.string.house_sheet_old), context.getString(R.string.house_changes),
        context.getString(R.string.house_changes_none), context.getString(R.string.house_changes_checks), foot, { n, of -> context.getString(R.string.house_sheet_page, n, of) })

    private const val DIR = "shared-plans"
}

/** The sheets as a PDF: lines and letters, sharp at any size. */
internal object PlanPdf {
    /** Of a picture on a page, for a point of 1/72 inch. */
    private const val DOTS = 2.8f

    private fun pen(size: Float, bold: Boolean) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.LINEAR_TEXT_FLAG or android.graphics.Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = size
        typeface = if (bold) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
    }

    fun wide(text: String, size: Float, bold: Boolean): Float = pen(size, bold).measureText(text)

    fun write(sheets: List<Paper>, to: java.io.OutputStream) {
        val doc = android.graphics.pdf.PdfDocument()
        try {
            for ((i, s) in sheets.withIndex()) {
                val page = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(s.width.toInt(), s.height.toInt(), i + 1).create())
                for (ink in s.inks) draw(page.canvas, ink)
                doc.finishPage(page)
            }
            doc.writeTo(to)
        } finally {
            doc.close()
        }
    }

    private fun draw(c: android.graphics.Canvas, ink: Ink) = when (ink) {
        is Ink.Shape -> {
            val path = android.graphics.Path()
            for (i in 0 until ink.at.size / 2) if (i == 0) path.moveTo(ink.at[0], ink.at[1]) else path.lineTo(ink.at[2 * i], ink.at[2 * i + 1])
            if (ink.closed) path.close()
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            ink.fill?.let { p.style = android.graphics.Paint.Style.FILL; p.color = it; c.drawPath(path, p) }
            ink.line?.let {
                p.style = android.graphics.Paint.Style.STROKE
                p.color = it
                p.strokeWidth = ink.wide
                if (ink.dashed) p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f, 2.5f), 0f)
                c.drawPath(path, p)
            }
            Unit
        }
        is Ink.Words -> {
            val p = pen(ink.size, ink.bold).apply { color = ink.ink; textAlign = when (ink.align) { Ink.Align.LEFT -> android.graphics.Paint.Align.LEFT; Ink.Align.MIDDLE -> android.graphics.Paint.Align.CENTER; Ink.Align.RIGHT -> android.graphics.Paint.Align.RIGHT } }
            c.save()
            c.rotate(ink.turn, ink.x, ink.y)
            c.drawText(ink.text, ink.x, ink.y, p)
            c.restore()
        }
        is Ink.Picture -> scanned(ink)?.let { b ->
            c.drawBitmap(b, null, android.graphics.RectF(ink.x, ink.y, ink.x + ink.width, ink.y + ink.height), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            b.recycle()
        } ?: Unit
    }

    /** The page's picture at about 200 dots an inch, its paper white; null when the file is gone. */
    private fun scanned(ink: Ink.Picture): android.graphics.Bitmap? {
        val size = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(ink.file.path, size)
        if (size.outWidth <= 0 || size.outHeight <= 0) return null
        val w = (ink.width * DOTS).toInt().coerceIn(1, size.outWidth); val h = (ink.height * DOTS).toInt().coerceIn(1, size.outHeight)
        val raw = android.graphics.BitmapFactory.decodeFile(ink.file.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = com.buildplan.preview.photos.PhotoTurn.sample(size.outWidth, size.outHeight, maxOf(w, h)) }) ?: return null
        val small = android.graphics.Bitmap.createScaledBitmap(raw, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) { val p = px[i]; px[i] = ((p shr 16 and 255) * 77 + (p shr 8 and 255) * 150 + (p and 255) * 29) shr 8 }
        val clean = com.buildplan.preview.ui.ReceiptScan.clean(px, w, h)
        for (i in clean.indices) clean[i] = -0x1000000 or clean[i] * 0x10101
        if (small !== raw) small.recycle()
        raw.recycle()
        return android.graphics.Bitmap.createBitmap(clean, w, h, android.graphics.Bitmap.Config.ARGB_8888)
    }
}
