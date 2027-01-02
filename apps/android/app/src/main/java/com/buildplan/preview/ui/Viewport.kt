package com.buildplan.preview.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import com.buildplan.preview.R
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.camera.CameraGestureAction
import com.buildplan.preview.camera.CameraGestureTracker
import com.buildplan.preview.camera.GestureSample
import com.buildplan.preview.camera.TouchPointer
import com.buildplan.preview.render.FilamentCanvas
import com.buildplan.preview.render.PickOutcome
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.ui.edit.editTouch

/**
 * The 3D viewport: a Filament render surface ([FilamentCanvas]) with the touch
 * model on top of it.
 *
 * The gesture loop is written out rather than assembled from the stock
 * detectors because the difference that matters — one finger orbits, two
 * fingers pan and pinch — is exactly the distinction the stock transform
 * detector throws away. The interpretation itself lives in
 * [CameraGestureTracker], a pure state machine, so that its rules can be unit
 * tested, the rebase when a finger lands or lifts above all. This composable
 * only turns pointer events into samples and hands each resulting action to
 * the view model or the picker.
 */
@Composable
fun Viewport(
    scene: ModelScene,
    model: PreviewViewModel,
    modifier: Modifier = Modifier,
    modalChrome: Boolean = false,
    enablePlot: Boolean = false,
    /** A hold on an element of the house opens its panel. */
    enableHold: Boolean = false,
    /** Nothing of the house is seen (an opaque sheet stands over it): its own life waits. */
    coveredChrome: Boolean = false,
    /** While the statistics are open every tap is theirs: the pixel and what the picture has there. True: it chose something. */
    onStatisticsTap: ((Float, Float, PickOutcome) -> Boolean)? = null,
) {
    val context = LocalContext.current
    val surface = model.renderSurfaceKind
    val ahead = LocalCanvasAhead.current
    val canvas = remember(surface) { ahead?.take(surface) ?: FilamentCanvas(context, surface) }
    val modal by androidx.compose.runtime.rememberUpdatedState(modalChrome)
    val covered by androidx.compose.runtime.rememberUpdatedState(coveredChrome)
    val housePhotos by androidx.compose.runtime.rememberUpdatedState(LocalHousePhotos.current)
    val photosNow by androidx.compose.runtime.rememberUpdatedState(if (onStatisticsTap != null || model.gardenEditing) emptyList() else LocalHousePhotos.current?.photos?.laid.orEmpty())
    val fadeScope = androidx.compose.runtime.rememberCoroutineScope()
    val statisticsTap by androidx.compose.runtime.rememberUpdatedState(onStatisticsTap)
    val viewportDescription = stringResource(R.string.viewport_description)
    val a11yLabels = listOf(
        R.string.a11y_turn_left, R.string.a11y_turn_right, R.string.a11y_turn_up, R.string.a11y_turn_down,
        R.string.a11y_zoom_in, R.string.a11y_zoom_out, if (model.fittedHere) R.string.fit_home else R.string.tool_fit, R.string.element_close, R.string.a11y_element,
    ).map { stringResource(it) }
    val selectedNow = model.viewer.selectedObjectId != null
    val editLabel = androidx.compose.ui.res.stringResource(com.buildplan.preview.R.string.plot_title)
    val canEditPlot = enablePlot && model.garden != null
    val gardenLabel = stringResource(R.string.garden_edit)
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val editHouseLabel = stringResource(R.string.house_edit_menu)
    val pickLabel = stringResource(R.string.house_edit_pick_middle)
    val canEditHouse = enableHold && !model.houseEditing
    val holds by androidx.compose.runtime.rememberUpdatedState(enableHold)
    /** The element in the middle of the free picture, for whoever cannot aim a finger; the nearest one when it is empty there. */
    val middleElement = {
        val free = model.contentInsets
        val x = (free.left + model.viewportWidthPx - free.right) / 2f
        val y = (free.top + model.viewportHeightPx - free.bottom) / 2f
        canvas.pick(x.toInt(), y.toInt()) { outcome ->
            val picked = (outcome as? PickOutcome.Hit)?.objectId
            val id = model.heldElement(picked, x, y) ?: model.elementNear(x, y)?.let { model.heldElement(it, x, y) }
            if (holds && id != null) model.openElement(id, androidx.compose.ui.geometry.Offset(x, y), System.currentTimeMillis())
        }
    }
    val a11yActions = remember(a11yLabels, selectedNow, canEditPlot, editLabel, gardenLabel, enableHold, model.houseEditing, canvas) {
        fun now() = System.currentTimeMillis()
        listOfNotNull(
            CustomAccessibilityAction(a11yLabels[0]) { model.nudge(-A11Y_TURN_DEG, 0.0, 1.0, now()); true },
            CustomAccessibilityAction(a11yLabels[1]) { model.nudge(A11Y_TURN_DEG, 0.0, 1.0, now()); true },
            CustomAccessibilityAction(a11yLabels[2]) { model.nudge(0.0, A11Y_TILT_DEG, 1.0, now()); true },
            CustomAccessibilityAction(a11yLabels[3]) { model.nudge(0.0, -A11Y_TILT_DEG, 1.0, now()); true },
            CustomAccessibilityAction(a11yLabels[4]) { model.nudge(0.0, 0.0, 0.8, now()); true },
            CustomAccessibilityAction(a11yLabels[5]) { model.nudge(0.0, 0.0, 1.25, now()); true },
            CustomAccessibilityAction(a11yLabels[6]) { model.fitOrHome(now()); true },
            if (canEditPlot) CustomAccessibilityAction(editLabel) { model.beginPlot(); true } else null,
            if (canEditPlot) CustomAccessibilityAction(gardenLabel) { model.beginGarden() } else null,
            if (enableHold) CustomAccessibilityAction(a11yLabels[8]) { middleElement(); true } else null,
            if (canEditHouse) CustomAccessibilityAction(editHouseLabel) { model.beginHouseEdit() } else null,
            if (model.houseEditing) CustomAccessibilityAction(pickLabel) {
                val free = model.contentInsets
                statisticsTap?.let { tapStatistics(canvas, it, (free.left + model.viewportWidthPx - free.right) / 2f, (free.top + model.viewportHeightPx - free.bottom) / 2f) }
                true
            } else null,
            if (selectedNow) CustomAccessibilityAction(a11yLabels[7]) { model.clearSelection(); true } else null,
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current

    // The live canvas's counters, readable by a device test through the view
    // model; cleared again when this viewport leaves the composition.
    DisposableEffect(canvas) {
        model.renderDiagnostics = canvas.diagnostics
        onDispose { if (model.renderDiagnostics === canvas.diagnostics) model.renderDiagnostics = null }
    }

    val backdrop = LocalHouseBackdrop.current
    DisposableEffect(canvas, backdrop) {
        onDispose { if (android.os.Build.VERSION.SDK_INT >= 31) backdrop?.release() }
    }

    // Upload geometry once per model, never per frame. Keyed on the scene
    // itself, so opening a different building — or the same one again after a
    // reload — always re-uploads.
    LaunchedEffect(canvas, scene) {
        // An edited house has taken the place of the one before it in a frame of its own (`HouseSwap`): it is there.
        if (!canvas.modelRenderer.holds(scene)) canvas.modelRenderer.setModel(scene, model.preparedPresentation(scene))
        canvas.requestRender()
        // The house is on the GPU: its entrance can play now, not while it was still loading.
        model.uploaded(scene)
    }

    // The frame callback outlives the composition that installed it, so it may
    // only read state that is still live: the view model, which is the same
    // instance for the whole screen. The scene is deliberately NOT captured
    // here — the renderer applies viewer state to the model it uploaded, and a
    // callback holding on to the previously opened building would resolve
    // object ids against the wrong model.
    val fade = remember(canvas) { LookFade(fadeScope) }
    val frameClock = remember(canvas) { com.buildplan.preview.camera.FrameClock() }
    LaunchedEffect(canvas, model) {
        var lastAnimatedMs = 0L
        var lastSmokeMs = 0L
        var coveredFrames = 0
        var submittedPose = model.pose
        canvas.onFrameDrawn = { model.updateStatisticsPose(canvas.modelRenderer.drawnPose ?: submittedPose); fade.drawn() }
        canvas.onFrame = { frameTimeNanos ->
            // Every caller stamps a transition with System.currentTimeMillis():
            // the presets, reset, "frame this", the double tap and the gesture
            // start. The Choreographer's frame time runs on the System.nanoTime()
            // clock instead. Mixing the two froze a transition at its first
            // pose, and the next touch then snapped the camera to the end.
            val nowMs = System.currentTimeMillis()
            // The turn's step, though, is the time between two vsyncs: even steps, free of callback jitter.
            val frameMs = frameClock.step(frameTimeNanos)
            // The idle turntable moves the pose only while it turns; at rest it changes nothing, so nothing is drawn.
            model.glideStep(nowMs, frameMs)
            // v3.56.0: the house alive — its own clock, the idle sway, what is built so far at its entrance, the
            // objects coming into view, the wandering sun. Each changes a pose, a set or a transform; none uploads.
            val alive = model.aliveStep(nowMs, frameMs)
            model.gardenStep(frameMs)
            // v3.57.1: the entrance waits until the app has drawn enough frames on time; then it runs on the frame clock
            model.entranceWarm(canvas.diagnostics.framesRendered.get(), frameMs, nowMs)
            val turned = model.turntableStep(nowMs, frameMs) or model.swayStep(nowMs, frameMs)
            val save = modal || model.powerSave || model.thermalHold
            canvas.modelRenderer.lawnDetail = if (model.powerSave || model.thermalHold) 0.5 else 1.0
            canvas.preferEvenFrames(model.houseEditing)
            canvas.preferSlowFrames(model.slowFramesWanted(alive) && (save || model.reducedMotion || !canvas.modelRenderer.hasSmoke))
            // The next version of an edited house: a few milliseconds of it a frame, then all of it in place of this one.
            val swap = model.houseSwap
            if (swap == null) canvas.modelRenderer.forgetNext()
            else if (canvas.modelRenderer.prepareNext(swap.change, SWAP_BUDGET_NS) && model.swapDue(swap) && model.exchange(swap)) canvas.modelRenderer.exchange(model.paintFrom())
            val painting = canvas.modelRenderer.paintOn(minOf(frameMs, LONGEST_STEP_MS) * model.flowPace)
            val site = model.siteStep()
            val frameViewer = model.frameViewer(nowMs)
            canvas.modelRenderer.setLandscape(model.garden, model.tint)
            fade.before(frameViewer, canvas.view, allowed = !model.reducedMotion && !model.loaderCovering && !model.isEntering)
            val changed = canvas.modelRenderer.setState(frameViewer)
            val brightness = canvas.modelRenderer.setLampLevels(model.lampLevels)
            val state = canvas.modelRenderer.setLightSwitches(model.lightsOff) || brightness || changed
            // v3.59.0: which roofs carry a covering in the look shown — those are built piece by piece, not set down
            model.coveredRoofs = canvas.modelRenderer.coveredRoofIds()
            model.wavingDecks = canvas.modelRenderer.wavingDeckIds()
            model.waysLie = canvas.modelRenderer.waysLie
            val lifts: Map<String, com.buildplan.preview.presentation.Lift>
            val lifted = model.liftsAt(nowMs, frameViewer).let { lifts = it; canvas.modelRenderer.setLifts(it) } or
                canvas.modelRenderer.setLive(model.liveHouse(), model::liveAt)
            // v3.58.0: the pieces being laid — a deck's boards; v3.59.0: a roof's rafters, battens and tiles (as a wave)
            val assemblies = model.assembliesAt()
            val assembled = canvas.modelRenderer.setAssemblies(assemblies)
            val roofs = model.roofBuildsAt(nowMs)
            val building = canvas.modelRenderer.setRoofBuilds(roofs)
            // 1424: the walls, laid of single blocks
            val walls = model.wallsAt()
            val laying = canvas.modelRenderer.setWalls(walls)
            // 1425: the ring and the rooms' blocks of the statistics
            val counted = canvas.modelRenderer.setSpending(model.spendingForm?.invoke(nowMs))
            val ripple = model.roofRipple()
            val waved = canvas.modelRenderer.setRoofRipple(ripple, model.manualRoof, model.crests, model.waveTime) || building || laying || counted || assembled
            val hung = canvas.modelRenderer.setPhotos(photosNow, nowMs, model.reducedMotion)
            val decked = hung or canvas.modelRenderer.setDeckRipple(model.deckRipple(), model.waveTime) or canvas.modelRenderer.setWayRipples(model.wayRipples(), model.waveTime)
            // Sample ambient animation less often under an open pane, before updating Filament transforms.
            val ambientDue = state || !(modal || covered) || !covered && nowMs - lastAnimatedMs >= MODAL_ANIMATION_FRAME_MS
            val ambient = if (ambientDue) {
                lastAnimatedMs = nowMs
                val sun = alive && canvas.modelRenderer.setSunDrift(model.sunDriftDeg())
                val scenery = canvas.modelRenderer.setScenery(true, model.sceneryClockMs(), nowMs, model.reducedMotion, model.plotEditing, model.isWarming)
                // CINEMATIC: the smoke moves on frames drawn anyway. On its own clock it doubled the idle frames.
                val smokeDue = frameViewer.presentation != PresentationMode.CINEMATIC || state || sun || scenery ||
                    model.cameraMoving || nowMs - lastSmokeMs >= IDLE_FRAME_MS
                val smoke = smokeDue && canvas.modelRenderer.setSmoke(frameTimeNanos / 1_000_000L, save,
                    model.reducedMotion || !model.aliveOn, resting = model.houseResting && !model.gardenLives)
                if (smokeDue) lastSmokeMs = nowMs
                sun || scenery || smoke
            } else false
            val digging = canvas.modelRenderer.setSite(site, true, model.isWarming)
            // Wet and drying take their few seconds by the wall clock; the rings in the puddles keep to the house's own.
            val raining = canvas.modelRenderer.setRain(if (model.reducedMotion || !model.aliveOn) null else model.sceneryClockMs(), nowMs, model.reducedMotion || model.isWarming)
            // The plant in hand keeps up with the finger; only the wind waits for the ambient step.
            val planted = canvas.modelRenderer.setPlants(model.plants, model.gardenEditing, model.gardenSession?.chosen, model.gardenSession?.held,
                if (ambientDue) model.sceneryClockMs() else null, nowMs, model.reducedMotion)
            // While the plot is being drawn anew under a finger, or the house waits for its entrance, no snow is made for it.
            val snowing = canvas.modelRenderer.setSnow(nowMs, model.reducedMotion, waiting = model.isWarming || model.isEntering, clockMs = model.waveTime)
            val services = canvas.modelRenderer.setServiceLevel(model.updateExposedStorey())
            val openness = model.opennessAt(nowMs)
            val opened = canvas.modelRenderer.setOpenings(openness)
            val pose = model.poseAt(nowMs)
            // The birds, and what all of this sounds like (1418).
            val flown = model.senses.frame(model, canvas.modelRenderer, nowMs, modal || covered, pose, site, openness, lifts, assemblies, roofs, walls, ripple)
            val camera = canvas.modelRenderer.setCamera(model.camera, pose, model.contentInsets)
            submittedPose = pose
            // Behind the loading mark a few frames warm the shaders up; the rest wait until the house is seen.
            val preparing = model.isPreparing
            if (preparing) model.prepared(canvas.modelRenderer.warm(WARM_BUDGET_NS), nowMs)
            val warming = preparing || model.isWarming && (!model.loaderCovering || coveredFrames < COVERED_FRAMES)
            coveredFrames = if (!model.isWarming) 0 else if (model.loaderCovering) coveredFrames + 1 else coveredFrames
            when {
                state || (camera && !turned) || warming -> FilamentCanvas.SETTLE_FRAMES
                opened || model.openingsMoving(nowMs) || lifted || waved || decked || services || ambient || planted || digging || snowing || raining || flown || painting -> 1
                camera -> 1
                else -> 0
            }
        }
    }

    // The system's word on the idle turn (round D): TalkBack's touch exploration and battery saver hold it off.
    DisposableEffect(context, model) {
        val access = context.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        val power = context.getSystemService(android.os.PowerManager::class.java)
        model.touchExploration = access?.isTouchExplorationEnabled == true
        model.powerSave = power?.isPowerSaveMode == true
        val exploration = android.view.accessibility.AccessibilityManager.TouchExplorationStateChangeListener { on -> model.touchExploration = on }
        access?.addTouchExplorationStateChangeListener(exploration)
        val saver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, intent: android.content.Intent) {
                model.powerSave = power?.isPowerSaveMode == true
            }
        }
        val filter = android.content.IntentFilter(android.os.PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        androidx.core.content.ContextCompat.registerReceiver(context, saver, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        // A warm phone holds the turn too (Android 10+): the turn is a pleasure, never a load.
        val thermal = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q && power != null) {
            android.os.PowerManager.OnThermalStatusChangedListener { status ->
                model.thermalHold = status >= android.os.PowerManager.THERMAL_STATUS_MODERATE
                model.overheated = status >= android.os.PowerManager.THERMAL_STATUS_SEVERE
            }
                .also {
                    it.onThermalStatusChanged(power.currentThermalStatus)
                    power.addThermalStatusListener(it)
                }
        } else {
            null
        }
        onDispose {
            access?.removeTouchExplorationStateChangeListener(exploration)
            context.unregisterReceiver(saver)
            if (thermal != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) power?.removeThermalStatusListener(thermal)
        }
    }

    DisposableEffect(lifecycleOwner, canvas) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    frameClock.reset()
                    canvas.resume()
                    model.onResumed(System.currentTimeMillis())
                }
                Lifecycle.Event.ON_PAUSE -> canvas.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) canvas.resume()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            model.senses.leave()
            canvas.destroy()
        }
    }

    val hold = remember(canvas) { HoldTouch() }
    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged {
                model.onViewportSize(it.width, it.height)
            }
            .semantics {
                contentDescription = viewportDescription
                // Everything a finger does on the house, as actions TalkBack can offer (round D).
                customActions = a11yActions
            }
            .holdHouse(model, scene, enableHold || canEditPlot, canEditPlot) { at, ground ->
                val touch = hold.held()
                // The renderer has the last word on what is under the finger: a wall in front of the lawn is not the garden.
                canvas.pick(at.x.toInt(), at.y.toInt()) { outcome ->
                    val meaning = HoldMeaning.of(outcome, ground,
                        before = { id, fence -> scene.objectById(id)?.let { GardenPick.behind(model.camera.eye(model.pose), fence.at, listOf(it.bounds)) } == true },
                        pane = { model.heldElement(null, at.x, at.y) != null })
                    when (meaning) {
                        is HoldMeaning.Element -> if (holds) model.heldElement(meaning.pickedId, at.x, at.y)?.let { id ->
                            hold.take(touch)
                            model.openElement(id, at, System.currentTimeMillis())
                            canvas.view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                        }
                        HoldMeaning.Fence -> model.beginPlot()
                        is HoldMeaning.Lawn -> if (model.beginGarden(meaning.ground.plant?.seed)) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        HoldMeaning.Nothing -> Unit
                    }
                }
            }
            .gardenTouch(model, scene, haptics)
            .plotTouch(model, haptics)
            .editTouch(model, haptics) { at -> statisticsTap?.let { tapStatistics(canvas, it, at.x, at.y) } }
            .pointerInput(scene.key, model.plotEditing, model.gardenEditing) {
                // One tracker per pointer-input session: opening another model
                // restarts this block, so no half-finished gesture carries over.
                val tracker = CameraGestureTracker()
                // The touch that stops the idle turn is only that: it must not also select what it landed on.
                var stopper = false
                var anyDown = false
                // The hold which opened the garden is still on the glass: its lift is not a tap on the lawn.
                var left = model.gardenEditing || model.plotEditing
                // A touch cut off by a new house or a torn-down screen still ends: the house must not wait forever
                // for a finger that will never lift.
                try {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (left && event.changes.any { it.previousPressed }) continue
                            left = false
                            // A plant, a corner of the fence or a handle on the house has this touch: to the camera it never happened.
                            if ((model.gardenEditing || model.plotEditing || model.houseEditing) && event.changes.all { it.isConsumed }) {
                                tracker.onSample(GestureSample.Cancel)
                                if (anyDown) {
                                    anyDown = false
                                    model.onManipulating(false)
                                    model.onTouch(false, System.currentTimeMillis())
                                }
                                continue
                            }
                            val down = event.changes.any { it.pressed }
                            if (down && !anyDown) {
                                stopper = model.isTurning
                                hold.down()
                                model.onTouch(true, System.currentTimeMillis())
                            }
                            // The hold opened a panel: the rest of this touch turns nothing and taps nothing.
                            if (hold.taken) {
                                if (tracker.isTracking) {
                                    tracker.onSample(GestureSample.Cancel)
                                    model.onManipulating(false)
                                }
                                if (!down) {
                                    hold.up()
                                    stopper = false
                                    model.onTouch(false, System.currentTimeMillis())
                                }
                                anyDown = down
                                continue
                            }
                            val actions = tracker.onSample(event.toGestureSample(size.width, size.height, density))
                            // Consume exactly when the old hand-written loop did:
                            // once the touch is a camera move (a drag past the slop
                            // or a second finger), so nothing around the viewport
                            // claims it. A touch that may be a tap stays unconsumed.
                            if (tracker.isCameraGesture) {
                                event.changes.forEach { if (it.pressed) it.consume() }
                                model.onManipulating(true)
                            }
                            if (event.changes.none { it.pressed }) model.onManipulating(false)
                            for (action in actions) {
                                when (action) {
                                    CameraGestureAction.Began -> model.onGestureStart(System.currentTimeMillis())
                                    is CameraGestureAction.Orbit -> model.orbit(action.dYawDeg, action.dPitchDeg)
                                    // The view model pans in pixels of this same
                                    // viewport and divides by its height again.
                                    is CameraGestureAction.Pan -> model.pan(action.dxPx(size.height), action.dyPx(size.height))
                                    is CameraGestureAction.Zoom -> model.zoomAt(action.distanceFactor, action.x, action.y)
                                    // Both go through the same pick. The view model
                                    // decides "isolate and frame" when two picks
                                    // land on the same object within its window.
                                    is CameraGestureAction.Fling -> model.fling(action.yawDegPerS, action.pitchDegPerS)
                                    is CameraGestureAction.Tap -> {
                                        val inStats = statisticsTap
                                        when {
                                            stopper || !hold.taps -> tracker.forgetLastTap()
                                            // Beside the panel: it closes, and the tap has done its work.
                                            inStats == null && model.selected != null -> {
                                                tracker.forgetLastTap()
                                                model.clearSelection()
                                            }
                                            inStats != null -> tapStatistics(canvas, inStats, action.x, action.y)
                                            else -> pickAt(canvas, model, action.x, action.y, double = false) { id -> housePhotos?.photos?.open(id) }
                                        }
                                    }
                                    is CameraGestureAction.DoubleTap -> {
                                        val inStats = statisticsTap
                                        if (inStats != null) tapStatistics(canvas, inStats, action.x, action.y)
                                        else if (!stopper) pickAt(canvas, model, action.x, action.y, double = true) { id -> housePhotos?.photos?.open(id) }
                                    }
                                }
                            }
                            if (!down && anyDown) {
                                stopper = false
                                hold.up()
                                model.onTouch(false, System.currentTimeMillis())
                            }
                            anyDown = down
                        }
                    }
                } finally {
                    if (anyDown) {
                        model.onManipulating(false)
                        model.onTouch(false, System.currentTimeMillis())
                    }
                }
            },
    ) {
        val frame = Modifier.fillMaxSize()
        val viewModifier = if (android.os.Build.VERSION.SDK_INT >= 31 && backdrop != null) with(backdrop) { frame.recordViewport() } else frame
        androidx.compose.runtime.key(canvas) {
            Box(viewModifier) {
                AndroidView(factory = { canvas.view }, modifier = Modifier.fillMaxSize())
                fade.Picture()
            }
        }
    }
}

/** The statistics ask only what was touched: no element is selected, no door opens and no lamp is switched. */
private fun tapStatistics(canvas: FilamentCanvas, take: (Float, Float, PickOutcome) -> Boolean, x: Float, y: Float) {
    canvas.pick(x.toInt(), y.toInt()) { outcome ->
        if (take(x, y, outcome)) canvas.view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
    }
}

private fun pickAt(canvas: FilamentCanvas, model: PreviewViewModel, x: Float, y: Float, double: Boolean, onPhoto: (String) -> Unit) {
    model.senses.scare(androidx.compose.ui.geometry.Offset(x, y), com.buildplan.preview.camera.SceneProjection(model.camera, model.pose, model.viewportWidthPx, model.viewportHeightPx, model.contentInsets),
        44f * canvas.view.resources.displayMetrics.density)
    canvas.pick(x.toInt(), y.toInt()) { outcome ->
        when (outcome) {
            is PickOutcome.Gate -> {
                model.senses.gate(canvas.modelRenderer.openGate(outcome.entity))
                canvas.requestRender()
            }
            is PickOutcome.Photo -> onPhoto(outcome.photoId)
            is PickOutcome.Light -> {
                model.toggleLight(outcome.circuit)
                canvas.requestRender()
                canvas.view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            is PickOutcome.Hit -> {
                clearSnow(canvas, model, outcome.objectId, x, y)
                model.onTapAt(outcome.objectId, x, y, System.currentTimeMillis())
                // v3.56.0: the house is touched, and the hand feels it (the system's own setting decides whether it buzzes)
                canvas.view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
            }
            PickOutcome.Empty -> {
                if (clearSnow(canvas, model, null, x, y) or waveWay(canvas, model, x, y)) canvas.view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK)
                model.onTapAt(null, x, y, System.currentTimeMillis())
                // A double tap beside the house is "Dopasuj" (round D): the quickest way back when lost.
                if (double) model.fitOrHome(System.currentTimeMillis())
            }
            PickOutcome.Unchanged -> Unit
        }
    }
}

/** OWNER (1427): the drive and the path wave to a touch, as a terrace does. */
private fun waveWay(canvas: FilamentCanvas, model: PreviewViewModel, x: Float, y: Float): Boolean {
    val at = com.buildplan.preview.camera.SceneProjection(model.camera, model.pose, model.viewportWidthPx, model.viewportHeightPx, model.contentInsets)
        .onGround(x, y, model.garden?.scenery ?: return false) ?: return false
    if (!model.launchWay(at.x, at.z)) return false
    canvas.requestRender()
    return true
}

/** OWNER (1422): a touch on a terrace, the path or the drive under snow clears it. */
private fun clearSnow(canvas: FilamentCanvas, model: PreviewViewModel, id: String?, x: Float, y: Float): Boolean {
    if (model.isEntering) return false
    val at = if (id != null) null else com.buildplan.preview.camera.SceneProjection(model.camera, model.pose, model.viewportWidthPx, model.viewportHeightPx, model.contentInsets)
        .onGround(x, y, model.garden?.scenery ?: return false) ?: return false
    val renderer = canvas.modelRenderer
    val place = renderer.clearable(id, at?.x ?: 0.0, at?.z ?: 0.0) ?: return false
    if (!renderer.clear(place, model.waveTime, model.reducedMotion)) return false
    canvas.requestRender()
    return true
}

/**
 * Compose only translates here. Pointer ids, positions and pressed state go in
 * as they are, and the tracker does all the interpretation.
 */
private fun PointerEvent.toGestureSample(widthPx: Int, heightPx: Int, density: Float): GestureSample {
    if (isSystemCancel()) return GestureSample.Cancel
    return GestureSample.Frame(
        pointers = changes.map { TouchPointer(it.id.value, it.position.x, it.position.y, it.pressed) },
        timeMs = changes.firstOrNull()?.uptimeMillis ?: 0L,
        widthPx = widthPx,
        heightPx = heightPx,
        density = density,
    )
}

/**
 * Compose has no cancel event type. When the system cancels the touch stream,
 * it releases every pointer at once and marks those releases as already
 * consumed. A real lift of the last finger is a single release that nobody
 * consumed. Treating the cancel as a release would let it end in a tap and
 * select whatever was under the finger.
 */
private fun PointerEvent.isSystemCancel(): Boolean {
    if (changes.any { it.pressed }) return false
    val released = changes.filter { it.previousPressed }
    return released.isNotEmpty() && released.all { it.isConsumed }
}

/** TalkBack's turn and tilt steps on the 3D view. */
private const val A11Y_TURN_DEG = 45.0
private const val A11Y_TILT_DEG = 15.0

/** The house's own slow life in CINEMATIC: at most this often, about 30 frames a second. */
private const val IDLE_FRAME_MS = 33L

/** Frames drawn behind the opaque loading mark. */
private const val COVERED_FRAMES = 24
/** So much of a frame may go into making ready what the entrance will show. */
private const val WARM_BUDGET_NS = 5_000_000L

/** K1.9: the house's own animations under a modal pane draw at most this often (about 8 frames a second). */
private const val MODAL_ANIMATION_FRAME_MS = 120L

/** How long a frame may spend on putting the next version of an edited house on the GPU: half of one at 120 Hz. */
private const val SWAP_BUDGET_NS = 4_000_000L

/** Paint spreads no further than this in one frame, however long the frame before it took. */
private const val LONGEST_STEP_MS = 64L
