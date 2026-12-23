package com.buildplan.preview.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.presentation.PlantBed
import com.buildplan.preview.presentation.PlantKind
import com.buildplan.preview.presentation.PlantPicture
import com.buildplan.preview.presentation.PlantShapes
import com.buildplan.preview.scene.ModelScene
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/** The garden editor: the plants stand in the house's own picture, this is only the panel under them. */
@Composable
internal fun BoxScope.GardenEditor(model: PreviewViewModel, scene: ModelScene, insets: ContentInsets, measured: (Int) -> Unit) {
    val session = model.gardenSession ?: return
    val lot = model.garden ?: return
    BackHandler { if (session.chosen != null) session.choose(null) else model.endGarden(false) }
    // Framed once, when the panel's height is known: over the chrome's alone the plot came out half its size. After that
    // the camera is the owner's, whatever the panel does.
    var framed by remember(session) { mutableStateOf(false) }
    var height by remember(session) { mutableIntStateOf(0) }
    LaunchedEffect(session, insets, height) {
        if (!framed && height > 0 && insets.bottom >= height) { framed = true; model.frameGarden(insets) }
    }
    var stage by remember { mutableStateOf<LayoutCoordinates?>(null) }
    fun view() = GardenView(model, lot.ground, scene, stage?.size?.width ?: model.viewportWidthPx, stage?.size?.height ?: model.viewportHeightPx)
    Box(Modifier.fillMaxSize().onGloballyPositioned { stage = it }) {
        Box(Modifier.align(Alignment.BottomCenter).onSizeChanged { height = it.height; measured(it.height) }.navigationBarsPadding().padding(12.dp)) {
            GlassSurface(Modifier.widthIn(max = 480.dp), reading = true, bright = LocalSceneBright.current) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
                    Heading(session)
                    Box(Modifier.fillMaxWidth()) {
                        val tools = session.plant != null && !session.fresh
                        // The strip stays laid out under the tools: the panel never changes its height, and a plant pulled out of it keeps its finger.
                        Palette(session, hidden = tools, stage = { stage }, bottom = { model.contentInsets.bottom }, view = ::view)
                        if (tools) Tools(session, Modifier.matchParentSize())
                        Basket(session, Modifier.matchParentSize())
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { model.endGarden(false) }, modifier = Modifier.heightIn(min = Sizes.touch)) {
                            Text(stringResource(R.string.plot_cancel), color = glassInk(), maxLines = 1)
                        }
                        TextButton(onClick = { model.senses.touch(Touch.UNDO); session.undo() }, enabled = session.canUndo, modifier = Modifier.heightIn(min = Sizes.touch)) {
                            Text(stringResource(R.string.plot_undo), color = if (session.canUndo) glassInk() else glassMuted().copy(alpha = 0.5f), maxLines = 1)
                        }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { model.endGarden(true) }, modifier = Modifier.heightIn(min = Sizes.touch), colors = ButtonDefaults.buttonColors(
                            containerColor = glassAction(), contentColor = glassOnAction())) {
                            Text(stringResource(R.string.garden_save), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(session: GardenSession) {
    val count = session.bed.plants.size
    Row(verticalAlignment = Alignment.CenterVertically) {
        val next = stringResource(R.string.garden_next)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {
            heading()
            customActions = if (count == 0) emptyList() else listOf(CustomAccessibilityAction(next) { session.chooseNext(1); true })
        }) {
            Text(stringResource(R.string.garden_title), style = MaterialTheme.typography.titleMedium, color = glassInk())
            Text(pluralStringResource(R.plurals.garden_count, count, count), style = MaterialTheme.typography.bodySmall, color = glassMuted(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (session.plant != null) TextButton(onClick = { session.choose(null) }, modifier = Modifier.heightIn(min = Sizes.touch)) {
            Text(stringResource(R.string.garden_more), color = glassAccent(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else TextButton(onClick = session::restore, enabled = !session.isWild, modifier = Modifier.heightIn(min = Sizes.touch)) {
            Text(stringResource(R.string.garden_restore), color = if (session.isWild) glassMuted().copy(alpha = 0.5f) else glassInk(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    val held = session.held
    val words = when {
        held != null -> if (held.allowed) R.string.garden_hint_carry else R.string.garden_not_here
        session.notice != null -> session.notice!!
        session.plant != null -> R.string.garden_hint_chosen
        else -> R.string.garden_hint
    }
    Text(stringResource(words), Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
        color = if (held?.allowed == false) glassError() else if (session.notice != null) glassInk() else glassMuted(), style = MaterialTheme.typography.bodySmall)
}

/** Real pictures of the plants, side by side. Touched, a plant finds a place itself; pulled up or held, it is carried to one. */
@Composable
private fun Palette(session: GardenSession, hidden: Boolean, stage: () -> LayoutCoordinates?, bottom: () -> Int, view: () -> GardenView) {
    val names = stringArrayResource(R.array.garden_kinds)
    val motion = LocalMotionPolicy.current
    val haptics = LocalHapticFeedback.current
    val alpha = animateFloatAsState(if (hidden) 0f else 1f, if (hidden) motion.quickExit() else motion.enter(), label = "palette")
    val scroll = rememberScrollState()
    val lift = with(LocalDensity.current) { 46.dp.toPx() }
    val plant = stringResource(R.string.garden_plant)
    Row(Modifier.fillMaxWidth()
        .graphicsLayer { this.alpha = alpha.value; compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            // More plants beyond the edge: the strip fades out where it goes on.
            val w = 26.dp.toPx() / size.width
            if (scroll.canScrollForward) drawRect(Brush.horizontalGradient(1 - w to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            if (scroll.canScrollBackward) drawRect(Brush.horizontalGradient(0f to Color.Transparent, w to Color.Black), blendMode = BlendMode.DstIn)
        }
        .horizontalScroll(scroll, enabled = !hidden)
        .then(if (hidden) Modifier.clearAndSetSemantics { } else Modifier)) {
        for (kind in PlantKind.entries) key(kind) {
            var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
            Column(Modifier.width(80.dp).clip(RoundedCornerShape(14.dp)).onGloballyPositioned { place = it }
                .clickable(enabled = !hidden, onClickLabel = plant) {
                    // In the middle of what is seen of the garden, or as near to it as there is room.
                    val size = stage()?.size
                    val at = size?.let { view().place(Offset(it.width / 2f, (it.height - bottom()) * 0.62f)) }
                    if (session.add(kind, at?.x ?: 0.0, at?.z ?: 0.0)) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                .pointerInput(kind, hidden) {
                    if (hidden) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val pulled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { pulledUp(down) } ?: true
                        if (!pulled) return@awaitEachGesture
                        val eyes = view()
                        fun onStage(p: Offset): Offset? { val s = stage(); val i = place; return if (s != null && i != null && s.isAttached && i.isAttached) s.localPositionOf(i, p) else null }
                        // A little above the finger, so the finger does not hide it.
                        fun spot(p: Offset) = eyes.place(p - Offset(0f, lift))
                        val start = onStage(down.position)?.let(::spot) ?: return@awaitEachGesture
                        if (!session.bring(kind, start.x, start.z)) return@awaitEachGesture
                        session.carry(start.x, start.z, true)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        while (true) {
                            val event = awaitPointerEvent()
                            val c = event.changes.firstOrNull { it.id == down.id }
                            if (c == null || c.isConsumed) { session.letGo(); break }
                            event.changes.forEach { it.consume() }
                            onStage(c.position)?.let { p ->
                                spot(p)?.let { session.carry(it.x, it.z, p.y > (stage()?.size?.height ?: 0) - bottom()) }
                            }
                            if (!c.pressed) {
                                session.drop()
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                break
                            }
                        }
                    }
                }.padding(horizontal = 4.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PlantImage(kind, Modifier.size(64.dp))
                Text(names[kind.ordinal], color = glassInk(), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Drawn upwards out of the strip. Sideways is a scroll, a lift is a tap, and both stay with the strip. */
private suspend fun AwaitPointerEventScope.pulledUp(down: PointerInputChange): Boolean {
    val slop = viewConfiguration.touchSlop
    while (true) {
        val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
        if (c == null || !c.pressed || c.isConsumed) return false
        val d = c.position - down.position
        if (d.y < -slop && -d.y > abs(d.x)) { c.consume(); return true }
        if (abs(d.x) > slop || d.y > slop) return false
    }
}

@Composable
private fun PlantImage(kind: PlantKind, modifier: Modifier) {
    val px = with(LocalDensity.current) { 64.dp.roundToPx() }.coerceAtMost(208)
    val motion = LocalMotionPolicy.current
    var picture by remember(kind) { mutableStateOf(pictures[kind]) }
    LaunchedEffect(kind) {
        if (picture == null) picture = withContext(Dispatchers.Default) {
            pictures.getOrPut(kind) {
                android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888).also { b ->
                    // Already premultiplied, as the bitmap stores it.
                    b.copyPixelsFromBuffer(java.nio.IntBuffer.wrap(PlantPicture.draw(PlantShapes.of(kind, 0), px).also(::toRgba)))
                }.asImageBitmap()
            }
        }
    }
    val shown = animateFloatAsState(if (picture != null) 1f else 0f, motion.enter(), label = "picture")
    Box(modifier) { picture?.let { Image(it, null, Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }) } }
}

/** One picture of each kind for as long as the app lives: under three megabytes together. */
private val pictures = ConcurrentHashMap<PlantKind, ImageBitmap>()

/** A bitmap's memory is red first, an int's is blue first. */
private fun toRgba(px: IntArray) {
    for (i in px.indices) { val p = px[i]; px[i] = p and 0xff00ff00.toInt() or (p and 0xff shl 16) or (p ushr 16 and 0xff) }
}

/** What can be done with the chosen plant. */
@Composable
private fun Tools(session: GardenSession, modifier: Modifier) {
    val plant = session.plant ?: return
    val motion = LocalMotionPolicy.current
    val shown = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown.value = true }
    val alpha = animateFloatAsState(if (shown.value) 1f else 0f, motion.enterDelayed(), label = "tools")
    val name = stringArrayResource(R.array.garden_kinds)[plant.kind.ordinal]
    val moves = listOf(R.string.garden_left to Offset(-0.5f, 0f), R.string.garden_right to Offset(0.5f, 0f), R.string.garden_back to Offset(0f, -0.5f), R.string.garden_forward to Offset(0f, 0.5f))
        .map { (label, by) -> CustomAccessibilityAction(stringResource(label)) { session.nudge(by.x.toDouble(), by.y.toDouble()); true } }
    val others = listOf(CustomAccessibilityAction(stringResource(R.string.garden_next)) { session.chooseNext(1); true },
        CustomAccessibilityAction(stringResource(R.string.garden_previous)) { session.chooseNext(-1); true })
    Row(modifier.solidToFinger().graphicsLayer { this.alpha = alpha.value }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, Modifier.semantics { liveRegion = LiveRegionMode.Polite; customActions = moves + others }, color = glassInk(),
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val size = stringResource(R.string.garden_size)
            val percent = "${(plant.size * 100).roundToInt()}%"
            Text("$size · $percent", Modifier.clearAndSetSemantics { }, color = glassMuted(), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Slider(value = plant.size.toFloat(), valueRange = PlantBed.MIN_SIZE.toFloat()..PlantBed.MAX_SIZE.toFloat(),
                onValueChange = { session.size(it.toDouble()) }, onValueChangeFinished = session::sized,
                modifier = Modifier.heightIn(min = Sizes.touch).semantics { contentDescription = size; stateDescription = percent },
                colors = SliderDefaults.colors(thumbColor = glassAccent(), activeTrackColor = glassAccent(), inactiveTrackColor = glassMuted().copy(alpha = 0.35f)))
        }
        Spacer(Modifier.width(6.dp))
        Tool(GardenIcons.turn, stringResource(R.string.garden_turn)) { session.turn(if (plant.kind.row > 0) 45.0 else 30.0) }
        Tool(GardenIcons.copy, stringResource(R.string.garden_duplicate), action = session::duplicate)
        Tool(GardenIcons.bin, stringResource(R.string.garden_remove), action = session::remove)
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, action: () -> Unit) {
    Column(Modifier.widthIn(min = 54.dp).heightIn(min = 56.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = action).padding(horizontal = 3.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(24.dp), tint = glassInk())
        Spacer(Modifier.height(3.dp))
        Text(label, color = glassInk(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** While a plant is carried the panel is the place to let it go for good. */
@Composable
private fun Basket(session: GardenSession, modifier: Modifier) {
    val held = session.held
    val motion = LocalMotionPolicy.current
    val shown = animateFloatAsState(if (held != null) 1f else 0f, if (held != null) motion.enter() else motion.exit(), label = "basket")
    var fresh by remember { mutableStateOf(false) }
    SideEffect { if (session.held != null) fresh = session.fresh }
    val out by remember { derivedStateOf { shown.value <= 0f } }
    if (out && held == null) return
    val over = animateFloatAsState(if (held?.leaving == true) 1f else 0f, motion.settle(), label = "over")
    val ink = glassInk()
    val alert = glassError()
    val ground = if (LocalBrightGlass.current) Palette.GlassReading.copy(alpha = 1f) else Palette.Sheet
    Box(modifier.graphicsLayer { alpha = shown.value }.clip(RoundedCornerShape(16.dp)).background(ground), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(alert.copy(alpha = 0.16f * over.value))
            drawRoundRect(if (over.value > 0.5f) alert else ink.copy(alpha = 0.5f), Offset(2f, 2f), androidx.compose.ui.geometry.Size(size.width - 4f, size.height - 4f), CornerRadius(15.dp.toPx()),
                style = Stroke((1.2f + over.value).dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
        }
        Row(Modifier.graphicsLayer { val s = 1 + 0.06f * over.value; scaleX = s; scaleY = s }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(GardenIcons.bin, null, Modifier.size(26.dp), tint = if (held?.leaving == true) alert else ink)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(if (fresh) R.string.garden_give_up else R.string.garden_bin), color = if (held?.leaving == true) alert else ink, style = MaterialTheme.typography.labelLarge)
        }
    }
}

internal object GardenIcons {
    val bin: ImageVector by lazy {
        ShellIcons.outline("Bin") {
            moveTo(4.5f, 6.5f); lineTo(19.5f, 6.5f)
            moveTo(9.5f, 6.5f); lineTo(9.5f, 4f); lineTo(14.5f, 4f); lineTo(14.5f, 6.5f)
            moveTo(6.5f, 6.5f); lineTo(7.4f, 20f); lineTo(16.6f, 20f); lineTo(17.5f, 6.5f)
            moveTo(10.2f, 10.5f); lineTo(10.5f, 16.2f)
            moveTo(13.8f, 10.5f); lineTo(13.5f, 16.2f)
        }
    }
    val copy: ImageVector by lazy {
        ShellIcons.outline("Copy") {
            moveTo(9f, 9f); lineTo(20f, 9f); lineTo(20f, 20f); lineTo(9f, 20f); close()
            moveTo(15f, 6f); lineTo(15f, 4f); lineTo(4f, 4f); lineTo(4f, 15f); lineTo(6f, 15f)
        }
    }
    val turn: ImageVector by lazy {
        ShellIcons.outline("TurnPlant") {
            moveTo(19.5f, 12f)
            curveTo(19.5f, 16.1f, 16.1f, 19.5f, 12f, 19.5f)
            curveTo(7.9f, 19.5f, 4.5f, 16.1f, 4.5f, 12f)
            curveTo(4.5f, 7.9f, 7.9f, 4.5f, 12f, 4.5f)
            curveTo(14.6f, 4.5f, 16.9f, 5.8f, 18.2f, 7.8f)
            moveTo(18.8f, 3.6f); lineTo(18.8f, 8.2f); lineTo(14.2f, 8.2f)
        }
    }
}
