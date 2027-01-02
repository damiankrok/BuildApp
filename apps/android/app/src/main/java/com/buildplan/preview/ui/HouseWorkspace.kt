package com.buildplan.preview.ui

import com.buildplan.preview.presentation.Circuit

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.center
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.buildplan.preview.R
import com.buildplan.preview.ui.edit.EditAbove
import com.buildplan.preview.ui.edit.EditFrame
import com.buildplan.preview.ui.edit.EditIcons
import com.buildplan.preview.ui.edit.HouseEditor
import com.buildplan.preview.ui.edit.editHeight
import com.buildplan.preview.presentation.EffectsQuality
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.analyzer.AnalysisState
import com.buildplan.preview.camera.ContentInsets
import com.buildplan.preview.scene.ModelScene
import kotlin.math.roundToInt

/**
 * The house occupies the viewport. The top menu controls visibility and weather.
 * The bottom handle reveals costs and construction progress without leaving the model.
 * A tap on the total opens the statistics camera and breakdown.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HouseWorkspace(
    model: PreviewViewModel,
    progress: ProgressViewModel,
    costs: CostsViewModel,
    analyzer: AnalyzerViewModel,
    sheet: Sheet?,
    /** A house analysed on this phone while this one was open, offered by its key; null when there is none. */
    readyKey: String?,
    onOpenSheet: (Sheet) -> Unit,
    onCloseSheet: () -> Unit,
    onOpenHouse: (String) -> Unit,
    onAnalyze: () -> Unit,
    adding: AddHouseActions,
) {
    // v3.56.0: the owner's names for this house's rooms are the rooms' names everywhere the workspace names them
    androidx.compose.runtime.CompositionLocalProvider(LocalOwnerNames provides model.roomNames) {
        HouseWorkspaceContent(model, progress, costs, analyzer, sheet, readyKey, onOpenSheet, onCloseSheet, onOpenHouse, onAnalyze, adding)
    }
}

@Composable
private fun HouseWorkspaceContent(
    model: PreviewViewModel,
    progress: ProgressViewModel,
    costs: CostsViewModel,
    analyzer: AnalyzerViewModel,
    sheet: Sheet?,
    readyKey: String?,
    onOpenSheet: (Sheet) -> Unit,
    onCloseSheet: () -> Unit,
    onOpenHouse: (String) -> Unit,
    onAnalyze: () -> Unit,
    adding: AddHouseActions,
) {
    // A model kept with limitations is said once per house per process, on the status pill; after that the
    // fact stays in the menu and on the source sheet (cycle 1, P1-2).
    var limitedSeen by rememberSaveable { mutableStateOf("") }
    // K1: the cost list, an in-window modal sheet (the entry card and the notice stand over it); hidden where costs are not kept.
    var costListOpen by rememberSaveable { mutableStateOf(false) }
    // The place the board wants shown on the house, until the workspace has gone there.
    var houseAsked by remember { mutableStateOf<StatisticsFocus?>(null) }
    // Keep the same loader until the saved construction state is known. A finished house must
    // never flash before a foundation-only record, even on a slow filesystem.
    val waitingForProgress = model.screen is ScreenState.Ready && (progress.session?.scene !== model.scene || !costs.settled)
    // OWNER (1426): with no cost yet there is no list to show; the amount opens the statistics, and they offer an example.
    fun openCosts() { if (costs.readOnly || costs.book?.costs?.isEmpty() == false) costListOpen = true else houseAsked = StatisticsFocus() }
    val costsShown = costs.enabled && model.screen is ScreenState.Ready && !waitingForProgress
    // The "+" glass the entry card grows out of.
    val costCard = remember { CostCardLink() }
    val backdrop = if (android.os.Build.VERSION.SDK_INT >= 31) {
        remember { HouseBackdrop() }
    } else null
    // 1433: the inspections and the warranties; an example's bills remind nobody.
    val care: CareViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    LaunchedEffect(costs.book, costs.sampled) { if (!costs.sampled) care.bind(costs.book) }
    if (!costsShown && (costListOpen || care.open || costs.draft != null)) {
        LaunchedEffect(Unit) {
            costListOpen = false
            care.open = false
            costs.closeDraft()
        }
    }
    // 1418: photos under the plaster. The camera and the picker answer to this composition even before the house is read.
    val photos: PhotosViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val photoActions = rememberPhotoActions(photos)
    LaunchedEffect(model.scene) {
        val scene = model.scene
        photos.bind(scene, development = scene != null && model.scenes.firstOrNull { it.key == scene.key }?.isDevelopment == true, liveKeys = model.scenes.mapTo(HashSet()) { it.key })
    }
    val housePhotos = remember(photos, model.scene, costs.choices, photoActions) { model.scene?.let { HousePhotos(photos, it, costs.choices, photoActions) } }
    val context = Context(
        model, progress, analyzer, readyKey, onOpenSheet, onOpenHouse, adding,
        limitedSeen = limitedSeen.split('\n').filter { it.isNotEmpty() }.toSet(),
        onLimitedSeen = { key -> limitedSeen = (limitedSeen.split('\n').filter { it.isNotEmpty() } + key).distinct().joinToString("\n") },
        costs = costs,
        costsShown = costsShown,
        costsOverlay = costListOpen || care.open || care.alive || costs.draft != null || costCard.alive,
        onOpenCostList = ::openCosts,
        houseAsked = houseAsked,
        onHouseShown = { houseAsked = null },
        onAddCost = { preset, from ->
            if (from != null) costCard.origin = from else costCard.growFromMenu()
            costs.startNew(preset)
            // The "+" glass is the card from this frame on: it must not shrink back beside it.
            if (costs.draft != null) costCard.alive = true
        },
        costCard = costCard,
    )
    // The last cost is gone: so is its list.
    LaunchedEffect(costListOpen, costs.book?.costs?.isEmpty()) { if (costListOpen && !costs.readOnly && costs.book?.costs?.isEmpty() == true) costListOpen = false }
    LaunchedEffect(sheet) {
        if (sheet == Sheet.COSTS) {
            onCloseSheet()
            if (costsShown) openCosts()
        }
    }
    val canvasAhead = rememberCanvasAhead(model)
    val brightScene = model.viewer.presentation != PresentationMode.DUSK &&
        !(model.viewer.presentation == PresentationMode.CINEMATIC && model.viewer.weather.phase != com.buildplan.preview.presentation.SunPhase.DAY)
    androidx.compose.runtime.CompositionLocalProvider(LocalHouseBackdrop provides backdrop, LocalSceneBright provides brightScene, LocalHousePhotos provides housePhotos, LocalCanvasAhead provides canvasAhead) {
    Box(Modifier.fillMaxSize().background(Palette.Ground)) {
        when (val screen = model.screen) {
            // The loading words are the loader's own, under the house mark (HouseLoaderHost below).
            is ScreenState.Loading -> WorkspaceMessage("", null, context)
            is ScreenState.Failed -> WorkspaceMessage(stringResource(R.string.house_failed), screen, context)
            is ScreenState.Ready -> if (!waitingForProgress) ReadyWorkspace(model, progress, screen.scene, context, sheet, onCloseSheet)
        }
        if (costsShown) {
            if (costListOpen) CostBoardSheet(costs, onAdd = { costs.startNew(it) }, onEdit = { costs.startEdit(it) }, onRepeat = { costs.startRepeat(it) },
                onHouse = { costListOpen = false; houseAsked = it }, onDismiss = { costListOpen = false }, title = model.scene?.title.orEmpty())
            val things = model.scene?.objects
            CareCardHost(care, costs.book.takeUnless { costs.sampled }, overHouse = !costListOpen,
                about = care.about?.let { id -> things?.firstOrNull { it.id == id } }?.let { careAbout(it) },
                nameOf = { id -> things?.firstOrNull { it.id == id }?.let { elementTitle(it) } }, onBill = { costs.startEdit(it) })
            CostCardHost(costs, costCard, overHouse = !costListOpen && !care.alive)
            val said = LocalTouchSound.current
            LaunchedEffect(costs.notice) { if (costs.notice == CostNotice.SAVED) { said(Touch.SAVED); costs.consumeNotice(CostNotice.SAVED) } }
            if (costs.notice == CostNotice.SAVE_FAILED && costs.draft == null && !costCard.alive) CostTroubleBar(
                onRetry = costs::retrySave,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                    .padding(horizontal = Space.m).padding(top = Sizes.touch + Space.xl)
                    .widthIn(max = PANEL_MAX_WIDTH)
                    .fillMaxWidth(),
            )
        }
        androidx.compose.runtime.key(model.loadCycle) {
            HouseLoaderHost(loading = model.screen is ScreenState.Loading || waitingForProgress ||
                (model.screen is ScreenState.Ready && model.loadPercent < 100),
                percent = model.loadPercent, failed = model.screen is ScreenState.Failed,
                onCovering = { model.loaderCovering = it })
        }
    }
    }
    when (sheet) {
        // The looks and the stages are rests of the shelf: the workspace opens it (and closes this request) itself.
        null, Sheet.STAGES, Sheet.TOOLS, Sheet.COSTS -> Unit
        // H1: over an open house the menu is the house pill's own glass list (ReadyWorkspace); the sheet only where
        // there is no pill for good — a house that failed. While one loads, nothing slides in from below: the request
        // waits for the house and its own list.
        Sheet.MENU -> if (model.screen is ScreenState.Failed) HouseMenuSheet(
            model, analyzer, onDismiss = onCloseSheet, onPick = { onOpenHouse(it.key) },
            onOpenSheet = onOpenSheet,
            costsSummary = costsSummary(costs, costsShown),
        )
        Sheet.ADD -> if (model.screen is ScreenState.Failed) AddHouseSheet(analyzer, adding, onDismiss = onCloseSheet)
        Sheet.SOURCE -> SourceSheet(model, analyzer, progress, onDismiss = onCloseSheet, onAnalyze = onAnalyze)
        Sheet.GALLERY -> DevelopmentGallerySheet(model, onDismiss = onCloseSheet, onPick = { onOpenHouse(it.key) })
    }
}

/** K1: this house's costs in the house menu — the total, or the recovery prompt; null where costs are not kept. */
@Composable
private fun costsSummary(costs: CostsViewModel, shown: Boolean): String? = costs.book?.takeIf { shown }?.let {
    if (costs.readOnly) stringResource(R.string.costs_unavailable)
    else stringResource(R.string.costs_counter, com.buildplan.preview.costs.MoneyText.format(it.total))
}

/** What the header and the loading message need to know about the house and the ways off it. */
private class Context(
    val model: PreviewViewModel,
    val progress: ProgressViewModel,
    val analyzer: AnalyzerViewModel,
    val readyKey: String?,
    val onOpenSheet: (Sheet) -> Unit,
    val onOpenHouse: (String) -> Unit,
    val adding: AddHouseActions,
    val limitedSeen: Set<String>,
    val onLimitedSeen: (String) -> Unit,
    val costs: CostsViewModel,
    /** K1: the counter and the "+" stand over the house (a house whose costs are kept). */
    val costsShown: Boolean,
    /** The cost list or the entry card is open over the house. */
    val costsOverlay: Boolean,
    val onOpenCostList: () -> Unit,
    val houseAsked: StatisticsFocus?,
    val onHouseShown: () -> Unit,
    /** What is already known of the cost, and the glass the card grows out of (null: the "+"). */
    val onAddCost: (CostPreset?, Rect?) -> Unit,
    /** K1.6: where the entry card grows from; while its glass is on screen the "+" stands aside. */
    val costCard: CostCardLink,
)

@Composable
private fun ReadyWorkspace(model: PreviewViewModel, progress: ProgressViewModel, scene: ModelScene, context: Context, sheet: Sheet?, onCloseSheet: () -> Unit) {
    var stop by rememberSaveable(scene.key) { mutableStateOf(ShelfStop.COSTS) }
    val stages = stop == ShelfStop.STAGES
    fun foldShelf() { if (stop.open) stop = ShelfStop.COSTS }
    val care: CareViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    // v3.56.0: the room being named, by id
    var renamingRoom by rememberSaveable { mutableStateOf<String?>(null) }
    renamingRoom?.let { id ->
        RoomNameDialog(
            current = model.roomNames[id].orEmpty(),
            onSave = { name -> model.nameRoom(id, name); renamingRoom = null },
            onDismiss = { renamingRoom = null },
        )
    }
    var hintShown by rememberSaveable { mutableStateOf(true) }
    var statistics by rememberSaveable(scene.key) { mutableStateOf<StatisticsFocus?>(null) }
    val statisticsBook = context.costs.book?.takeIf { context.costsShown }
    val choices = context.costs.choices
    // The amount and the statistics are one glass, and the camera flies while it travels, both ways.
    val statisticsLink = remember(scene.key) { StatisticsLink() }
    val yard = remember(scene, model.garden) { Yard(scene, model.garden) }
    val sampled = context.costs.sampled
    // 1425: the months of the bills, and whether the house is being looked at through them.
    val months = remember(statisticsBook, choices) { statisticsBook?.let { com.buildplan.preview.costs.Chronicle.of(it, choices) }?.takeIf { it.worth } }
    var chronicleOpen by rememberSaveable(scene.key) { mutableStateOf(false) }
    val chronicle = months?.takeIf { chronicleOpen }
    fun closeChronicle() { if (chronicleOpen) { chronicleOpen = false; progress.returnToNow() } }
    fun focusStatistics(next: StatisticsFocus) {
        val frame = statisticsLink.frame ?: return
        if (next == statistics || statisticsLink.leaving) return
        closeChronicle()
        model.showStatistics(next.shot(scene, choices, yard), frame.insets, System.currentTimeMillis())
        statistics = next
        statisticsLink.open = true
    }
    LaunchedEffect(context.houseAsked) {
        val asked = context.houseAsked ?: return@LaunchedEffect
        context.onHouseShown()
        if (statisticsBook != null) { model.clearSelection(); focusStatistics(asked) }
    }
    fun leaveStatistics() {
        if (statistics == null || statisticsLink.leaving) return
        statisticsLink.leaving = true
        model.closeStatistics(System.currentTimeMillis())
    }
    fun endStatistics() {
        model.closeStatistics(System.currentTimeMillis())
        model.releaseStatistics()
        statistics = null
        statisticsLink.open = false
        statisticsLink.leaving = false
    }
    fun backFromStatistics() {
        val parent = statistics?.parent()
        if (parent == null) leaveStatistics() else focusStatistics(parent)
    }
    val now = androidx.compose.runtime.rememberCoroutineScope()
    /** Away at once, with no glass travelling home: something else takes its place. */
    fun dropStatistics() {
        if (statistics == null) return
        endStatistics()
        now.launch { statisticsLink.progress.snapTo(0f) }
    }
    /** The example opens with the story of its build, not with a page of figures. */
    fun startSample() {
        dropStatistics()
        model.clearSelection()
        context.costs.startSample()
        chronicleOpen = context.costs.sampled
    }
    fun endSample() {
        closeChronicle()
        if (statistics != null) leaveStatistics()
        context.costs.endSample()
    }
    DisposableEffect(scene.key, model) {
        onDispose { model.closeStatistics(System.currentTimeMillis()); model.releaseStatistics() }
    }
    LaunchedEffect(statisticsBook == null, sheet, context.costs.readOnly, statisticsLink.frame) {
        val saved = statistics ?: return@LaunchedEffect
        val frame = statisticsLink.frame
        if (sheet != null || context.costs.readOnly) {
            endStatistics()
            statisticsLink.progress.snapTo(0f)
        } else if (statisticsBook != null && frame != null && !statisticsLink.leaving) {
            // Restored after a rotation, or a window of another size: the same scope in the new free space.
            statisticsLink.open = true
            model.showStatistics(saved.shot(scene, choices, yard), frame.insets, System.currentTimeMillis())
        }
    }
    val cinema = model.viewer.presentation == PresentationMode.CINEMATIC
    if (cinema) ClimateEffect(model)
    var climateOpen by rememberSaveable(scene.key, cinema) { mutableStateOf(false) }
    val climateShown = climateOpen && cinema && statistics == null && sheet == null && !context.costsOverlay
    val selected = model.selected
    val view = progress.view
    val motion = LocalMotionPolicy.current

    // Keep the single brand mark in place through open, close and reversals.
    val switcherAsked = sheet == Sheet.MENU || sheet == Sheet.ADD
    val switcherMorph = remember { Animatable(if (switcherAsked) 1f else 0f) }
    LaunchedEffect(switcherAsked, motion.reduced) {
        val to = if (switcherAsked) 1f else 0f
        if (motion.reduced) switcherMorph.snapTo(to) else switcherMorph.animateTo(to, if (switcherAsked) motion.morphOpen() else motion.morphClose())
    }
    val switcherOut by remember(switcherAsked) { derivedStateOf { switcherAsked || switcherMorph.value > 0f } }
    var pillSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }

    // The TOOLS and STAGES launch extras open the same rests as the handle.
    LaunchedEffect(sheet) {
        val asked = when (sheet) {
            Sheet.TOOLS -> ShelfStop.LOOK
            Sheet.STAGES -> ShelfStop.STAGES
            else -> return@LaunchedEffect
        }
        onCloseSheet()
        model.clearSelection()
        stop = asked
    }
    // Another sheet over the house: the photo on its wall steps aside (1418).
    val housePhotos = LocalHousePhotos.current
    LaunchedEffect(sheet) { if (sheet != null) housePhotos?.photos?.closeAll() }
    // Fold the shelf and let the element's panel go while choosing a house.
    LaunchedEffect(switcherAsked) {
        if (switcherAsked) {
            foldShelf()
            model.clearSelection()
        }
    }
    // The next tap may be the cinematic look: its sky and clouds are computed now, off the UI thread.
    LaunchedEffect(stop) { if (stop == ShelfStop.LOOK) model.warmCinematic() }
    // What is paid for counts as built (1415): the bills move "Now", nothing else, and are never written into the progress.
    val paid = remember(statisticsBook, choices) { statisticsBook?.let { com.buildplan.preview.costs.BuildCosts.evidence(it, choices) } ?: com.buildplan.preview.progress.BuildEvidence.NONE }
    LaunchedEffect(progress.session, paid, sampled) { progress.setPaid(paid, sampled) }
    // The construction axis decides which uploaded objects stand; nothing is re-uploaded.
    if (progress.session?.scene === scene && progress.session?.costs == paid && view != null) LaunchedEffect(scene, view?.frame?.visible, view?.frame?.showGarden, view?.frame?.build) {
        model.setConstruction(scene, view?.frame?.visible, view?.frame?.showGarden == true, view?.frame?.build)
    }
    // One gesture teaches the gestures: the hint leaves at the first touch, or by itself.
    // The first steps stay while the house is turned: they are to be tried.
    LaunchedEffect(model.manipulating, model.stepsSeen) { if (model.manipulating && model.stepsSeen) hintShown = false else if (!model.stepsSeen) hintShown = true }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(HINT_MS)
        hintShown = false
    }

    // 1418: what of the house's photos stands over it now.
    val photosShown = housePhotos?.photos?.shown
    // The held element's panel: while it stands nothing else is open over the house.
    val houseEditing = model.houseEditing
    val elementOpen = selected != null && !houseEditing && photosShown == null && statistics == null && sheet == null && !context.costsOverlay && !climateShown && !model.plotEditing && !model.gardenEditing && chronicle == null
    BackHandler(enabled = stop.open && !elementOpen && !houseEditing) { stop = stop.back() }
    BackHandler(enabled = elementOpen) { model.clearSelection() }
    val bare = !stop.open && !elementOpen && !houseEditing && chronicle == null && statistics == null
    BackHandler(enabled = sampled && bare) { endSample() }
    // Whatever else is opened over the house takes the story's place.
    LaunchedEffect(houseEditing, climateOpen, sheet, stop, model.plotEditing, model.gardenEditing) {
        if (houseEditing || climateOpen || sheet != null || stop.open || model.plotEditing || model.gardenEditing) closeChronicle()
    }
    BackHandler(enabled = chronicle != null) { closeChronicle() }
    LaunchedEffect(houseEditing) { if (houseEditing) { foldShelf(); climateOpen = false } }
    // Another house has taken the screen: what was being edited is not this one.
    DisposableEffect(scene.key) { onDispose { if (model.scene?.key != scene.key) model.endHouseEdit() } }
    // v3.56.0: back from inside a room is the way out of it
    BackHandler(enabled = bare && model.visitingRoomId != null) { model.leaveRoom(System.currentTimeMillis()) }
    // One element left alone: the house comes back before anything else is left.
    BackHandler(enabled = bare && model.visitingRoomId == null && model.viewer.isIsolating) { model.showAll() }
    // A look back at a stage is left before the app is: Back returns to the design or the saved state first.
    BackHandler(enabled = bare && !model.viewer.isIsolating && view?.previewStop != null) { progress.returnToNow() }
    BackHandler(enabled = climateShown) { climateOpen = false }
    // Touching the house means being back on the house: a tap on the model closes an open panel.
    // Only taps made since this screen was composed: a panel restored after a rotation stays open (round D).
    val tapsSeen = remember { mutableIntStateOf(model.taps) }
    LaunchedEffect(model.taps) {
        if (model.taps > tapsSeen.intValue) {
            // The looks stay: the house is touched and turned to compare them.
            if (stages) foldShelf()
        }
        tapsSeen.intValue = model.taps
    }

    // A finger on the house, or the house turning on its own for a while (showroom): the chrome steps back.
    val recede by animateFloatAsState(
        targetValue = when {
            model.manipulating -> RECEDED_ALPHA
            model.showroom -> SHOWROOM_ALPHA
            else -> 1f
        },
        animationSpec = if (model.showroom && !model.manipulating) tween(SHOWROOM_FADE_MS) else motion.recede(),
        label = "recede",
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // On its side only when it is also wide: a short, narrow window (split screen) keeps the upright dock.
        val sidePanel = maxHeight < COMPACT_HEIGHT && maxWidth >= SIDE_MIN_WIDTH
        val windowDensity = LocalDensity.current
        // The system's bars and cutout, NOT the keyboard (round D): typing in a panel never moves the dock, refits
        // the house or shrinks the frame; only the open panel stands clear of the keyboard (below).
        val chromeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        // The chrome's footprint, all by arithmetic (round D) — the header row and the dock are constants, so their
        // footprint is known in the very first frame and never trails a layout pass: the arrival shot lands on a home
        // fitted to the real space, and a rotation refits once.
        val chromeTop = chromeInsets.getTop(windowDensity)
        val chromeBottom = chromeInsets.getBottom(windowDensity)
        val chromeLeft = chromeInsets.getLeft(windowDensity, androidx.compose.ui.unit.LayoutDirection.Ltr)
        val chromeRight = chromeInsets.getRight(windowDensity, androidx.compose.ui.unit.LayoutDirection.Ltr)
        val margin = with(windowDensity) { Space.m.toPx() }
        val stripPx = if (sampled) with(windowDensity) { (SAMPLE_STRIP + Space.xl).toPx() } else 0f
        val topInset = (chromeTop + margin + with(windowDensity) { Sizes.touch.toPx() } + stripPx).roundToInt()
        // Of the rest, not of the drag: the house moves over once, when the finger has let go. The looks and the stages
        // stand in the same room, so it holds still between them and while scrubbing.
        val shelfHeight = if (chronicle != null) chronicleHeight(windowDensity.fontScale)
            else ShelfFootprint.of(stop, statisticsBook != null, view?.nowBuild != null, windowDensity.fontScale, ways = !context.costs.readOnly && statisticsBook?.costs?.isNotEmpty() == true).dp
        val dockInset = (chromeBottom + with(windowDensity) { (shelfHeight + Space.m).toPx() }).roundToInt()
        // On its side the dock and its panels are a column at the start: the house is framed beside it, at rest and
        // with a panel open alike — the column's right edge from the window's, in the viewport's own pixels.
        val sideColumnPx = if (sidePanel) {
            val containerW = with(windowDensity) { maxWidth.toPx() } - chromeLeft - chromeRight - 2 * margin
            val columnW = minOf(containerW, with(windowDensity) { DOCK_SIDE_WIDTH.toPx() })
            (chromeLeft + margin + columnW + with(windowDensity) { Space.s.toPx() }).roundToInt()
        } else {
            0
        }
        // What the element's glass covers of the house, when it lies on what was held.
        var elementInsets by remember(scene.key) { mutableStateOf<ContentInsets?>(null) }
        // A fit uses the final frame once. The renderer follows eased insets on entry AND return
        // without asking Compose to lay out the whole workspace on every animation frame.
        val resting = if (sidePanel) {
            ContentInsets(left = sideColumnPx, top = topInset, bottom = (chromeBottom + margin).roundToInt())
        } else {
            ContentInsets(top = topInset, bottom = dockInset)
        }
        val rest = resting
        val statisticsFrame = StatisticsFrame.of(
            constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(),
            ContentInsets(chromeLeft, (chromeTop + stripPx).roundToInt(), chromeRight, chromeBottom), margin, with(windowDensity) { Space.s.toPx() },
            with(windowDensity) { (if (sidePanel) DOCK_SIDE_WIDTH else PANEL_MAX_WIDTH).toPx() }, sidePanel, windowDensity.density, windowDensity.fontScale,
        )
        SideEffect { statisticsLink.frame = statisticsFrame }
        var editorHeight by remember(scene.key) { mutableIntStateOf(0) }
        val editing = model.plotEditing || model.gardenEditing
        val target = when {
            editing -> ContentInsets(left = chromeLeft, right = chromeRight, top = chromeTop,
                bottom = maxOf(chromeBottom, editorHeight))
            // One place for the house, known before the panel is drawn: it never chases the panel's own height.
            // The editing glass changes with what is in hand; the house under the finger never does.
            houseEditing && sidePanel -> ContentInsets(left = (chromeLeft + 2 * margin + with(windowDensity) { EditFrame.sideWidth.toPx() }).roundToInt(), top = topInset, bottom = (chromeBottom + margin).roundToInt())
            houseEditing -> rest.copy(bottom = (chromeBottom + margin + with(windowDensity) { editHeight(maxHeight, model.houseEdit?.session?.flat == true, model.houseEdit?.session?.folded == true).toPx() }).roundToInt())
            climateShown && !sidePanel -> rest.copy(bottom = maxOf(rest.bottom, chromeBottom +
                with(windowDensity) { minOf(CLIMATE_FRAME, maxHeight * 0.45f).roundToPx() }))
            elementOpen -> elementInsets ?: rest
            else -> rest
        }
        val frameLeft = animateIntAsState(target.left, motion.reframe(), label = "frameLeft")
        val frameTop = animateIntAsState(target.top, motion.reframe(), label = "frameTop")
        val frameRight = animateIntAsState(target.right, motion.reframe(), label = "frameRight")
        val frameBottom = animateIntAsState(target.bottom, motion.reframe(), label = "frameBottom")
        val restNow by rememberUpdatedState(rest)
        LaunchedEffect(model) {
            snapshotFlow {
                restNow to ContentInsets(frameLeft.value, frameTop.value, frameRight.value, frameBottom.value)
            }.collect { (r, d) -> model.onChromeInsets(r, d) }
        }
        SideEffect {
            // The house holds still while something is open over it; it may turn again once all is closed.
            model.turntablePaused = editing || houseEditing || climateShown || stop.open || elementOpen || chronicle != null || sheet != null || context.costsOverlay || photosShown != null
        }
        val climateMax = maxHeight * if (sidePanel) 0.85f else 0.58f
        val focus = statistics
        val chartTap = remember(focus) { ChartTap() }
        Viewport(
            scene = scene,
            model = model,
            modifier = Modifier.fillMaxSize(),
            enableHold = !editing && !houseEditing && chronicle == null && photosShown == null && focus == null && !climateShown && !switcherOut && sheet == null && !context.costsOverlay,
            enablePlot = !editing && !houseEditing && focus == null && !climateShown && !switcherOut &&
                sheet == null && !context.costsOverlay && model.viewer.presentation.showsScenery && !model.viewer.isIsolating,
            modalChrome = editing || climateShown || context.costsOverlay || switcherOut || sheet != null,
            coveredChrome = sheet == Sheet.SOURCE || sheet == Sheet.GALLERY || photosShown is PhotoPlaceShown.Open,
            onStatisticsTap = if (model.plotEditing) { _, _, _ -> false } else if (houseEditing) { x, y, picked -> model.houseEdit?.tap(x, y, picked, with(windowDensity) { 22.dp.toPx() }) == true } else if (model.gardenEditing) { _, _, _ -> model.gardenSession?.choose(null); false } else if (focus == null) null else onTap@{ x, y, picked ->
                if (statisticsLink.leaving) return@onTap false
                if (chartTap.consume(x, y)) return@onTap true
                val open = focus.storey(choices)
                // A storey still being opened has no floor to touch yet.
                if (open != null && !model.statisticsFloorReady) return@onTap false
                val projection = model.statisticsProjection(model.viewportWidthPx, model.viewportHeightPx)
                fun plane(y0: Double) = projection.onPlane(x, y, y0)?.let { com.buildplan.preview.costs.PlanPoint(it.x, it.z) }
                val next = StatisticsTouch.scope(focus, scene, choices, yard, picked, open?.let { plane(it.floorElevation(scene)) }, plane(yard.groundY))
                    ?: return@onTap false
                statisticsLink.touches++
                focusStatistics(next)
                true
            },
        )
        if (cinema) {
            val weather = model.viewer.weather
            androidx.compose.animation.Crossfade(weather.phase.takeIf { weather.sky == com.buildplan.preview.presentation.SkyCover.FOG }, animationSpec = motion.enter(), label = "mist") { phase ->
                if (phase != null) MistLayer(phase)
            }
            androidx.compose.animation.Crossfade(weather.falls.takeIf { model.gardenLives && !motion.reduced } ?: com.buildplan.preview.presentation.Falling.NOTHING, animationSpec = motion.enter(), label = "falling") { falls ->
                FallingLayer(falls, weather, calm = model.powerSave || model.thermalHold || model.houseResting || context.costsOverlay || sheet != null && !switcherOut)
            }
        }
        // CINEMATIC has its vignette in the film itself; a second one would be blended over the window at every frame.
        ModelShades(vignette = !cinema)
        val roomNames = editedNames(model, scene, choices)
        EditAbove(model, scene, target, roomNames)
        if (editing) {
            if (model.gardenEditing) GardenEditor(model, scene, target) { editorHeight = it }
            else PlotEditor(model, scene, target) { editorHeight = it }
            return@BoxWithConstraints
        }
        if (focus != null && statisticsBook != null && !context.costs.readOnly) {
            HouseStatistics(
                model, scene, yard, statisticsBook, context.costs.statistics, choices, focus, statisticsLink, statisticsFrame,
                onFocus = ::focusStatistics, onBack = ::backFromStatistics, onClose = ::leaveStatistics, onGone = ::endStatistics,
                onEdit = context.costs::startEdit, onAdd = { if (sampled) endSample(); context.costs.startNew(it) },
                editable = !context.costs.readOnly && !sampled, onSample = if (sampled) null else ::startSample,
                onChronicle = if (months == null) null else ({ dropStatistics(); chronicleOpen = true }), editing = context.costs.draft != null, chartTap = chartTap,
                modifier = Modifier.zIndex(1f),
            )
        }

        // Back from the plot editor the chrome fades in; it never pops into place.
        val chromeIn = remember { Animatable(if (motion.reduced) 1f else 0f) }
        LaunchedEffect(Unit) { chromeIn.animateTo(1f, motion.enter()) }
        val shelfWanted = chronicle == null && !elementOpen && !climateShown && !houseEditing && photosShown !is PhotoPlaceShown.Through
        val pillIn = animateFloatAsState(if (houseEditing) 0f else 1f, if (houseEditing) motion.exit() else motion.enter(), label = "pillIn")
        val shelfIn = animateFloatAsState(if (shelfWanted) 1f else 0f, if (shelfWanted) motion.enter() else motion.quickExit(), label = "shelfIn")
        val shelfOut by remember { derivedStateOf { shelfIn.value <= 0f } }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .underStatistics(statisticsLink)
                .windowInsetsPadding(chromeInsets)
                .padding(Space.m)
                .then(if (statistics != null) Modifier.clearAndSetSemantics { }.blockInput() else Modifier)
                // Under the open house list the chrome is not there for TalkBack either: the list is modal.
                .then(if (switcherAsked) Modifier.clearAndSetSemantics { } else Modifier),
        ) {
            val density = LocalDensity.current
            val gap = with(density) { Space.s.toPx() }
            val containerW = constraints.maxWidth.toFloat()
            val containerH = constraints.maxHeight.toFloat()
            val tileH = with(density) { Sizes.tile.toPx() }
            val headerBottom = with(density) { Sizes.touch.toPx() }

            // The dock, by arithmetic (DockLayout): a row of two fixed shares, as wide as the window allows (a readable
            // column on a wide window, at the start on a phone on its side), and where each panel stands open. Its only
            // inputs are the window's, so nothing a tile or a panel does can move anything else.
            val dock = DockLayout.of(
                containerW = containerW,
                containerH = containerH,
                sidePanel = sidePanel,
                gap = gap,
                tileH = tileH,
                headerBottom = headerBottom,
                dockMaxW = with(density) { (if (sidePanel) DOCK_SIDE_WIDTH else PANEL_MAX_WIDTH).toPx() },
            )
            val dockLeft = dock.left
            val dockW = dock.width
            val keyboard = (WindowInsets.ime.getBottom(density) - chromeInsets.getBottom(density) - with(density) { Space.m.toPx() }).coerceAtLeast(0f)
            // Nothing stands at this point of the build: say so where the house would be.
            val empty = view?.frame?.visible?.isEmpty() == true && model.viewer.build == null
            AnimatedVisibility(
                visible = empty && !stages && chronicle == null,
                enter = fadeIn(motion.enter()),
                exit = fadeOut(motion.exit()),
                modifier = Modifier.align(Alignment.Center).padding(horizontal = Space.xl),
            ) {
                GlassSurface(shape = RoundedCornerShape(Radius.tile)) {
                    Text(
                        stringResource(if (view?.frame?.isPreview == true) R.string.model_nothing_stands_preview else R.string.model_nothing_stands_now),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.Ink,
                        modifier = Modifier.padding(horizontal = Space.l, vertical = Space.m),
                    )
                }
            }

            // The header: the house pill at the start (its foot is the top of the house's frame), and under it, only
            // when there is something to say, a status pill that floats over the model and never moves the camera;
            // "Dopasuj" and the menu in one capsule at the end.
            val buttons = Sizes.touch * 2 + Space.m
            val headerWidth = maxWidth
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = recede * chromeIn.value * pillIn.value
                        // Fade the layer's drawing, not an offscreen copy of it: no extra buffer per frame of a fade.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    // Another house is not chosen in the middle of building this one.
                    .then(if (houseEditing) Modifier.clearAndSetSemantics { }.blockInput() else Modifier),
                verticalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                val pillWidth = (headerWidth - buttons).coerceAtLeast(0.dp)
                Box(
                    Modifier
                        .widthIn(max = pillWidth)
                        .onSizeChanged { pillSize = it },
                ) { HousePill(scene, context) { switcherMorph.value } }
                Column(
                    Modifier.graphicsLayer {
                        alpha = 1f - switcherMorph.value.coerceIn(0f, 1f)
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    if (!(sidePanel && stop.open) && !sampled && chronicle == null) Box(Modifier.widthIn(max = pillWidth)) { StatusPill(context) }
                }
            }
            Column(
                Modifier.align(Alignment.TopEnd).graphicsLayer {
                    alpha = recede * chromeIn.value * (1f - switcherMorph.value.coerceIn(0f, 1f))
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                val showClimate = {
                    foldShelf()
                    model.clearSelection()
                    climateOpen = true
                }
                HeaderCapsule(model, onClimate = showClimate)
            }

            // Above the dock, only while every glass is home: the gesture hint at first, on the dock's own column.
            val dockLeftDp = with(density) { dockLeft.toDp() }
            val dockWidthDp = with(density) { dockW.toDp() }
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = dockLeftDp, bottom = shelfHeight + Space.s)
                    .width(dockWidthDp),
            ) {
                // It leaves quickly (90 ms): a glass about to grow must not share the foot of the screen with it.
                AnimatedVisibility(visible = hintShown && chronicle == null && !sampled && !houseEditing && !model.touchExploration && selected == null && !stop.open, enter = fadeIn(motion.enter()), exit = fadeOut(motion.quickExit())) {
                    if (model.stepsSeen) GestureHint() else FirstSteps(onDone = { model.stepsSeen = true; hintShown = false })
                }
            }

            if (shelfWanted || !shelfOut) {
                val height = (containerH - headerBottom - gap - keyboard).coerceAtLeast(tileH)
                HomeShelf(
                    total = statisticsBook?.total, readOnly = context.costs.readOnly,
                    card = context.costCard, progress = progress,
                    chosen = model.chosenLook, onLook = model::setPresentation, stop = stop, onStop = { stop = it },
                    modifier = Modifier.align(Alignment.BottomStart)
                        .padding(start = dockLeftDp, bottom = with(density) { keyboard.toDp() })
                        .width(dockWidthDp).heightIn(max = with(density) { height.toDp() })
                        .graphicsLayer {
                            alpha = recede * chromeIn.value * shelfIn.value * (1f - switcherMorph.value.coerceIn(0f, 1f))
                            translationY = 20.dp.toPx() * (1f - shelfIn.value)
                            // Not an offscreen copy clipped to the shelf: a part sliding below it stays whole.
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        }
                        .then(if (shelfWanted) Modifier else Modifier.clearAndSetSemantics { }.blockInput()),
                    statistics = statisticsLink,
                    onList = { foldShelf(); context.onOpenCostList() },
                    onAdd = { foldShelf(); context.onAddCost(null, null) },
                    ways = ShelfWayActions(
                        onStats = { foldShelf(); model.clearSelection(); focusStatistics(StatisticsFocus()) },
                        onChronicle = { foldShelf(); model.clearSelection(); chronicleOpen = true },
                    ),
                    chronicle = months != null,
                )
            }
            val storyIn = remember { androidx.compose.animation.core.MutableTransitionState(chronicle != null) }.apply { targetState = chronicle != null }
            // The last story told stays in the glass while it leaves.
            val told = remember { mutableStateOf(chronicle) }.apply { if (chronicle != null) value = chronicle }
            AnimatedVisibility(storyIn, Modifier.align(Alignment.BottomStart).padding(start = dockLeftDp).width(dockWidthDp),
                enter = motion.sheetEnter(), exit = motion.sheetExit()) {
                val story = told.value
                if (story != null && statisticsBook != null) ChroniclePanel(story, statisticsBook, progress, onClose = ::closeChronicle,
                    modifier = if (chronicle != null) Modifier else Modifier.clearAndSetSemantics { }.blockInput())
            }
        }

        if (sampled && !houseEditing && !switcherAsked) SampleStrip(
            onEnd = ::endSample,
            Modifier.align(Alignment.TopCenter).zIndex(2f).offset {
                // Under the logo, which stands a little lower than the row it is in.
                val under = if (statistics != null) 0f else with(windowDensity) { 66.dp.toPx() }
                androidx.compose.ui.unit.IntOffset(0, (chromeTop + margin + under).roundToInt())
            }.padding(horizontal = Space.m),
        )

        // One glass unfolds out of the logo's foot: its edges travel, the words are measured once at their final place.
        if (switcherOut && pillSize.width > 0) {
            val hostW = constraints.maxWidth.toFloat()
            val hostH = constraints.maxHeight.toFloat()
            val ime = WindowInsets.ime.getBottom(windowDensity)
            val inset = with(windowDensity) { Space.s.toPx() }
            val head = chromeTop + margin
            val available = hostH - maxOf(ime, chromeBottom) - inset
            val top = SwitcherLayout.anchor(head, pillSize.height + inset, available, windowDensity.density)
            val pill = Rect(chromeLeft + margin, top, chromeLeft + margin + pillSize.width, top + 1f)
            val frame = SwitcherLayout.frame(
                pill = pill,
                spaceRight = hostW - chromeRight - margin,
                spaceBottom = hostH - chromeBottom - margin,
                maxWidth = with(windowDensity) { SWITCHER_MAX_WIDTH.toPx() },
                maxHeight = with(windowDensity) { SWITCHER_MAX_HEIGHT.toPx() },
                footClear = 0f,
                gap = with(windowDensity) { Space.s.toPx() },
                keyboardTop = if (ime > chromeBottom) hostH - ime else null,
            )
            SwitcherShade(switcherMorph, switcherAsked, onBack = { if (sheet == Sheet.ADD) context.onOpenSheet(Sheet.MENU) else onCloseSheet() }) { tap ->
                if (tap.x in pill.left..pill.right && tap.y in head..(head + pillSize.height)) model.logoWave()
                onCloseSheet()
            }
            GlassSurface(
                modifier = Modifier
                    .padding(start = with(windowDensity) { frame.x.toDp() }, top = with(windowDensity) { frame.top.toDp() })
                    .graphicsLayer {
                        alpha = smoothstep(switcherMorph.value / SWITCHER_GLASS_IN)
                        // Fade the drawing: an offscreen copy would cut the depth under the glass at its edge.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .then(if (switcherAsked) Modifier else Modifier.clearAndSetSemantics { }.blockInput()),
                shape = RoundedCornerShape(28.dp), tint = Palette.GlassNight, depth = Depth.panel,
                bright = LocalSceneBright.current, reading = true,
            ) {
                HouseSwitcherPanel(
                    preview = model,
                    modifier = Modifier.layout { measurable, _ ->
                        val w = frame.width.roundToInt()
                        val words = measurable.measure(Constraints(minWidth = w, maxWidth = w, maxHeight = frame.maxHeight.roundToInt().coerceAtLeast(1)))
                        val foot = Rect(frame.x, frame.top, frame.x + pillSize.width, frame.top + SWITCHER_SEED.toPx())
                        val glass = morphRect(foot, frame, words.height.toFloat(), switcherMorph.value)
                        layout(glass.width.roundToInt(), glass.height.roundToInt()) {
                            words.placeWithLayer(0, 0) { alpha = panelAlpha(switcherMorph.value, hangs = true) }
                        }
                    },
                    compactHeader = frame.maxHeight < with(windowDensity) { 160.dp.toPx() },
                    analyzer = context.analyzer,
                    onPick = { context.onOpenHouse(it.key) },
                    onOpenSheet = context.onOpenSheet,
                    adding = context.adding,
                    page = sheet,
                    onClose = onCloseSheet,
                )
            }
        }

        if (housePhotos != null && photosShown == null && !houseEditing && statistics == null && sheet == null && !context.costsOverlay && !climateShown) PhotoPins(model, housePhotos)
        ElementPanelHost(
            model, scene, open = elementOpen,
            area = Rect(chromeLeft + margin, topInset + with(windowDensity) { Space.s.toPx() }, constraints.maxWidth - chromeRight - margin, constraints.maxHeight - chromeBottom - margin),
            windowW = constraints.maxWidth.toFloat(), windowH = constraints.maxHeight.toFloat(),
            wide = maxWidth >= SIDE_MIN_WIDTH, rest = rest,
            onInsets = { elementInsets = it },
            standing = { o ->
                val stage = progress.session?.stageOf(o.id)
                val recorded = view?.let { v ->
                    if (v.summary.unset) null else stage?.let { key -> v.stages.firstOrNull { it.stageKey == key } }
                }
                val visible = model.viewer.isVisible(scene, o.id)
                ElementStanding(stage, recorded?.status, recorded?.completion ?: 0.0, visible,
                    // Not drawn because the previewed stage comes before it (not because of a layer): say which stage.
                    notYetAt = view?.previewStop?.takeIf { !visible && model.viewer.construction?.contains(o.id) == false }?.let { stopNames(view.stages).getOrNull(it) })
            },
            costsOf = { room ->
                val level = room.levelId?.takeIf { statisticsBook != null && !context.costs.readOnly && choices.plan.region(room.id) != null }
                if (level == null) null else ({
                    foldShelf()
                    model.clearSelection()
                    focusStatistics(StatisticsFocus(level, room.id))
                })
            },
            onRename = { renamingRoom = it.id },
            addCost = { o ->
                if (!context.costsShown || context.costs.readOnly) null else ({ from ->
                    foldShelf()
                    model.clearSelection()
                    // A room's cost is the room's; a wall's or a roof's belongs to the stage it is built in.
                    val room = if (o.kind == "room") o.levelId?.let { StatisticsFocus(it, o.id).target(choices) } else null
                    context.onAddCost(CostPreset(room ?: com.buildplan.preview.costs.CostTarget.WholeHouse, stageKey = if (room != null) null else progress.session?.stageOf(o.id)?.key), from)
                })
            },
            care = { o -> if (context.costsShown && !context.costs.readOnly && !context.costs.sampled) ElementCare(care, careAbout(o), context.costs.book) },
        )
        if (housePhotos != null) PhotoHost(model, housePhotos, noticeInset = shelfHeight + Space.s)

        HouseEditor(model, scene, sidePanel, roomNames, onName = { renamingRoom = it }) { statisticsLink.glass?.height ?: 0f }

        // Showroom: the first touch anywhere only brings the chrome back (and stops the turn); it does not also
        // press a half-seen tile or grab the house. The next touch acts as usual.
        AnimatedVisibility(
            visible = climateShown,
            enter = motion.sheetEnter(), exit = motion.sheetExit(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().clickable(
                    interactionSource = null, indication = null,
                    onClickLabel = stringResource(R.string.climate_close),
                ) { climateOpen = false })
                ClimatePanel(model.climate, onClose = { climateOpen = false },
                    modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 520.dp)
                        .windowInsetsPadding(chromeInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(Space.m).heightIn(max = climateMax))
            }
        }
        if (model.showroom) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false).consume()
                            // Leaves the composition with this: the rest of the touch goes nowhere.
                            model.wake(System.currentTimeMillis())
                            do {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                        }
                    },
            )
        }
    }
}

/**
 * Bare logo, short name and chevron. The background belongs to the expanded switcher.
 * The kind is announced to accessibility services. A long press is a tap: there is no hidden mode behind the logo.
 */
@Composable
private fun HousePill(scene: ModelScene, context: Context, expansion: () -> Float) {
    val entry = context.model.scenes.firstOrNull { it.key == scene.key }
    val kind = when {
        entry == null -> null
        entry.showcase -> stringResource(R.string.house_showcase_kind)
        entry.isDevelopment -> stringResource(R.string.house_status_development)
        else -> stringResource(R.string.house_kind_from_link)
    }
    HousePillRow(
        scene,
        context,
        expansion,
        Modifier.touchLens().clearClick(label = stringResource(R.string.house_pill_open)) {
            context.model.logoWave()
            context.onOpenSheet(Sheet.MENU)
        }
            .semantics(mergeDescendants = true) { if (kind != null) stateDescription = kind },
    )
}

/** Keep the mark and the title on the same baseline as the panel opens. */
@Composable
private fun HousePillRow(scene: ModelScene, context: Context, expansion: () -> Float, modifier: Modifier) {
    val model = context.model
    val name = model.scenes.firstOrNull { it.key == scene.key }?.shortTitle ?: scene.title
    // The camera can put a dark roof under the title even at noon.
    val ink = androidx.compose.ui.graphics.Color.White
    val halo = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.9f)
    Row(
        modifier.padding(end = Space.s).heightIn(min = Sizes.touch),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AppLogo(Modifier.size(62.dp))
        Text(name, style = MaterialTheme.typography.titleMedium.copy(
            shadow = androidx.compose.ui.graphics.Shadow(halo, androidx.compose.ui.geometry.Offset(0f, 1.5f), blurRadius = 5f),
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        ), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Box(Modifier.graphicsLayer { rotationZ = 180f * expansion() }) {
            Icon(ShellIcons.chevronDown, null, tint = halo, modifier = Modifier.size(22.dp).graphicsLayer { translationY = 1.dp.toPx() })
            Icon(ShellIcons.chevronDown, null, tint = ink, modifier = Modifier.size(22.dp))
        }
    }
}

/** A small word in a mint outline: what the house is. Never a fill — it is a label, not a button. */
@Composable
private fun Badge(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = glassAccent(),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        // A filled mint wash, not an outline (round D): a small badge, not a second button.
        modifier = Modifier
            .clearAndSetSemantics { }
            .background(Palette.AccentWash, RoundedCornerShape(Radius.pill))
            .padding(horizontal = Space.s, vertical = 1.dp),
    )
}

/** What the rooms of the house in the editor are called, and whatever else the owner has named. */
@Composable
private fun editedNames(model: PreviewViewModel, scene: ModelScene, choices: com.buildplan.preview.costs.CostTargetChoices): Map<String, String> {
    val session = model.houseEdit?.session ?: return emptyMap()
    val rooms = (session.plan?.levels.orEmpty() + session.ghost?.levels.orEmpty() + session.delivered?.levels.orEmpty()).flatMap { l -> l.rooms.map { it.id } }.distinct()
    val out = LinkedHashMap(LocalOwnerNames.current)
    for (id in rooms) if (id !in out) {
        val region = choices.plan.region(id)
        val name = if (region != null && region.name != com.buildplan.preview.costs.RegionName.Unnamed) regionLabel(region, choices) else scene.objectById(id)?.let { elementTitle(it) }
        if (name != null) out[id] = name
    }
    return out
}

/**
 * "Dopasuj" and the menu as one quiet glass capsule at the top end (round D): two 48 dp targets and a faint
 * divider, one object instead of two heavy circles. "Dopasuj" is two-stage, like a map's location button: the
 * first tap fits the whole house at the current angle; once it is fitted, the next tap brings back the
 * whole-house perspective — so there is always a one-tap way home. Its name says which it will do.
 */
@Composable
private fun HeaderCapsule(model: PreviewViewModel, onClimate: (() -> Unit)?, modifier: Modifier = Modifier) {
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(Radius.pill), bright = LocalSceneBright.current, tint = Palette.GlassNight) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Over an open storey there is one home: the storey, whole.
            val above = model.houseEdit?.session?.flat == true
            val fitLabel = stringResource(if (above) R.string.costs_plan_fit else if (model.fittedHere) R.string.fit_home else R.string.tool_fit)
            Box(Modifier.size(Sizes.touch).clearClick { model.fitOrHome(System.currentTimeMillis()) }
                .semantics { contentDescription = fitLabel }, contentAlignment = Alignment.Center) {
                // Its two stages are seen, not only spoken: a frame fits, a house goes home (round D).
                androidx.compose.animation.Crossfade(targetState = model.fittedHere && !above, animationSpec = LocalMotionPolicy.current.enter(), label = "fitGlyph") { home ->
                    Icon(if (home) ShellIcons.house else ShellIcons.fit, contentDescription = null, tint = glassInk(), modifier = Modifier.size(Sizes.icon))
                }
            }
            Box(Modifier.width(1.dp).height(Sizes.touch - Space.xl).background(Palette.GlassRimHigh.copy(alpha = 0.5f)))
            MoreMenu(model, onClimate)
        }
    }
}

/** A menu row whose state is a word as well as a mark: a mint check when on, "wyłączone" when off. */
@Composable
internal fun ToggleItem(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    on: Boolean,
    note: String? = null,
    /** The state's words, in the label's gender ("Siatka" — "włączona"). */
    onWord: Int = R.string.menu_state_on,
    offWord: Int = R.string.menu_state_off,
    onToggle: () -> Unit,
) {
    val word = stringResource(if (on) onWord else offWord)
    // Chosen but held by the system: said in words under the label, and in the state TalkBack reads.
    val state = if (note != null) "$word, $note" else word
    DropdownMenuItem(
        text = {
            Column {
                Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (note != null) {
                    Text(note, style = MaterialTheme.typography.labelMedium, color = Palette.InkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics { })
                }
            }
        },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(Sizes.icon)) },
        trailingIcon = {
            if (on) {
                Icon(ShellIcons.check, contentDescription = null, modifier = Modifier.size(Sizes.icon))
            } else {
                Text(word, style = MaterialTheme.typography.labelMedium, color = Palette.InkMuted, modifier = Modifier.clearAndSetSemantics { })
            }
        },
        onClick = onToggle,
        colors = MenuDefaults.itemColors(textColor = Palette.Ink, leadingIconColor = Palette.Ink, trailingIconColor = Palette.Accent),
        modifier = Modifier
            .heightIn(min = Sizes.touch)
            .semantics {
                role = Role.Switch
                toggleableState = androidx.compose.ui.state.ToggleableState(on)
                stateDescription = state
            },
    )
}

private enum class MenuPage { HOME, LIGHTS, SOUNDS, DATA }

/** Scene controls. On compact screens the weather badge also lives here. */
@Composable
private fun MoreMenu(model: PreviewViewModel, onClimate: (() -> Unit)?) {
    var expanded by remember { mutableStateOf(false) }
    var lighting by remember { mutableStateOf(false) }
    var sounds by remember { mutableStateOf(false) }
    var data by remember { mutableStateOf(false) }
    var licences by rememberSaveable { mutableStateOf(false) }
    val kept: KeptViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val care: CareViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val doors = keptDoors(kept)
    KeptDialog(kept)
    if (licences) LicencesDialog { licences = false }
    var restoring by remember { mutableStateOf(false) }
    if (restoring) RestoreHouseDialog(onRestore = { restoring = false; model.houseEdit?.session?.reset() }, onDismiss = { restoring = false })
    SideEffect { model.menuOpen = expanded }
    // A menu that leaves the screen while open (the chrome recomposed away) must not hold the turntable for good.
    DisposableEffect(model) { onDispose { model.menuOpen = false } }
    Box {
        val more = stringResource(R.string.header_more)
        Box(Modifier.size(Sizes.touch).clearClick { lighting = false; sounds = false; data = false; expanded = true }
            .semantics { contentDescription = more }, contentAlignment = Alignment.Center) {
            Icon(ShellIcons.more, contentDescription = null, tint = glassInk(), modifier = Modifier.size(Sizes.icon))
        }
        DropdownMenu(modifier = Modifier.touchLens(),
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = Palette.GlassOpaque,
            shape = RoundedCornerShape(Radius.tile),
            border = androidx.compose.foundation.BorderStroke(1.dp, Palette.GlassRimHigh),
            shadowElevation = Depth.panel,
        ) {
            val colors = MenuDefaults.itemColors(textColor = Palette.Ink, leadingIconColor = Palette.Ink, trailingIconColor = Palette.InkMuted)
            val groups = model.lightGroups
            val motion = LocalMotionPolicy.current
            AnimatedContent(if (sounds) MenuPage.SOUNDS else if (data) MenuPage.DATA else if (lighting && groups.isNotEmpty()) MenuPage.LIGHTS else MenuPage.HOME,
                transitionSpec = { pageChange(motion, if (targetState != MenuPage.HOME) 1 else -1) }, label = "menuPage") { page -> Column {
            val lights = page == MenuPage.LIGHTS
            if (page == MenuPage.SOUNDS) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.sound_title), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) },
                    leadingIcon = { Icon(ShellIcons.back, null) },
                    colors = colors,
                    onClick = { sounds = false },
                )
                SoundRows(model.senses)
            } else if (page == MenuPage.DATA) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.data_title), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) },
                    leadingIcon = { Icon(ShellIcons.back, null) },
                    colors = colors,
                    onClick = { data = false },
                )
                DataRows(colors, onSteps = { expanded = false; model.stepsSeen = false }, onWrite = { expanded = false; doors.write() }, onRead = { expanded = false; doors.read() }, onLicences = { expanded = false; licences = true })
            } else {
            if (lights) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lighting_title), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) },
                    leadingIcon = { Icon(ShellIcons.back, null) },
                    colors = colors,
                    onClick = { lighting = false },
                )
                LightColours(model)
                val anyOn = groups.any { it !in model.lightsOff }
                DropdownMenuItem(
                    text = { Text(stringResource(if (anyOn) R.string.lighting_off else R.string.lighting_on), color = Palette.Accent) },
                    leadingIcon = { Icon(ShellIcons.lamp, null) },
                    colors = colors,
                    onClick = { model.switchLights(if (anyOn) groups.toSet() else emptySet()) },
                )
                for (key in groups) {
                    val label = when (key) {
                        Circuit.FRONT_GABLE -> R.string.light_front_gable
                        Circuit.REAR_GABLE -> R.string.light_rear_gable
                        Circuit.FRONT_BALCONY -> R.string.light_front_balcony
                        Circuit.REAR_BALCONY -> R.string.light_rear_balcony
                        Circuit.ENTRY -> R.string.light_entry
                        Circuit.GARAGE -> R.string.light_garage
                        Circuit.PATH -> R.string.light_path
                        Circuit.TREES -> R.string.light_trees
                        Circuit.FENCE -> R.string.light_fence
                    }
                    ToggleItem(stringResource(label), ShellIcons.lamp, key !in model.lightsOff) { model.toggleLight(key) }
                }
                Text(stringResource(R.string.lighting_hint), color = Palette.InkMutedOnGlass,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.widthIn(max = 280.dp).padding(16.dp))
            } else {
            val edit = model.houseEdit
            if (edit == null) DropdownMenuItem(
                text = { Text(stringResource(R.string.house_edit_menu), style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = { Icon(EditIcons.pencil, null, modifier = Modifier.size(Sizes.icon)) },
                colors = colors,
                onClick = { expanded = false; model.beginHouseEdit() },
                modifier = Modifier.heightIn(min = Sizes.touch),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.s).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                for (choice in HouseView.entries) {
                    val selected = !model.viewer.isIsolating && model.viewer.visibility == choice.mode
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .background(if (selected) Palette.AccentWash else Color.Transparent)
                        .selectable(selected, role = Role.RadioButton) {
                            model.setVisibility(choice.mode)
                            expanded = false
                        }.heightIn(min = 70.dp).padding(vertical = Space.s),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterVertically)) {
                        val ink = if (selected) Palette.Accent else Palette.Ink
                        Icon(choice.mode.mark(), null, tint = ink, modifier = Modifier.size(Sizes.icon))
                        Text(stringResource(choice.label), style = MaterialTheme.typography.labelMedium, color = ink)
                    }
                }
            }
            // While the house is edited the menu is short: what of it is seen, and the way back to the house as it came.
            if (edit != null) {
                val session = edit.session
                ToggleItem(stringResource(R.string.house_edit_magnet), EditIcons.magnet, session.magnet, note = stringResource(R.string.house_edit_magnet_note), onWord = R.string.house_edit_state_on, offWord = R.string.house_edit_state_off) { session.attract(!session.magnet) }
                // Only where the thing has a slope of its own are there two ways to go.
                if (session.sloped && !session.flat) ToggleItem(stringResource(R.string.house_edit_gizmo_along), EditIcons.gizmoLocal, session.local, onWord = R.string.house_edit_state_on, offWord = R.string.house_edit_state_off) { session.turnGizmo(!session.local) }
                val made = session.state?.editCount ?: 0
                DropdownMenuItem(
                    text = { Text(if (made > 0) stringResource(R.string.house_changes_count, made) else stringResource(R.string.house_changes_short), style = MaterialTheme.typography.bodyLarge) },
                    leadingIcon = { Icon(EditIcons.pencil, null, modifier = Modifier.size(Sizes.icon)) },
                    colors = colors,
                    onClick = { expanded = false; session.tell() },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.house_edit_restore), style = MaterialTheme.typography.bodyLarge) },
                    leadingIcon = { Icon(EditIcons.restore, null, modifier = Modifier.size(Sizes.icon)) },
                    colors = colors,
                    enabled = (edit.session.state?.editCount ?: 0) > 0,
                    onClick = { expanded = false; restoring = true },
                )
            } else {
            if (model.viewer.presentation == PresentationMode.CINEMATIC && onClimate != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.climate_title), style = MaterialTheme.typography.bodyLarge) },
                    leadingIcon = { Icon(ShellIcons.view, null) },
                    colors = colors,
                    onClick = { expanded = false; onClimate() },
                )
            }
            // The cinematic light's cost: all of it, or the lighter one for a weaker phone.
            if (model.viewer.presentation == PresentationMode.CINEMATIC) {
                val full = model.viewer.effects == EffectsQuality.FULL
                ToggleItem(stringResource(R.string.menu_effects), ShellIcons.look, full, onWord = R.string.menu_effects_full, offWord = R.string.menu_effects_light) {
                    model.setEffects(if (full) EffectsQuality.LIGHT else EffectsQuality.FULL)
                }
            }
            if (groups.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.lighting_title), style = MaterialTheme.typography.bodyLarge) },
                    leadingIcon = { Icon(ShellIcons.lamp, null) },
                    trailingIcon = { Icon(ShellIcons.chevronRight, null, modifier = Modifier.size(Sizes.iconSmall)) },
                    colors = colors,
                    onClick = { lighting = true },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.sound_title), style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = { Icon(ShellIcons.sound, null, modifier = Modifier.size(Sizes.icon)) },
                trailingIcon = {
                    if (model.senses.sound.choice.on) Icon(ShellIcons.chevronRight, null, modifier = Modifier.size(Sizes.iconSmall))
                    else Text(stringResource(R.string.menu_state_off), style = MaterialTheme.typography.labelMedium, color = Palette.InkMuted)
                },
                colors = colors,
                onClick = { sounds = true },
            )
            PhotoMenuItems({ expanded = false }) { label, on, note, change -> ToggleItem(label, CostIcons.camera, on, note = note, onToggle = change) }
            // v3.56.0: everything the house does by itself (the entrance, the sway, the sun, an element opening)
            ToggleItem(
                label = stringResource(R.string.menu_alive),
                icon = ShellIcons.play,
                on = model.aliveOn,
                note = if (model.aliveOn && model.reducedMotion) stringResource(R.string.menu_turntable_held_motion) else null,
            ) { model.setAlive(!model.aliveOn) }
            // v3.60.0: the building of the house once more, on request
            DropdownMenuItem(
                text = {
                    Column {
                        Text(stringResource(R.string.menu_replay_build), style = MaterialTheme.typography.bodyLarge)
                        val note = if (!model.canReplayEntrance) R.string.menu_turntable_held_motion else null
                        note?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                },
                leadingIcon = { Icon(ShellIcons.play, contentDescription = null, modifier = Modifier.size(Sizes.icon)) },
                enabled = model.canReplayEntrance,
                onClick = {
                    expanded = false
                    model.replayEntrance(System.currentTimeMillis())
                },
                colors = colors,
                modifier = Modifier.heightIn(min = Sizes.touch),
            )
            ToggleItem(
                label = stringResource(R.string.menu_turntable),
                icon = ShellIcons.turn,
                on = model.turntableOn,
                note = model.turntableHeldBy?.let { stringResource(turntableMessage(it)) },
            ) { model.setTurntable(!model.turntableOn) }
            ToggleItem(stringResource(R.string.menu_grid), ShellIcons.grid, model.viewer.grid, onWord = R.string.menu_grid_on, offWord = R.string.menu_grid_off) { model.setGrid(!model.viewer.grid) }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.care_title), style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = { Icon(CostIcons.calendar, null, modifier = Modifier.size(Sizes.icon)) },
                colors = colors,
                onClick = { expanded = false; care.open() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.data_title), style = MaterialTheme.typography.bodyLarge) },
                leadingIcon = { Icon(ShellIcons.page, null, modifier = Modifier.size(Sizes.icon)) },
                trailingIcon = { Icon(ShellIcons.chevronRight, null, modifier = Modifier.size(Sizes.iconSmall)) },
                colors = colors,
                onClick = { data = true },
            )
            }
            } } } }
        }
    }
}

/**
 * The shades that keep the chrome readable over a pale model and give the
 * ground a quiet depth: a soft vignette at the corners, a shade under the
 * status bar, and one over the navigation bar wherever it stands. Drawn by
 * the window over the 3D.
 */
@Composable
private fun ModelShades(vignette: Boolean) {
    if (vignette) Box(
        Modifier
            .fillMaxSize()
            .drawWithCache {
                val vignette = Brush.radialGradient(
                    0.5f to Color.Transparent,
                    1f to Palette.Scrim.copy(alpha = VIGNETTE_ALPHA),
                    center = size.center,
                    radius = size.maxDimension * 0.72f,
                )
                onDrawBehind { drawRect(vignette) }
            },
    )
    Box(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .background(Brush.verticalGradient(listOf(Palette.Scrim.copy(alpha = 0.45f), Color.Transparent))),
    )
    val nav = WindowInsets.navigationBars.asPaddingValues()
    val navBottom = nav.calculateBottomPadding()
    val navEnd = nav.calculateEndPadding(LocalLayoutDirection.current)
    val navStart = nav.calculateStartPadding(LocalLayoutDirection.current)
    Box(Modifier.fillMaxSize()) {
        if (navBottom > 0.dp) {
            val height = navBottom + SCRIM_FADE
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(height)
                    .background(Brush.verticalGradient(0f to Color.Transparent, SCRIM_FADE / height to NavScrim, 1f to NavScrim)),
            )
        }
        if (navEnd > 0.dp) {
            val width = navEnd + SCRIM_FADE
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(width)
                    .background(Brush.horizontalGradient(0f to Color.Transparent, SCRIM_FADE / width to NavScrim, 1f to NavScrim)),
            )
        }
        if (navStart > 0.dp) {
            val width = navStart + SCRIM_FADE
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(width)
                    .background(Brush.horizontalGradient(0f to NavScrim, navStart / width to NavScrim, 1f to Color.Transparent)),
            )
        }
    }
}

/**
 * One pill under the house pill, only when the house has something to say:
 * a new house ready (with the one action that opens it), a link analysis
 * running or failed (the way to the task), a model kept with limitations or
 * a partial preview (the way to the source sheet), a scene from the developer
 * gallery (the way back to the showcase). Said as a word and a mark.
 */
@Composable
private fun StatusPill(context: Context) {
    val ready = context.readyKey?.let { key -> context.model.scenes.firstOrNull { it.key == key } }
    val analyzer = context.analyzer
    val scene = context.model.scene
    val entry = scene?.let { s -> context.model.scenes.firstOrNull { it.key == s.key } }
    val download = scene?.let { s -> analyzer.downloads.firstOrNull { it.key == s.key } }
    // N7-P1: a partial 3D preview says so for as long as it is open; it is not a notice to be dismissed
    val partial = download?.isPartialPreview == true
    val limited = download != null && (download.unresolvedCount > 0 || download.warningsCount > 0) && scene.key !in context.limitedSeen
    val development = entry?.isDevelopment == true
    val showcase = context.model.showcase
    val running = analyzer.isRunning
    val failed = analyzer.state is AnalysisState.Failed
    val kind = when {
        ready != null -> Status.READY
        failed -> Status.FAILED
        running -> Status.RUNNING
        partial -> Status.PARTIAL
        limited -> Status.LIMITED
        development -> Status.DEVELOPMENT
        else -> return
    }
    // A new status is news: it brings the chrome back from the showroom's whisper, where it would be missed.
    LaunchedEffect(kind) { context.model.wake(System.currentTimeMillis()) }
    // TalkBack says where the tap leads, not only what the pill says (UI-CRITIQUE).
    val tapLabel = stringResource(
        when (kind) {
            Status.READY -> R.string.status_tap_open_house
            Status.FAILED, Status.RUNNING -> R.string.status_tap_analysis
            Status.DEVELOPMENT -> if (showcase != null) R.string.status_tap_open_house else R.string.status_tap_analysis
            Status.LIMITED, Status.PARTIAL -> R.string.status_tap_missing
        },
    )
    GlassSurface(shape = RoundedCornerShape(Radius.tile)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s),
            modifier = Modifier
                .heightIn(min = Sizes.touch)
                .clickable(role = Role.Button, onClickLabel = tapLabel) {
                    when (kind) {
                        Status.READY -> context.onOpenHouse(checkNotNull(ready).key)
                        Status.FAILED, Status.RUNNING -> context.onOpenSheet(Sheet.ADD)
                        Status.DEVELOPMENT -> showcase?.let { context.onOpenHouse(it.key) } ?: context.onOpenSheet(Sheet.ADD)
                        Status.LIMITED -> {
                            scene?.let { context.onLimitedSeen(it.key) }
                            context.onOpenSheet(Sheet.SOURCE)
                        }
                        Status.PARTIAL -> context.onOpenSheet(Sheet.SOURCE)
                    }
                }
                .padding(start = Space.m, end = Space.s, top = Space.xs, bottom = Space.xs),
        ) {
            val (icon, tint) = when (kind) {
                Status.READY -> ShellIcons.check to Palette.Accent
                Status.FAILED -> ShellIcons.caution to Palette.Error
                Status.RUNNING -> ShellIcons.link to Palette.InkMuted
                Status.LIMITED -> ShellIcons.caution to Palette.InkMuted
                Status.PARTIAL -> ShellIcons.caution to Palette.Ink
                Status.DEVELOPMENT -> (if (showcase != null) ShellIcons.house else ShellIcons.link) to Palette.InkMuted
            }
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(Sizes.iconSmall))
            Text(
                when (kind) {
                    Status.READY -> stringResource(R.string.workspace_new_house_ready, checkNotNull(ready).title)
                    // No second figure beside the progress: the analyzer's own percentage waits on the task.
                    Status.RUNNING -> stringResource(R.string.house_analysis_running_short)
                    Status.FAILED -> stringResource(R.string.house_analysis_failed_short)
                    Status.LIMITED -> stringResource(R.string.house_status_limited_short)
                    Status.PARTIAL -> stringResource(R.string.house_status_partial_short)
                    Status.DEVELOPMENT -> showcase?.let { stringResource(R.string.gallery_back_showcase, it.title) } ?: stringResource(R.string.house_status_development_add)
                },
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (kind == Status.READY) {
                Text(stringResource(R.string.workspace_open_new_house), style = MaterialTheme.typography.labelLarge, color = Palette.Ink)
            } else {
                Icon(ShellIcons.chevronRight, contentDescription = null, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall))
            }
        }
    }
}

/** What the status pill can say, one at a time, by priority. */
private enum class Status { READY, FAILED, RUNNING, PARTIAL, LIMITED, DEVELOPMENT }

/** The analyzer's own progress, 0..100, for the running line. */
internal fun analysisPercent(analyzer: AnalyzerViewModel): Int {
    val fraction = when (val state = analyzer.state) {
        is AnalysisState.Polling -> state.status?.progress ?: 0.0
        is AnalysisState.Finishing -> state.status.progress
        else -> 0.0
    }
    return (fraction.coerceIn(0.0, 1.0) * 100).roundToInt()
}

/**
 * v3.56.0: the owner names a room. The field starts with the name already given (empty when none): a suggestion is a
 * chip to tap, never a filled field. An empty name takes the owner's name back; the model's room is untouched.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun RoomNameDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    val suggestions = androidx.compose.ui.res.stringArrayResource(R.array.room_name_suggestions)
    LensControls {
        androidx.compose.material3.AlertDialog(
            modifier = Modifier.touchLens(),
            onDismissRequest = onDismiss,
            containerColor = Palette.Sheet,
            title = { Text(stringResource(R.string.room_rename_title), color = Palette.Ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                    androidx.compose.material3.OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(RoomNames.MAX) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.room_rename_label)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                        for (word in suggestions) {
                            TextButton(onClick = { text = word }, modifier = Modifier.heightIn(min = Sizes.touch)) { Text(word, color = Palette.Accent) }
                        }
                    }
                    Text(stringResource(R.string.room_rename_note), style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted)
                }
            },
            confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.room_rename_save), color = Palette.Accent) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.room_rename_cancel), color = Palette.Ink) } },
        )
    }
}

/** The one question the house editor asks in a window of its own: all of the owner's changes go at once. */
@Composable
private fun RestoreHouseDialog(onRestore: () -> Unit, onDismiss: () -> Unit) {
    LensControls {
        androidx.compose.material3.AlertDialog(
            modifier = Modifier.touchLens(), onDismissRequest = onDismiss, containerColor = Palette.Sheet,
            title = { Text(stringResource(R.string.house_edit_restore_title), color = Palette.Ink) },
            text = { Text(stringResource(R.string.house_edit_restore_text), color = Palette.InkMuted) },
            confirmButton = { TextButton(onClick = onRestore) { Text(stringResource(R.string.house_edit_restore_yes), color = Palette.Accent) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.house_edit_cancel), color = Palette.Ink) } },
        )
    }
}

/** How to move the house, said once where the eye is; it leaves at the first gesture. */
@Composable
private fun GestureHint(modifier: Modifier = Modifier) {
    GlassSurface(modifier = modifier, shape = RoundedCornerShape(Radius.tile)) {
        Text(
            stringResource(R.string.viewport_hint),
            style = MaterialTheme.typography.bodySmall,
            color = Palette.Ink,
            modifier = Modifier.padding(horizontal = Space.m, vertical = Space.s),
        )
    }
}

@Composable
private fun WorkspaceMessage(title: String, failed: ScreenState.Failed?, context: Context) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.padding(Space.xs), verticalAlignment = Alignment.CenterVertically) {
            val menuLabel = stringResource(R.string.workspace_menu)
            IconButton(onClick = { context.onOpenSheet(Sheet.MENU) }, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = menuLabel }) {
                Icon(ShellIcons.houses, contentDescription = null, tint = Palette.Ink)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(Modifier.padding(Space.xxl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s)) {
                if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.Ink)
                if (failed != null) LoadProblem(failed.problem, failed.message)
            }
        }
    }
}


/** How far the header and the resting tiles fade while the model is turned: present, not in the way. */
private const val RECEDED_ALPHA = 0.18f

/** Showroom: the chrome fades slowly to a whisper, still there for the finger that wants it. */
private const val SHOWROOM_ALPHA = 0.2f
private const val SHOWROOM_FADE_MS = 1_400

/** How long the gesture hint stays when nobody touches the model. */
private const val HINT_MS = 6_000L

/** How far a navigation-bar shade fades in before the bar; and its density there. */
private val SCRIM_FADE = 24.dp
private val NavScrim = Palette.Scrim.copy(alpha = 0.6f)

/** How dark the vignette is in the corners: a quiet depth, never a frame. */
private const val VIGNETTE_ALPHA = 0.4f

/** The room the closed-up climate panel takes at the foot: the dial, the slider and the margins. */
private val CLIMATE_FRAME = 316.dp

/** The strip of glass at the logo's foot the list unfolds from, and how early in the morph that glass is solid. */
private val SWITCHER_SEED = 24.dp
private const val SWITCHER_GLASS_IN = 0.3f

/** The cost menu's width when the "+" has grown into it. */
private val COST_MENU_WIDTH = 320.dp

/** Below this height (a phone on its side) the panels stand beside the dock. */
private val COMPACT_HEIGHT = 480.dp

/** The side arrangement needs at least this much width for the dock, the panel and the house. */
private val SIDE_MIN_WIDTH = 600.dp

/** The layers tile's share of the dock's row; "Etapy" takes the rest. Fixed: no label can move a tile. */

/** The dock's width on a phone on its side: a readable column at the start, not the whole short screen. */
private val DOCK_SIDE_WIDTH = 440.dp

/** From this panel width the four layer cards stand side by side with their names beside the marks. */
private val WIDE_CARDS = 560.dp

private fun turntableMessage(reason: TurntableHold) = when (reason) {
    TurntableHold.ANIMATIONS_OFF -> R.string.menu_turntable_held_motion
    TurntableHold.TALKBACK -> R.string.menu_turntable_held_talkback
    TurntableHold.POWER_SAVE -> R.string.menu_turntable_held_power
    TurntableHold.THERMAL -> R.string.menu_turntable_held_thermal
    TurntableHold.PARALLEL_VIEW -> R.string.menu_turntable_held_parallel
    TurntableHold.CLOSE_UP -> R.string.menu_turntable_held_close_up
}


/** Controls stay in their layout while fading out, but no longer accept a tap through the animation. */
private fun Modifier.blockInput() = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            .changes.forEach { it.consume() }
    }
}
