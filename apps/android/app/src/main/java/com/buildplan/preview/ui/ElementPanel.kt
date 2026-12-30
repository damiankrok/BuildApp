package com.buildplan.preview.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buildplan.preview.R
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.StageStatus
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Where the element's glass stands, by arithmetic from the window, the finger and the element's own place on the
 * screen: above the foot of a phone held upright, beside the element where the window is wide. It hugs its words from
 * one fixed edge, so another element's words move the glass by their height and nothing else.
 */
internal class ElementSpot(
    val left: Float, val width: Float, private val top: Float, private val bottom: Float,
    /** The height the glass is centred on; null: it stands on [bottom]. */
    private val middle: Float?,
) {
    val maxHeight: Float get() = bottom - top

    fun panel(height: Float): Rect {
        val h = height.coerceIn(0f, maxHeight)
        val y = if (middle == null) bottom - h else (middle - h / 2).coerceIn(top, bottom - h)
        return Rect(left, y, left + width, y + h)
    }

    /** One glass from the finger to its place: all four edges on one straight way. */
    fun glass(seed: Offset, radius: Float, height: Float, p: Float): Rect {
        val to = panel(height)
        val t = growOf(p, hangs = true)
        return Rect(lerp(seed.x - radius, to.left, t), lerp(seed.y - radius, to.top, t), lerp(seed.x + radius, to.right, t), lerp(seed.y + radius, to.bottom, t))
    }

    /** What the house has to give way by when the glass, [height] tall, lies on what was held. */
    fun insets(rest: ContentInsets, windowW: Float, windowH: Float, height: Float, gap: Float): ContentInsets {
        val r = panel(height)
        return when {
            middle == null -> rest.copy(bottom = maxOf(rest.bottom, (windowH - r.top + gap).roundToInt()))
            r.center.x > windowW / 2 -> rest.copy(left = 0, right = (windowW - r.left + gap).roundToInt())
            else -> rest.copy(left = (r.right + gap).roundToInt())
        }
    }

    companion object {
        /**
         * [area]: the window less the bars, the header and the margins. [box]: the element on the screen, null when it
         * is not in the picture.
         */
        fun of(area: Rect, maxWidth: Float, touch: Offset, box: Rect?, wide: Boolean, gap: Float): ElementSpot {
            val w = min(maxWidth, area.width)
            if (!wide) return ElementSpot(area.left + (area.width - w) / 2, w, area.top, area.bottom, null)
            val right = maxOf(box?.right ?: touch.x, touch.x) + gap
            val left = minOf(box?.left ?: touch.x, touch.x) - gap - w
            val x = when {
                right + w <= area.right -> right
                left >= area.left -> left
                // It fills the picture: the glass takes the edge farther from the finger.
                touch.x > area.center.x -> area.left
                else -> area.right - w
            }
            return ElementSpot(x, w, area.top, area.bottom, touch.y)
        }
    }
}

/** What the workspace knows of an element and the model does not: how far the owner has built it. */
internal class ElementStanding(
    val stage: ConstructionStageKey?, val status: StageStatus?, val completion: Double,
    val visibleNow: Boolean,
    /** The previewed stage the element does not stand at yet, when that is why it is not drawn. */
    val notYetAt: String?,
)

/** One element's words, worked out once off the main thread before the glass opens. */
private class ElementPage(val element: SceneObject, val measures: ElementMeasures)

/** What the glass and its words share between layout passes: read and written in layout alone. */
@Stable
private class GlassPlace { var rect = Rect.Zero; var words = 0f }

/**
 * 1415: the panel of the element the owner holds. One glass grows out of the finger into its place and goes back there;
 * nothing else on the screen says what an element is. Holding another changes the words in the same glass.
 */
@Composable
internal fun ElementPanelHost(
    model: PreviewViewModel,
    scene: ModelScene,
    /** Nothing else is open over the house. */
    open: Boolean,
    /** The free window: less the bars, the header and the margins. */
    area: Rect,
    windowW: Float,
    windowH: Float,
    wide: Boolean,
    rest: ContentInsets,
    /** What the house moves over by, or null: the glass does not lie on the element. */
    onInsets: (ContentInsets?) -> Unit,
    standing: @Composable (SceneObject) -> ElementStanding,
    /** The way to what a room has cost; null where that is not known. */
    costsOf: (SceneObject) -> (() -> Unit)?,
    onRename: (SceneObject) -> Unit,
    /** Writing down what an element cost, the card growing out of the place asked from; null where costs are not kept. */
    addCost: (SceneObject) -> ((Rect) -> Unit)?,
    /** Its warranties and inspections; nothing where they are not kept. */
    care: @Composable (SceneObject) -> Unit,
) {
    val motion = LocalMotionPolicy.current
    val density = LocalDensity.current
    val selected = model.selected
    var page by remember(scene.key) { mutableStateOf<ElementPage?>(null) }
    var outline by remember(scene.key) { mutableStateOf<ElementOutline?>(null) }
    LaunchedEffect(scene, selected, open) {
        if (selected == null || !open) return@LaunchedEffect
        // Chosen from a reading before the house was up: its words wait for the house.
        while (model.isEntering || model.loaderCovering) delay(60)
        if (page?.element !== selected) {
            // The same element of an edited house: its old words stand until the new ones are ready.
            val same = page?.element?.id == selected.id
            val next = withContext(Dispatchers.Default) { ElementPage(selected, ElementMeasures.of(selected, scene)) }
            val lines = if (same) withContext(Dispatchers.Default) { ElementOutline.of(selected) } else null
            page = next
            outline = lines
        }
        if (outline == null) outline = withContext(Dispatchers.Default) { ElementOutline.of(selected) }
    }
    val shown = page
    val stands = open && selected != null && shown != null
    val morph = remember(scene.key) { Animatable(0f) }
    val gap = with(density) { Space.s.toPx() }
    val seedRadius = with(density) { SEED.toPx() / 2 }

    /** The element on the screen as the house stands now, without following it. */
    fun boxOf(o: SceneObject): Rect? = Snapshot.withoutReadObservation {
        val projection = model.statisticsProjection(windowW.roundToInt(), windowH.roundToInt())
        val at = o.bounds.corners().mapNotNull { projection.project(it) }
        if (at.isEmpty()) null else Rect(at.minOf { it.x }, at.minOf { it.y }, at.maxOf { it.x }, at.maxOf { it.y })
            .takeIf { it.overlaps(Rect(0f, 0f, windowW, windowH)) }?.intersect(Rect(0f, 0f, windowW, windowH))
    }
    val middle = Offset(windowW / 2, windowH / 2)
    var seed by remember(scene.key) { mutableStateOf(middle) }
    val pose = remember(scene.key) { arrayOfNulls<Any>(1) }
    val spot = remember(shown != null, area, windowW, windowH, wide) {
        val box = shown?.let { boxOf(it.element) }
        ElementSpot.of(area, with(density) { ELEMENT_WIDTH.toPx() }, model.heldAt ?: box?.center ?: middle, box, wide, gap)
    }
    LaunchedEffect(stands, motion.reduced) {
        val here = Snapshot.withoutReadObservation { model.pose }
        val box = shown?.let { boxOf(it.element) }
        if (stands) {
            if (morph.value == 0f) seed = model.heldAt ?: box?.center ?: middle
            // A turned phone: the finger's place may be outside the window it now has.
            seed = Offset(seed.x.coerceIn(0f, windowW), seed.y.coerceIn(0f, windowH))
            pose[0] = here
        } else if (pose[0] != null) {
            // Home to the finger that held the element shown last; if the house has turned since, to the element itself.
            seed = model.heldAt?.takeIf { pose[0] == here } ?: box?.center ?: seed
        }
        val to = if (stands) 1f else 0f
        if (motion.reduced) morph.snapTo(to) else morph.animateTo(to, if (stands) motion.morphOpen() else motion.morphClose())
        if (!stands) {
            page = null
            outline = null
            model.releaseStatistics()
        }
    }

    // Whether the house has to give way: asked once an element is held, against where it then stands.
    var height by remember(scene.key) { mutableIntStateOf(0) }
    var gives by remember(scene.key) { mutableStateOf(false) }
    LaunchedEffect(stands, shown, height > 0) {
        if (!stands) gives = false
        else if (!gives && height > 0 && shown != null) {
            val glass = spot.panel(height.toFloat()).inflate(gap)
            val centre = boxOf(shown.element)?.center
            gives = model.heldAt?.let { glass.contains(it) } == true || centre != null && glass.contains(centre)
        }
    }
    val tell by rememberUpdatedState(onInsets)
    LaunchedEffect(gives, height, spot, rest) { tell(if (gives) spot.insets(rest, windowW, windowH, height.toFloat(), gap) else null) }

    shown ?: return
    outline?.let { ElementOutlineOverlay(model, it) { morph.value } }
    val place = remember { GlassPlace() }
    val title = elementTitle(shown.element)
    GlassSurface(
        modifier = Modifier
            .layout { glass, room ->
                val placed = glass.measure(Constraints())
                layout(room.maxWidth, room.maxHeight) { placed.place(place.rect.left.roundToInt(), place.rect.top.roundToInt()) }
            }
            .graphicsLayer {
                alpha = smoothstep(morph.value / GLASS_IN)
                // Fade the drawing: an offscreen copy would cut the depth under the glass at its edge.
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .then(if (stands) Modifier.semantics { paneTitle = title } else Modifier.clearAndSetSemantics { }.pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
            }),
        shape = Drop, tint = Palette.GlassNight, depth = Depth.panel,
        bright = LocalSceneBright.current, reading = true,
    ) {
        Box(Modifier.layout { measurable, _ ->
            val w = spot.width.roundToInt()
            val words = measurable.measure(Constraints(minWidth = w, maxWidth = w, maxHeight = spot.maxHeight.roundToInt().coerceAtLeast(1)))
            val final = spot.panel(words.height.toFloat())
            val rect = spot.glass(seed, seedRadius, words.height.toFloat(), morph.value)
            place.rect = rect
            layout(rect.width.roundToInt().coerceAtLeast(1), rect.height.roundToInt().coerceAtLeast(1)) {
                // Pinned where they will stand: the edges uncover them, they never slide.
                words.placeWithLayer((final.left - rect.left).roundToInt(), (final.top - rect.top).roundToInt()) { alpha = panelAlpha(morph.value, hangs = true) }
            }
        }) {
            AnimatedContent(
                targetState = shown,
                contentKey = { it.element.id },
                contentAlignment = Alignment.TopStart,
                transitionSpec = {
                    (fadeIn(motion.enterDelayed()) togetherWith fadeOut(motion.exit())).using(SizeTransform(clip = true) { _, _ -> motion.reframe() })
                },
                label = "element",
            ) { p ->
                Box(Modifier.onSizeChanged { if (p === page) height = it.height }) {
                    ElementWordsOf(
                        p, model, standing(p.element), compact = spot.maxHeight < with(density) { COMPACT.toPx() },
                        onClose = { model.clearSelection() },
                        onFrame = { gives = true; model.frameSelection(System.currentTimeMillis()) },
                        onCosts = costsOf(p.element),
                        onRename = { onRename(p.element) },
                        onAddCost = addCost(p.element),
                        care = care,
                        storey = storeyOf(scene, p.element)?.let { storeyText(it) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ElementWordsOf(
    page: ElementPage, model: PreviewViewModel, standing: ElementStanding, compact: Boolean, storey: String?,
    onClose: () -> Unit, onFrame: () -> Unit, onCosts: (() -> Unit)?, onRename: () -> Unit, onAddCost: ((Rect) -> Unit)?, care: @Composable (SceneObject) -> Unit,
) {
    val o = page.element
    val m = page.measures
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = Space.l, end = Space.xs, top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(top = Space.xs)) {
                Text(elementTitle(o), Modifier.semantics { heading() }, color = glassInk(), style = MaterialTheme.typography.titleLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (storey != null) Text(storey, color = glassMuted(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onClose, modifier = Modifier.size(Sizes.touch)) {
                Icon(ShellIcons.close, stringResource(R.string.element_close), tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
            }
        }
        Column(
            Modifier.weight(1f, fill = false).fadeContentBelowFold(scroll).verticalScroll(scroll).padding(horizontal = Space.l).padding(top = Space.s, bottom = Space.s),
            verticalArrangement = Arrangement.spacedBy(if (compact) Space.s else Space.m),
        ) {
            ElementPhotos(o)
            // Without a drawing its two sizes stand with the rest.
            val beside = if (m.figure == null) (listOfNotNull(m.across, m.up) + m.beside).take(3) else m.beside
            if (m.figure != null && (compact || m.figure.height > m.figure.width * TALL)) {
                // A tall drawing leaves room at its side, and a phone on its side has no height: the numbers stand there.
                Row(horizontalArrangement = Arrangement.spacedBy(Space.l), verticalAlignment = Alignment.CenterVertically) {
                    ElementDrawing(m, if (compact) 80.dp else 136.dp, Modifier.weight(0.6f))
                    if (beside.isNotEmpty()) Column(Modifier.weight(0.4f), verticalArrangement = Arrangement.spacedBy(if (compact) Space.xs else Space.m)) {
                        for (size in beside) SizeCell(size, Modifier)
                    }
                }
            } else {
                if (m.figure != null) ElementDrawing(m, 136.dp, Modifier)
                if (beside.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    for (size in beside) SizeCell(size, Modifier.weight(1f))
                }
            }
            QuietLine(o, standing)
            care(o)
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                    if (standing.visibleNow) GlassAction(stringResource(R.string.house_edit_element)) { model.beginHouseEdit(o.id) }
                    if (standing.visibleNow && com.buildplan.preview.ui.edit.EditPick.isOutside(o)) GlassAction(stringResource(R.string.house_edit_part_action)) { model.beginHouseEdit(o.id, part = true) }
                    if (standing.visibleNow) GlassAction(stringResource(R.string.inspector_frame), onClick = onFrame)
                    if (model.viewer.isIsolating) GlassAction(stringResource(R.string.layer_show_all)) { model.showAll() }
                    else if (standing.visibleNow) GlassAction(stringResource(R.string.element_isolate)) { model.isolateSelected() }
                    if (standing.visibleNow && model.opens(o.id)) {
                        GlassAction(stringResource(if (model.isOpen(o.id)) R.string.element_shut else R.string.element_open)) { model.toggleOpening(o.id, System.currentTimeMillis()) }
                    }
                    if (o.kind == "room") {
                        if (onCosts != null) GlassAction(stringResource(R.string.menu_costs), onClick = onCosts)
                        GlassAction(stringResource(R.string.room_rename), onClick = onRename)
                    }
                }
                Technical(o)
            }
        }
        // Outside the scroll: what one comes for is never below the fold.
        ElementAdds(o, onAddCost, Modifier.padding(horizontal = Space.l).padding(top = Space.xs, bottom = Space.m))
    }
}

@Composable
private fun GlassAction(text: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp)).background(glassInk().copy(alpha = 0.09f))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = glassInk(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun SizeCell(size: ElementSize, modifier: Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(size.text, color = glassInk(), style = Measure.inline, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        Text(stringResource(size.kind.label), color = glassMuted(), style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** What it is made of and how far it is built: one line, no headings. */
@Composable
private fun QuietLine(o: SceneObject, standing: ElementStanding) {
    val material = ElementWords.material(o.metadata?.materialLabel)?.let { stringResource(it) }
    val stage = standing.stage?.let {
        stringResource(when (standing.status) {
            null -> R.string.element_stage
            StageStatus.DONE -> R.string.element_stage_done
            StageStatus.IN_PROGRESS -> R.string.element_stage_under_way
            StageStatus.NOT_STARTED -> R.string.element_stage_ahead
        }, stringResource(it.labelRes()))
    }
    val words = listOfNotNull(material, stage).joinToString(" · ").replaceFirstChar { it.uppercaseChar() }
    val hidden = if (standing.visibleNow) null else standing.notYetAt?.let { stringResource(R.string.inspector_not_yet_at, it) } ?: stringResource(R.string.inspector_hidden_by_view)
    if (words.isEmpty() && hidden == null) return
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
        if (words.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            if (standing.status != null) StageMark(standing.status, standing.completion)
            Text(words, color = glassMuted(), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (hidden != null) Text(hidden, color = glassMuted(), style = MaterialTheme.typography.bodySmall)
    }
}

/** How the size is known and what the model calls it: for whoever asks, folded away at the very end. */
@Composable
private fun Technical(o: SceneObject) {
    var unfolded by rememberSaveable(o.id) { mutableStateOf(false) }
    val motion = LocalMotionPolicy.current
    val state = stringResource(if (unfolded) R.string.element_unfolded else R.string.element_folded)
    Column {
        Row(
            Modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp)).clickable(role = Role.Button) { unfolded = !unfolded }
                .semantics { stateDescription = state }.padding(end = Space.s),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            Text(stringResource(R.string.element_technical), color = glassMuted(), style = MaterialTheme.typography.labelMedium)
            Icon(if (unfolded) ShellIcons.chevronUp else ShellIcons.chevronDown, null, tint = glassMuted(), modifier = Modifier.size(14.dp))
        }
        AnimatedVisibility(unfolded, enter = motion.foldEnter(), exit = motion.foldExit()) {
            Column(Modifier.padding(bottom = Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                val meta = o.metadata
                meta?.evidence?.let { e ->
                    TechnicalRow(R.string.inspector_provenance, stringResource(evidenceStatusRes(e.status)))
                    e.confidence?.let { TechnicalRow(R.string.inspector_confidence, stringResource(confidenceWordRes(it))) }
                    e.source?.let { TechnicalRow(R.string.inspector_source, it) }
                }
                meta?.label?.takeIf { it.isNotBlank() }?.let { TechnicalRow(R.string.inspector_model_name, it) }
                meta?.materialLabel?.let { TechnicalRow(R.string.inspector_model_material, it) }
                TechnicalRow(R.string.inspector_id, o.id)
            }
        }
    }
}

@Composable
private fun TechnicalRow(label: Int, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        Text(stringResource(label), Modifier.weight(0.4f), color = glassMuted(), style = MaterialTheme.typography.bodySmall)
        Text(value, Modifier.weight(0.6f), color = glassInk(), style = MaterialTheme.typography.bodySmall)
    }
}

/** The element on paper, its two sizes on their dimension lines; the unit is said once, at the foot. */
@Composable
private fun ElementDrawing(m: ElementMeasures, tallest: Dp, modifier: Modifier) {
    val f = m.figure ?: return
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val ink = glassInk()
    val muted = glassMuted()
    val pane = glassAccent()
    val style = Measure.inline.copy(color = ink, fontSize = 24.sp, lineHeight = 26.sp)
    val foot = remember(m, density) { m.across?.let { measurer.measure(it.text, style, softWrap = false, maxLines = 1) } }
    val side = remember(m, density) { m.up?.let { measurer.measure(if (m.across == null) it.text else it.digits, style, softWrap = false, maxLines = 1) } }
    val spoken = listOfNotNull(m.across, m.up).map { stringResource(it.kind.label) + " " + it.text }.joinToString(", ")
    val description = stringResource(if (f.plan) R.string.element_plan else R.string.element_elevation, spoken)
    BoxWithConstraints(modifier.fillMaxWidth().semantics { contentDescription = description }) {
        val off = with(density) { 10.dp.toPx() }
        val gutter = side?.let { it.size.width + off * 2 } ?: 0f
        val roomW = (constraints.maxWidth - gutter - 4f).coerceAtLeast(1f)
        val k = min(roomW / f.width.toFloat(), with(density) { tallest.toPx() } / f.height.toFloat())
        val w = f.width.toFloat() * k
        val h = f.height.toFloat() * k
        val below = foot?.let { it.size.height + off * 1.4f } ?: 0f
        // A low, long thing still has room beside it for its height.
        val high = maxOf(h, (side?.size?.height ?: 0) * 0.8f)
        val lift = (high - h) / 2
        val paths = remember(f, k) { Paths(f, k) }
        Canvas(Modifier.fillMaxWidth().height(with(density) { (high + below + 4f).toDp() })) {
            val left = ((size.width - w - gutter) / 2).coerceAtLeast(2f)
            val top = 2f + lift
            translate(left, top) {
            drawPath(paths.solid, ink, alpha = 0.10f)
            drawPath(paths.glass, pane, alpha = 0.22f)
            drawPath(paths.detail, ink, alpha = 0.5f, style = Stroke(1.dp.toPx(), cap = StrokeCap.Round))
            drawPath(paths.outline, ink, alpha = 0.92f, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            // A draughtsman's dimension line: thin, a slanted tick at either end.
            val thin = 1.dp.toPx()
            val tick = 3.5.dp.toPx()
            fun line(a: Offset, b: Offset) {
                drawLine(muted, a, b, thin, alpha = 0.7f)
                for (p in listOf(a, b)) drawLine(ink, p + Offset(-tick, tick), p + Offset(tick, -tick), 1.4.dp.toPx(), StrokeCap.Round)
            }
            if (foot != null) {
                val y = h + lift + off
                line(Offset(0f, y), Offset(w, y))
                val x = (w - foot.size.width) / 2
                drawText(foot, topLeft = Offset(x.coerceIn(-left, (size.width - left - foot.size.width).coerceAtLeast(-left)), y + off * 0.4f))
            }
            if (side != null) {
                val x = w + off
                line(Offset(x, h), Offset(x, 0f))
                drawText(side, topLeft = Offset(x + off * 0.7f, (h - side.size.height) / 2))
            }
            }
        }
    }
}

/** The figure at the size it is drawn, the paper's up turned to the screen's down. */
private class Paths(f: ElementFigure, k: Float) {
    private val high = f.height.toFloat() * k
    val solid = fill(f.solid, k)
    val glass = fill(f.glass, k)
    val outline = lines(f.outline, k)
    val detail = lines(f.detail, k)

    private fun fill(t: FloatArray, k: Float) = Path().apply {
        for (i in 0 until t.size / 6) {
            moveTo(t[i * 6] * k, high - t[i * 6 + 1] * k)
            lineTo(t[i * 6 + 2] * k, high - t[i * 6 + 3] * k)
            lineTo(t[i * 6 + 4] * k, high - t[i * 6 + 5] * k)
            close()
        }
    }

    private fun lines(t: FloatArray, k: Float) = Path().apply {
        for (i in 0 until t.size / 4) {
            moveTo(t[i * 4] * k, high - t[i * 4 + 1] * k)
            lineTo(t[i * 4 + 2] * k, high - t[i * 4 + 3] * k)
        }
    }
}

/** The panels' corner, never more than the glass can round: at the finger it is a drop. */
private val Drop = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(min(with(density) { 28.dp.toPx() }, size.minDimension / 2))))
}

/** The widest the glass grows, the seed under the finger, and how early on its way it is solid. */
internal val ELEMENT_WIDTH = 360.dp
private val SEED = 28.dp
private const val GLASS_IN = 0.3f

/** Drawings steeper than this keep their numbers at their side. */
private const val TALL = 0.75

/** With less height than this for the panel its drawing is smaller. */
private val COMPACT = 380.dp
