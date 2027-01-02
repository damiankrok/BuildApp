package com.buildplan.preview.ui.edit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.ui.CopyFault
import com.buildplan.preview.edit.EditSheet
import com.buildplan.preview.edit.EditorProblem
import com.buildplan.preview.edit.EditorStatus
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.ui.Depth
import com.buildplan.preview.ui.GardenIcons
import com.buildplan.preview.ui.GlassSurface
import com.buildplan.preview.ui.LocalMotionPolicy
import com.buildplan.preview.ui.LocalSceneBright
import com.buildplan.preview.ui.Measure
import com.buildplan.preview.ui.Palette
import com.buildplan.preview.ui.PillChip
import com.buildplan.preview.ui.PreviewViewModel
import com.buildplan.preview.ui.ShellIcons
import com.buildplan.preview.ui.Sizes
import com.buildplan.preview.ui.Space
import com.buildplan.preview.ui.clearClick
import com.buildplan.preview.ui.elementTitle
import com.buildplan.preview.ui.glassAccent
import com.buildplan.preview.ui.glassAction
import com.buildplan.preview.ui.glassFill
import com.buildplan.preview.ui.glassInk
import com.buildplan.preview.ui.glassLine
import com.buildplan.preview.ui.glassMuted
import com.buildplan.preview.ui.glassOnAction
import com.buildplan.preview.ui.glassWash
import com.buildplan.preview.ui.lerp
import com.buildplan.preview.ui.smoothstep
import com.buildplan.preview.ui.storeyText
import com.buildplan.preview.ui.ElementWords
import kotlin.math.roundToInt

/** Where the house keeps clear of the editing glass: known before it is drawn, so nothing the glass shows moves the house. */
internal object EditFrame {
    val width = 480.dp
    val sideWidth = 372.dp
    /** The glass with an element in hand, upright. */
    val height = 312.dp
    /** The glass put down: its words and the pull over them. */
    val down = 84.dp
    /** The glass over an open storey: the thing in hand and what is changed most of it. */
    val low = 200.dp
    const val MOST = 0.42f
}

/**
 * The house editor over the house: the outline and the handles on it, one glass at its foot and one short line when there
 * is something to say. It comes out of the shelf's glass ([from], its height in pixels) and goes back into it.
 */
@Composable
internal fun BoxScope.HouseEditor(model: PreviewViewModel, scene: ModelScene, side: Boolean, names: Map<String, String>, onName: (String) -> Unit, from: () -> Float) {
    val now = model.houseEdit
    var last by remember { mutableStateOf(now) }
    if (now != null) last = now
    val edit = last ?: return
    val motion = LocalMotionPolicy.current
    val morph = remember { Animatable(0f) }
    LaunchedEffect(now != null, motion.reduced) {
        val to = if (now != null) 1f else 0f
        if (motion.reduced) morph.snapTo(to) else morph.animateTo(to, if (now != null) motion.morphOpen() else motion.morphClose())
        if (now == null) last = null
    }
    val session = edit.session
    if (now != null) BackHandler { if (!session.back()) model.endHouseEdit() }
    if (!session.flat) EditStage(model, scene, edit) { morph.value }
    EditBar(session, scene, onSide = model::lookAtSide, onBuild = { model.endHouseEdit() }) { morph.value }
    val status = session.status
    EditGlass(session, scene, side, live = now != null, progress = { morph.value }, from = from,
        onDone = { model.endHouseEdit() },
        onAgain = { model.houseEditor.open(scene) },
        onMiddle = edit::placeInMiddle, names = names, onName = onName,
        ready = status is EditorStatus.Ready)
    EditWhisper(session, edit.stage)
}

/** The glass itself, over any house and any sheet: everything it needs comes in, so it can be looked at without a device. */
@Composable
internal fun BoxScope.EditGlass(
    session: EditSession, scene: ModelScene, side: Boolean, live: Boolean, progress: () -> Float, from: () -> Float,
    onDone: () -> Unit, onAgain: () -> Unit, onMiddle: () -> Unit, ready: Boolean, names: Map<String, String> = emptyMap(), onName: (String) -> Unit = {},
) {
    val title = stringResource(R.string.house_edit_title)
    val room = LocalConfiguration.current.screenHeightDp.dp
    val tallest = if (side) room - 24.dp else (room * 0.56f).coerceAtLeast(300.dp)
    val sides = if (side) WindowInsetsSides.Vertical + WindowInsetsSides.Start else WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
    Column(
        Modifier.align(if (side) Alignment.BottomStart else Alignment.BottomCenter)
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(sides)).padding(Space.m)
            .widthIn(max = if (side) EditFrame.sideWidth else EditFrame.width).fillMaxWidth()
            .graphicsLayer {
                alpha = smoothstep(progress() / 0.3f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .then(if (live) Modifier.semantics { paneTitle = title } else Modifier.clearAndSetSemantics { }.pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
            }),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        SaidLine(session)
        if (ready && !session.painting) Beside(session)
        GlassSurface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), tint = if (session.flat) Palette.GlassOpaque else Palette.GlassNight, depth = Depth.panel, liquid = !session.flat, bright = !session.flat && LocalSceneBright.current, reading = true) {
            Box(Modifier.heightIn(max = tallest).layout { words, room2 ->
                val p = words.measure(room2)
                val t = progress().coerceIn(0f, 1f)
                val start = from().takeIf { it > 0f } ?: (p.height * 0.6f)
                layout(p.width, if (t >= 1f) p.height else lerp(start, p.height.toFloat(), t).roundToInt()) {
                    p.placeWithLayer(0, 0) { alpha = smoothstep((progress() - 0.45f) / 0.55f) }
                }
            }) { EditPages(session, scene, ready, names, onName, onDone, onAgain, onMiddle) }
        }
    }
}

private enum class PageKind { PULL, SHEET, ADD, PLACE, TWIN, KEYS, COLOUR, OPTION, GOES, PART, SHAPES, CHANGES }

@Composable
private fun EditPages(session: EditSession, scene: ModelScene, ready: Boolean, names: Map<String, String>, onName: (String) -> Unit, onDone: () -> Unit, onAgain: () -> Unit, onMiddle: () -> Unit) {
    val motion = LocalMotionPolicy.current
    val page = session.page
    val kind = if (session.hold != null && !session.low) PageKind.PULL else when (page) {
        EditPage.Sheet -> PageKind.SHEET
        is EditPage.Add -> PageKind.ADD
        is EditPage.Place -> PageKind.PLACE
        EditPage.Twin -> PageKind.TWIN
        is EditPage.Keys -> PageKind.KEYS
        is EditPage.Colour -> PageKind.COLOUR
        is EditPage.Option -> PageKind.OPTION
        is EditPage.Goes -> PageKind.GOES
        is EditPage.Part -> PageKind.PART
        EditPage.Shapes -> PageKind.SHAPES
        EditPage.Changes -> PageKind.CHANGES
    }
    AnimatedContent(
        kind to page, Modifier.fillMaxWidth(), contentKey = { it.first }, contentAlignment = Alignment.BottomCenter, label = "editPage",
        transitionSpec = { (fadeIn(motion.enterDelayed()) togetherWith fadeOut(motion.quickExit())).using(SizeTransform(clip = true) { _, _ -> motion.reframe() }) },
    ) { (k, p) ->
        when {
            k == PageKind.PULL -> PullLine(session)
            p is EditPage.Add -> AddPage(session, p)
            p is EditPage.Place -> PlacePage(session, p, onMiddle)
            p == EditPage.Twin -> TwinPage(session)
            p is EditPage.Keys -> KeysPage(session, p)
            p is EditPage.Colour -> ColourPage(session, p.param)
            p is EditPage.Option -> OptionPage(session, p.param, scene)
            p is EditPage.Goes -> GoesPage(session, p, scene)
            p is EditPage.Part -> PartPage(session, p, onWhole = { session.remove { ids -> ids.filter { scene.objectById(it)?.kind !in HOLES && it !in session.hosts } } })
            p == EditPage.Shapes -> ShapesPage(session)
            p == EditPage.Changes -> ChangesPage(session, scene, names)
            else -> SheetPage(session, scene, ready, onName, onDone, onAgain)
        }
    }
}

/** While a handle is pulled the glass is one line, so the house is seen. */
@Composable
private fun PullLine(session: EditSession) {
    // The last pull stays on the line while it leaves.
    var last by remember { mutableStateOf(session.hold) }
    session.hold?.let { last = it }
    val hold = last ?: return
    val read by remember(hold) { derivedStateOf { session.pulse; hold.read } }
    val line = session.caught.firstNotNullOfOrNull { EditWords.guides[it.code] }?.let { stringResource(it) }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 18.dp, vertical = Space.s), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        for (r in read) {
            Text(paramWord(r.param, session.sheet?.kind), Modifier.weight(1f, fill = false), color = glassMuted(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(r.said, color = glassInk(), style = Measure.inline, maxLines = 1, softWrap = false)
        }
        if (line != null) Text(line, Modifier.weight(1f, fill = false), color = glassAccent(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// --------------------------------------------------------------------------------------------------- the thing in hand

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SheetPage(session: EditSession, scene: ModelScene, ready: Boolean, onName: (String) -> Unit, onDone: () -> Unit, onAgain: () -> Unit) {
    val motion = LocalMotionPolicy.current
    // The engine measures for a moment before the rows come: the glass grows to them, it does not jump.
    val status = session.status
    val can = ready && !session.painting
    Column(Modifier.fillMaxWidth().then(if (can) Modifier.folding(session::fold) else Modifier).animateContentSize(motion.reframe()).padding(top = if (can) 0.dp else 6.dp, bottom = 6.dp)) {
        val id = session.chosen
        val sheet = session.sheet?.takeIf { it.target == id }
        if (can) Pull(session)
        if (can && session.low) {
            // While the next thing is being measured the words of the last one keep their place.
            if (id != null) session.sheet?.takeIf { session.tabs.isNotEmpty() }?.let { TabRow(session, it) } ?: Spacer(Modifier.height(Sizes.touch + Space.s))
            else Foot(session, true, onDone)
            return@Column
        }
        if (status is EditorStatus.Unavailable) Trouble(status.reason, onAgain)
        else if (id == null) Nothing(session, scene, ready)
        else {
            if (session.painting) { if (sheet != null) MaterialHead(session, thingWord(id, sheet, scene)) } else ThingHead(session, scene, sheet, onName)
            if (sheet != null && session.painting) MaterialCells(session, sheet, scene, Modifier.weight(1f, fill = false))
            else if (sheet != null && sheet.params.isEmpty() && sheet.additions.isNotEmpty()) {
                val names = sheet.additions.map { additionWord(it).lowercase() }.joinToString(", ")
                Text(stringResource(R.string.house_edit_only_add, names), Modifier.padding(horizontal = 18.dp, vertical = Space.s), color = glassMuted(), style = MaterialTheme.typography.bodyMedium)
            } else if (sheet != null && session.flat) {
                if (session.more || !QuickRow(session, sheet)) {
                    if (session.tabs.size > 1) TabRow(session, sheet)
                    SheetCells(session, sheet, scene, Modifier.weight(1f, fill = false))
                }
                if (session.more) QuietButton(stringResource(R.string.house_edit_fewer), { session.showMore(false) }, Modifier.padding(start = 14.dp, top = Space.xs))
            } else if (sheet != null) {
                if (session.tabs.isNotEmpty()) TabRow(session, sheet)
                SheetCells(session, sheet, scene, Modifier.weight(1f, fill = false))
            } else Text(stringResource(if (ready) R.string.house_edit_looking else R.string.house_edit_opening), Modifier.padding(horizontal = 18.dp, vertical = Space.m),
                color = glassMuted(), style = MaterialTheme.typography.bodyMedium)
        }
        if (!ready && status !is EditorStatus.Unavailable) Starting()
        Foot(session, ready, onDone)
    }
}

/** The engine is coming up: a quiet line, and the house can be turned meanwhile. */
@Composable
private fun Starting() {
    if (LocalMotionPolicy.current.reduced) return
    LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp).height(2.dp).clip(CircleShape).clearAndSetSemantics { },
        color = glassAccent(), trackColor = glassLine())
}

@Composable
private fun Trouble(reason: EditorProblem, onAgain: () -> Unit) {
    Column(Modifier.padding(horizontal = 18.dp, vertical = Space.s)) {
        Text(stringResource(R.string.house_edit_title), color = glassInk(), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(when (reason) {
            EditorProblem.NO_ENGINE -> R.string.house_edit_no_engine
            EditorProblem.NO_MODEL -> R.string.house_edit_no_model
            EditorProblem.STOPPED -> R.string.house_edit_stopped
            EditorProblem.STORAGE -> R.string.house_edit_storage
        }), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = glassMuted(), style = MaterialTheme.typography.bodyMedium)
        if (reason == EditorProblem.STOPPED || reason == EditorProblem.STORAGE) QuietButton(stringResource(R.string.house_edit_again), onAgain, Modifier.padding(top = Space.s))
        if (reason == EditorProblem.STOPPED) CopyFault()
    }
}

/** Nothing in hand: how to begin, and the storeys, which no finger can point at. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Nothing(session: EditSession, scene: ModelScene, ready: Boolean) {
    Column(Modifier.fillMaxWidth().padding(top = Space.xs)) {
        Text(stringResource(if (session.painting) R.string.house_paint_title else R.string.house_edit_title), Modifier.padding(horizontal = 18.dp).semantics { heading() }, color = glassInk(), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(if (ready) { if (session.painting) R.string.house_paint_hint else if (session.flat) R.string.house_edit_hint_plan else R.string.house_edit_hint } else R.string.house_edit_opening), Modifier.padding(horizontal = 18.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = glassMuted(), style = MaterialTheme.typography.bodyMedium)
        if (scene.levels.isNotEmpty() && !session.flat && !session.painting) {
            FlowRow(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Text(stringResource(R.string.house_edit_storeys), Modifier.padding(start = Space.xs).align(Alignment.CenterVertically), color = glassMuted(), style = MaterialTheme.typography.labelMedium)
                for (l in scene.levels) PillChip(ElementWords.storey(l.label, l.index)?.let { storeyText(it) } ?: l.label, false, { session.choose(l.id) }, role = Role.Button)
            }
        }
    }
}

/** What is in hand, what it stands in — a touch goes there — and what can be done with the whole of it. */
@Composable
private fun ThingHead(session: EditSession, scene: ModelScene, sheet: EditSheet?, onName: (String) -> Unit) {
    val id = session.chosen ?: return
    val name = thingWord(id, sheet, scene)
    val host = session.hosts.firstOrNull()
    val hostName = host?.let { thingWord(it, null, scene) }
    val step = hostName?.let { stringResource(R.string.house_edit_host, it, name) }
    val actions = sheet?.actions.orEmpty().filter { it.code in EditWords.actions }.sortedBy { ORDER.indexOf(it.code) }
    val brief = LocalDensity.current.fontScale > 1.15f || actions.size > 4
    val unpick = stringResource(R.string.house_edit_unpick)
    val levels = remember(scene) { scene.levels.map { it.id }.toSet() }
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                .then(if (host != null) Modifier.clickable(role = Role.Button, onClickLabel = step) { session.choose(host) } else Modifier)
                .heightIn(min = 54.dp).padding(horizontal = Space.s, vertical = 3.dp).semantics(mergeDescendants = true) {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                    customActions = listOf(CustomAccessibilityAction(unpick) { session.choose(null); true })
                },
            verticalArrangement = Arrangement.Center,
        ) {
            Text(name, color = glassInk(), style = MaterialTheme.typography.titleMedium, maxLines = if (host == null) 2 else 1, overflow = TextOverflow.Ellipsis)
            if (hostName != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(hostName, Modifier.weight(1f, fill = false), color = glassAccent(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(ShellIcons.chevronRight, null, tint = glassAccent(), modifier = Modifier.size(15.dp))
            }
        }
        if (sheet?.kind == "ROOM") Tool(EditIcons.pencil, stringResource(R.string.house_edit_name), brief) { onName(id) }
        for (a in actions) key(a.code) {
            Tool(when (a.code) { "REMOVE" -> GardenIcons.bin; "DUPLICATE" -> GardenIcons.copy; "SPLIT" -> EditIcons.split; "PART" -> EditIcons.part; "PAIR" -> EditIcons.twin; else -> EditIcons.mirror }, stringResource(EditWords.actions.getValue(a.code)), brief, on = a.code == "PAIR" && sheet?.twin != null) {
                when (a.code) {
                    "REMOVE" -> session.remove { ids -> ids.filter { it !in levels && scene.objectById(it)?.kind !in HOLES && it !in session.hosts } }
                    "DUPLICATE" -> session.duplicate()
                    "SPLIT" -> session.split()
                    "PART" -> session.shapes()
                    "MIRROR" -> session.mirror()
                    "PAIR" -> session.twin()
                }
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, brief: Boolean, on: Boolean = false, action: () -> Unit) {
    Column(Modifier.width(if (brief) Sizes.touch else 54.dp).heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(if (on) glassWash() else androidx.compose.ui.graphics.Color.Transparent).clickable(role = Role.Button, onClickLabel = label, onClick = action)
        .then(if (brief) Modifier.semantics { contentDescription = label } else Modifier), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(23.dp), tint = if (on) glassAccent() else glassInk())
        if (!brief) Text(label, color = if (on) glassAccent() else glassInk(), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Back and forth, something new, and the way out: always there, never scrolled away. */
@Composable
private fun Foot(session: EditSession, ready: Boolean, onDone: () -> Unit) {
    val speak = com.buildplan.preview.ui.LocalTouchSound.current
    val narrow = LocalDensity.current.fontScale > 1.25f || LocalConfiguration.current.screenWidthDp < 360
    Row(Modifier.fillMaxWidth().padding(start = Space.s, end = 10.dp, top = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        FootIcon(EditIcons.undo, stringResource(R.string.house_edit_undo), session.canUndo) { speak(com.buildplan.preview.ui.Touch.UNDO); session.undo() }
        // Only while there is something to do again.
        if (session.canRedo) FootIcon(EditIcons.redo, stringResource(R.string.house_edit_redo), true) { session.redo() }
        if (ready) PaintSwitch(session, narrow || session.canRedo)
        Spacer(Modifier.weight(1f))
        val add = stringResource(R.string.house_edit_add)
        if (ready && !session.painting) Row(Modifier.heightIn(min = Sizes.touch).widthIn(min = Sizes.touch).clip(RoundedCornerShape(16.dp)).background(glassFill())
            .clickable(role = Role.Button, onClickLabel = add) { session.offer() }.padding(horizontal = if (narrow) 12.dp else 14.dp).then(if (narrow) Modifier.semantics { contentDescription = add } else Modifier),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
            Icon(EditIcons.plus, null, tint = glassInk(), modifier = Modifier.size(20.dp))
            if (!narrow) Text(add, color = glassInk(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
        Spacer(Modifier.width(Space.s))
        MainButton(stringResource(R.string.house_edit_done), onDone)
    }
}

/** "Materiały": the house is painted and clad by touch, or it is built again. */
@Composable
private fun PaintSwitch(session: EditSession, brief: Boolean) {
    val label = stringResource(R.string.house_paint)
    val on = session.painting
    val speak = com.buildplan.preview.ui.LocalTouchSound.current
    Row(Modifier.heightIn(min = Sizes.touch).widthIn(min = Sizes.touch).clip(RoundedCornerShape(16.dp)).background(if (on) glassWash() else androidx.compose.ui.graphics.Color.Transparent)
        .toggleable(on, role = Role.Switch) { speak(com.buildplan.preview.ui.Touch.SWITCH); session.paintHouse(it) }.padding(horizontal = 10.dp).semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        Icon(EditIcons.roller, null, Modifier.size(23.dp), tint = if (on) glassAccent() else glassInk())
        if (!brief || on) Text(label, Modifier.clearAndSetSemantics { }, color = if (on) glassAccent() else glassInk(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

@Composable
private fun MaterialHead(session: EditSession, name: String) {
    val unpick = stringResource(R.string.house_edit_unpick)
    Text(name, Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 18.dp, vertical = 6.dp).semantics {
        heading()
        liveRegion = LiveRegionMode.Polite
        customActions = listOf(CustomAccessibilityAction(unpick) { session.choose(null); true })
    }, color = glassInk(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun FootIcon(icon: ImageVector, label: String, enabled: Boolean, action: () -> Unit) {
    Box(Modifier.size(Sizes.touch).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = action).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = glassInk().copy(alpha = if (enabled) 1f else 0.32f), modifier = Modifier.size(24.dp))
    }
}

/** What is wanted beside the house whatever the glass shows: a way back while it is down, and whether things snap. */
@Composable
private fun Beside(session: EditSession) {
    val speak = com.buildplan.preview.ui.LocalTouchSound.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.End)) {
        if (session.low && session.chosen != null && session.canUndo) BesideGlass(session) {
            FootIcon(EditIcons.undo, stringResource(R.string.house_edit_undo), true) { speak(com.buildplan.preview.ui.Touch.UNDO); session.undo() }
        }
        BesideGlass(session) { MagnetSwitch(session.magnet) { speak(com.buildplan.preview.ui.Touch.SWITCH); session.attract(it) } }
    }
}

@Composable
private fun BesideGlass(session: EditSession, content: @Composable BoxScope.() -> Unit) =
    GlassSurface(Modifier, shape = RoundedCornerShape(com.buildplan.preview.ui.Radius.pill), tint = if (session.flat) Palette.GlassOpaque else Palette.GlassNight, liquid = !session.flat, bright = !session.flat && LocalSceneBright.current, content = content)

/** "Przyciągaj": on it is lit and whole, off it is struck through. */
@Composable
internal fun MagnetSwitch(on: Boolean, named: Boolean = true, onChange: (Boolean) -> Unit) {
    val label = stringResource(R.string.house_edit_magnet)
    Row(Modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(com.buildplan.preview.ui.Radius.pill)).background(if (on) glassWash() else androidx.compose.ui.graphics.Color.Transparent)
        .toggleable(on, role = Role.Switch, onValueChange = onChange).padding(start = 12.dp, end = if (named) 16.dp else 12.dp).semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(if (on) EditIcons.magnet else EditIcons.magnetOff, null, Modifier.size(22.dp), tint = if (on) glassAccent() else glassMuted())
        if (named) Text(stringResource(R.string.house_edit_snap_short), Modifier.clearAndSetSemantics { }, color = if (on) glassAccent() else glassMuted(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

/** The glass goes down under a finger drawn down over it, and comes up again. */
private fun Modifier.folding(onFold: (Boolean) -> Unit): Modifier = pointerInput(onFold) {
    var gone = 0f
    detectVerticalDragGestures(onDragStart = { gone = 0f }) { change, by ->
        change.consume()
        val before = gone
        gone += by
        val far = FOLD_AT.toPx()
        if (before < far && gone >= far) onFold(true)
        if (before > -far && gone <= -far) onFold(false)
    }
}

/** The bar to draw the glass down or up by; touched, it does the same. */
@Composable
private fun Pull(session: EditSession) {
    val label = stringResource(if (session.low) R.string.house_edit_unfold else R.string.house_edit_fold)
    Box(Modifier.fillMaxWidth().height(22.dp).clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = label) { session.fold(!session.low) }
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(38.dp, 4.dp).background(glassMuted().copy(alpha = 0.55f), CircleShape))
    }
}

@Composable
internal fun MainButton(text: String, action: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(16.dp)).background(if (enabled) glassAction() else glassFill())
        .clearClick(enabled = enabled, action = action).padding(horizontal = Space.l), contentAlignment = Alignment.Center) {
        Text(text, color = if (enabled) glassOnAction() else glassMuted().copy(alpha = 0.6f), style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

@Composable
internal fun QuietButton(text: String, action: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(16.dp)).background(glassFill()).clickable(role = Role.Button, onClick = action).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
        Text(text, color = glassInk(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ------------------------------------------------------------------------------------------------ adding, placing, asking

@Composable
internal fun PageHead(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = Space.l, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        val back = stringResource(R.string.house_edit_cancel)
        Box(Modifier.size(Sizes.touch).clip(CircleShape).clickable(role = Role.Button, onClick = onBack).semantics { contentDescription = back }, contentAlignment = Alignment.Center) {
            Icon(ShellIcons.back, null, tint = glassInk(), modifier = Modifier.size(Sizes.icon))
        }
        Text(title, Modifier.semantics { heading() }, color = glassInk(), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** What can be put up, a kind at a time: the kinds in words, two rows of pictures under them, and nothing beyond the edge. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddPage(session: EditSession, page: EditPage.Add) {
    val inHand = session.chosen != null
    val pages = remember(page.here, page.plot, inHand) { AddKind.pages(page.here, page.plot, inHand) }
    var at by remember(session.chosen) { mutableIntStateOf(0) }
    val now = at.coerceIn(0, pages.lastIndex)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        PageHead(stringResource(if (page.here.isEmpty()) R.string.house_edit_add_plot else if (inHand) R.string.house_edit_add_here else R.string.house_edit_add_house), session::home)
        if (pages.size > 1) FlowRow(Modifier.fillMaxWidth().padding(horizontal = 14.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((i, p) in pages.withIndex()) PillChip(stringResource(p.first ?: R.string.house_edit_add_this), i == now, { at = i })
        }
        val codes = pages[now].second
        val across = if (LocalDensity.current.fontScale > 1.2f) 3 else 4
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = Space.xs)) {
            for (row in codes.chunked(across)) Row(Modifier.fillMaxWidth()) {
                for (code in row) AddTile(EditDrawings.addition(code), additionWord(code), Modifier.weight(1f)) { session.add(code) }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (page.here.isEmpty() && page.plot.isEmpty()) Text(stringResource(R.string.house_edit_add_none), Modifier.padding(horizontal = 18.dp, vertical = Space.s), color = glassMuted(), style = MaterialTheme.typography.bodyMedium)
    }
}

/** The shapes a part of the wall in hand can be set off in; it appears where the finger touched, and is then in hand. */
@Composable
private fun ShapesPage(session: EditSession) {
    val shapes = EditSession.SHAPES
    val across = if (LocalDensity.current.fontScale > 1.2f) 3 else 4
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        PageHead(stringResource(R.string.house_edit_part_shape), session::home)
        Text(stringResource(R.string.house_edit_part_where), Modifier.padding(horizontal = 18.dp), color = glassMuted(), style = MaterialTheme.typography.bodyMedium)
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = Space.xs)) {
            for (row in shapes.chunked(across)) Row(Modifier.fillMaxWidth()) {
                for (s in row) AddTile(EditDrawings.option("zoneShape", s), optionWord("zoneShape", s), Modifier.weight(1f)) { session.setOff(s) }
                repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun AddTile(drawing: EditDrawing?, name: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 2.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.background(glassFill(), RoundedCornerShape(12.dp)).padding(horizontal = 7.dp, vertical = 5.dp)) {
            EditDrawingView(drawing ?: UNKNOWN, Modifier.width(54.dp))
        }
        Text(name, color = glassInk(), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlacePage(session: EditSession, page: EditPage.Place, onMiddle: () -> Unit) {
    val long = page.what in EditSession.LONG
    val words = stringResource(when {
        session.working -> R.string.house_edit_placing
        page.what == null -> R.string.house_edit_split
        !long -> if (session.flat) R.string.house_edit_place_plan else R.string.house_edit_place
        session.flat && page.start == null -> R.string.house_edit_place_stroke
        page.start == null -> R.string.house_edit_place_start
        else -> R.string.house_edit_place_end
    })
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.m)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            page.what?.let { code ->
                Box(Modifier.background(glassFill(), RoundedCornerShape(12.dp)).padding(horizontal = 7.dp, vertical = 5.dp)) { EditDrawingView(EditDrawings.addition(code) ?: UNKNOWN, Modifier.width(50.dp)) }
            }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                page.what?.let { Text(additionWord(it), color = glassInk(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                Text(words, color = glassMuted(), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (session.working) Starting()
        Row(Modifier.fillMaxWidth().padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.End)) {
            if (!long) QuietButton(stringResource(if (page.what == null) R.string.house_edit_split_middle else R.string.house_edit_place_middle), onMiddle)
            QuietButton(stringResource(R.string.house_edit_cancel), { session.back() })
        }
    }
}

/** What is the thing in hand to mirror: the next touch on the house says. */
@Composable
private fun TwinPage(session: EditSession) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = Space.m)) {
        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(stringResource(R.string.house_edit_twin), color = glassInk(), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.house_edit_twin_note), color = glassMuted(), style = MaterialTheme.typography.bodyMedium)
        }
        if (session.working) Starting()
        Row(Modifier.fillMaxWidth().padding(top = Space.s), horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.End)) {
            QuietButton(stringResource(R.string.house_edit_cancel), { session.back() })
        }
    }
}

@Composable
private fun GoesPage(session: EditSession, page: EditPage.Goes, scene: ModelScene) {
    val name = thingWord(page.target, session.sheet, scene)
    val counted = page.others.groupBy { id -> scene.objectById(id)?.let { elementTitle(it) } ?: stringResource(R.string.edit_kinds_OTHER) }
        .map { (n, ids) -> n.lowercase() to ids.size }
    val list = counted.map { (n, c) -> if (c == 1) n else stringResource(R.string.house_edit_goes_count, n, c) }.joinToString(", ")
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = Space.m)) {
        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Assertive }) {
            Text(stringResource(R.string.house_edit_goes_title, name.replaceFirstChar { it.lowercaseChar() }), color = glassInk(), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.house_edit_goes_too, list), color = glassMuted(), style = MaterialTheme.typography.bodyMedium)
        }
        Row(Modifier.fillMaxWidth().padding(top = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.End)) {
            QuietButton(stringResource(R.string.house_edit_keep), session::home)
            MainButton(stringResource(R.string.edit_actions_REMOVE), { session.removeNow(page.target) })
        }
    }
}

/** A wall that others divide: how much of it goes is shown on it, and said here. */
@Composable
private fun PartPage(session: EditSession, page: EditPage.Part, onWhole: () -> Unit) {
    val why = session.why?.let { saidWord(EditWord.Refused(it, null)) }?.takeIf { session.blocked }
    Column(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = Space.s)) {
        PageHead(stringResource(R.string.house_edit_part_title), session::home)
        Text(why ?: stringResource(R.string.house_edit_part_hint, EditNumbers.say("LENGTH", page.part.length)), Modifier.padding(horizontal = 18.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = if (why == null) glassMuted() else glassInk(), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = Space.m), horizontalArrangement = Arrangement.spacedBy(Space.s, Alignment.End)) {
            QuietButton(stringResource(R.string.house_edit_part_whole), onWhole, Modifier.weight(1f, fill = false))
            MainButton(stringResource(R.string.house_edit_part_take), { session.removePart() }, enabled = why == null)
        }
    }
}

// ---------------------------------------------------------------------------------------------------------- one short line

/** What a word stands in: dark, over the house or over the glass alike. */
@Composable
private fun Word(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.clip(RoundedCornerShape(18.dp)).background(Palette.GlassOpaque).padding(start = Space.l, end = if (action == null) Space.l else Space.xs).heightIn(min = if (action == null) 40.dp else Sizes.touch)
        .semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f, fill = false).padding(vertical = Space.s), color = Palette.Ink, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (action != null) Box(Modifier.heightIn(min = Sizes.touch).clip(RoundedCornerShape(15.dp)).clickable(role = Role.Button, onClick = onAction).padding(horizontal = Space.m), contentAlignment = Alignment.Center) {
            Text(action, color = Palette.Accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** Over an open storey every word stands over the glass. */
private fun EditSession.near(): String? = if (flat) null else (said?.word as? EditWord.Refused)?.handle

/** A line over the glass: what followed, what was taken away and the way back. It goes by itself. */
@Composable
private fun SaidLine(session: EditSession) {
    val said = session.said
    val motion = LocalMotionPolicy.current
    var last by remember { mutableStateOf<Said?>(null) }
    if (said != null && session.near() == null) last = said
    LaunchedEffect(said) {
        if (said == null) return@LaunchedEffect
        kotlinx.coroutines.delay(if (said.word == EditWord.Removed || said.word == EditWord.Restored) UNDO_MS else WORD_MS)
        session.heard(said)
    }
    AnimatedVisibility(said != null && session.near() == null && session.hold == null, enter = fadeIn(motion.enter()), exit = fadeOut(motion.exit())) {
        val word = last?.word ?: return@AnimatedVisibility
        val text = saidWord(word) ?: return@AnimatedVisibility
        val back = word == EditWord.Removed || word == EditWord.Restored
        Word(text, action = if (back) stringResource(R.string.house_edit_undo) else null, onAction = { session.undo() })
    }
}

/** Why a handle went back, beside it: said where the owner is looking, clear of the finger. */
@Composable
internal fun EditWhisper(session: EditSession, stage: HandleStage) {
    val said = session.said
    val at = session.near()
    val motion = LocalMotionPolicy.current
    val shown = animateFloatAsState(if (at != null) 1f else 0f, if (at != null) motion.enter() else motion.exit(), label = "whisper")
    var last by remember { mutableStateOf<Pair<String, EditWord>?>(null) }
    if (said != null && at != null) last = at to said.word
    val (key, word) = last ?: return
    val out by remember { derivedStateOf { shown.value <= 0f } }
    if (at == null && out) return
    val text = saidWord(word) ?: return
    val place = remember(said) { stage.placeOf(key) }
    var window by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxWidth().onSizeChanged { window = it.width }) {
        var width by remember { mutableIntStateOf(0) }
        var height by remember { mutableIntStateOf(0) }
        Word(text, modifier = Modifier.widthIn(max = 280.dp).onSizeChanged { width = it.width; height = it.height }.offset {
            val p = place ?: androidx.compose.ui.geometry.Offset(window / 2f, 200.dp.toPx())
            val m = Space.m.toPx()
            IntOffset((p.x - width / 2f).coerceIn(m, (window - width - m).coerceAtLeast(m)).roundToInt(), (p.y - height - 40.dp.toPx()).coerceAtLeast(96.dp.toPx()).roundToInt())
        }.graphicsLayer { alpha = shown.value })
    }
}

internal val UNKNOWN = EditDrawing("M10 9L24 4L38 9V26L24 32L10 26ZM10 9L24 14L38 9M24 14V32")

/** An opening is the hole a window leaves: the owner has never heard of it. */
private val HOLES = setOf("opening", "roofOpening")
private val ORDER = listOf("PART", "SPLIT", "PAIR", "MIRROR", "DUPLICATE", "REMOVE")
private const val WORD_MS = 4_200L
private const val UNDO_MS = 6_500L

/** The room a glass of [height] has with the fingers on it. */
internal fun editHeight(window: Dp, above: Boolean = false, down: Boolean = false): Dp = minOf(if (down) EditFrame.down else if (above) EditFrame.low else EditFrame.height, window * EditFrame.MOST)

/** So far a finger goes before the glass is put down or taken up. */
private val FOLD_AT = 26.dp
