package com.buildplan.preview.ui.edit

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.buildplan.preview.camera.ContentFrame
import com.buildplan.preview.camera.SceneProjection
import com.buildplan.preview.camera.TapRay
import com.buildplan.preview.edit.HouseEditor
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.ui.onGround
import com.buildplan.preview.render.PickOutcome
import com.buildplan.preview.scene.SceneObject
import com.buildplan.preview.ui.PreviewViewModel
import kotlinx.coroutines.CoroutineScope

/** One visit to the house editor as the view model keeps it: what is in hand, and where its handles are drawn. */
internal class HouseEdit(editor: HouseEditor, scope: CoroutineScope, private val model: PreviewViewModel, target: String? = null) {
    /** The storey of the thing the visit begins with, or the lowest one: the camera can go there before the engine is up. */
    private val first: String? = model.scene?.let { s -> target?.let { s.objectById(EditPick.objectOf(it))?.levelId } ?: s.groundLevelId ?: s.levels.firstOrNull()?.id }
    /** What is taken off with the roof cannot be seen from above. */
    private val lifted: Boolean = target != null && first != null && model.scene?.let { EditPick.objectOf(target) in com.buildplan.preview.ui.StoreyCut.liftedOff(it, first) } == true
    val session = EditSession(editor, scope, source = { model.sourcePage }, hostsOf = { id -> model.scene?.let { EditPick.hosts(id, it) }.orEmpty() },
        magnet = model.editSnap, onMagnet = { model.editSnap = it }, local = model.editLocal, onLocal = { model.editLocal = it }, flat = model.editFlat && !lifted, onFlat = { model.editFlat = it },
        storey = first, standing = { model.scene }, cutOf = model::cutOf)
    val stage = HandleStage()

    /** The renderer has said what is under the finger: an element is taken in hand, or a place is chosen on it. */
    fun tap(x: Float, y: Float, outcome: PickOutcome, near: Float): Boolean {
        val scene = model.scene ?: return false
        val picked = when (outcome) {
            is PickOutcome.Hit -> outcome.objectId
            is PickOutcome.Light -> outcome.objectId
            is PickOutcome.Photo -> outcome.objectId
            else -> null
        }?.takeIf { it != com.buildplan.preview.presentation.AtticStory.STAIR_ID }
        val at = Offset(x, y)
        val ray = ray(x, y)
        val projection = model.statisticsProjection(model.viewportWidthPx, model.viewportHeightPx)
        val shown = model.viewer.visibleObjectIds(scene).mapNotNull { scene.objectById(it) }.filter { it.kind != com.buildplan.preview.presentation.AtticStory.STAIR }
        val ids = EditPick.candidates(at, picked, scene, shown, ray, { boxOf(it, projection) }, near) { o -> EditPick.beside(o, at, near, shown) { ray(it.x, it.y) } }
        val place = session.page as? EditPage.Place
        if (place != null) {
            // A wall is drawn from what is seen to what is seen: a wall under the finger, or the floor.
            val spots = if (place.what in EditSession.LONG) listOfNotNull(EditPick.footing(ray, scene, shown)).toMutableList()
                else ids.mapNotNull { id -> scene.objectById(id)?.let { o -> EditPick.point(o, ray)?.let { EditSpot(id, it) } } }.toMutableList()
            if (spots.isEmpty()) ground(projection, x, y)?.let { spots += EditSpot(null, it) }
            session.place(spots)
        } else {
            // A side of the house has no object of its own: the finger is on the wall that tells it.
            val spots = { id: String -> scene.objectById(EditPick.objectOf(id))?.let { EditPick.point(it, ray) } }
            session.touch(at, ids, near, part = ids.firstOrNull()?.let(spots), spots = spots)
        }
        return ids.isNotEmpty()
    }

    /** Where a thing lands for whoever cannot point: the middle of what is in hand, seen from here, or of the picture. */
    fun placeInMiddle() {
        val scene = model.scene ?: return
        // From above the middle of the storey will do: whatever wall is nearest to it.
        if (session.flat && session.chosen == null) session.plan?.levels?.firstOrNull { it.id == session.storey }?.let { l ->
            val b = l.bounds ?: return
            val at = Vec3((b.minX + b.maxX) / 2, l.elevation + 1.0, com.buildplan.preview.scene.ModelFrame.z((b.minZ + b.maxZ) / 2))
            return session.place(listOf(EditSpot(FlatPick.wall(l, at, Double.MAX_VALUE), at)))
        }
        val o = scene.objectById(session.chosen?.let(EditPick::objectOf))
        val projection = model.statisticsProjection(model.viewportWidthPx, model.viewportHeightPx)
        val spot = if (o != null) {
            val c = o.bounds.center
            val at = projection.project(c)?.let { ray(it.x, it.y) }?.let { EditPick.point(o, it) } ?: c
            EditSpot(o.id, at)
        } else {
            val free = model.statisticsInsets
            ground(projection, (free.left + model.viewportWidthPx - free.right) / 2f, (free.top + model.viewportHeightPx - free.bottom) * 0.62f)?.let { EditSpot(null, it) }
        }
        session.place(listOfNotNull(spot))
    }

    private fun ground(projection: SceneProjection, x: Float, y: Float): Vec3? =
        model.garden?.scenery?.let { projection.onGround(x, y, it) } ?: projection.onPlane(x, y, model.garden?.ground?.groundY ?: model.scene?.bounds?.min?.y ?: 0.0)

    private fun ray(x: Float, y: Float): TapRay.Ray = TapRay.through(model.camera, model.pose,
        ContentFrame.of(model.viewportWidthPx, model.viewportHeightPx, model.contentInsets), x.toDouble(), y.toDouble(), model.viewportWidthPx, model.viewportHeightPx)

    private fun boxOf(o: SceneObject, projection: SceneProjection): Rect? {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (c in o.bounds.corners()) projection.project(c, { return null }) { x, y -> l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); b = maxOf(b, y) }
        return Rect(l, t, r, b)
    }
}

/**
 * The hands on the house while it is edited. A touch that starts on a handle is the handle's: pulled, it changes the
 * house; lifted in place, it is a touch on what stands under it ([onTap]). Any other touch is left to the camera. Runs
 * before the camera's own gestures and consumes what it takes.
 */
internal fun Modifier.editTouch(model: PreviewViewModel, haptics: HapticFeedback, onTap: (Offset) -> Unit): Modifier {
    val edit = model.houseEdit ?: return this
    val session = edit.session
    return pointerInput(edit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.isConsumed) return@awaitEachGesture
            // A number on the house is typed when it is tapped, and carries its handle when it is pulled.
            val tag = edit.stage.tagAt(down.position, density)
            val key = if (tag != null) tag.handle else edit.stage.under(down.position, REACH.toPx())
            if (tag == null && key == null) return@awaitEachGesture
            down.consume()
            // The camera stands still from here on: a handle under a moving house could not be aimed.
            model.onGestureStart(System.currentTimeMillis())
            var held = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                // A second finger before the handle has moved: it was a pinch all along, and the camera's.
                if (!held && event.changes.count { it.pressed } > 1) break
                val lost = change == null || change.isConsumed
                event.changes.forEach { it.consume() }
                if (lost) { session.cancelPull(); break }
                val now = change!!
                if (!held && key != null && (now.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                    val (from, ring) = edit.stage.hold(key, down.position) ?: break
                    val projection = model.statisticsProjection(size.width, size.height)
                    held = session.grab(key, now.position, { p -> projection.project<Offset?>(p, { null }) { x, y -> Offset(x, y) } }, model.outlineEye(), density, from, ring)
                    if (!held) break
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                if (held) {
                    val tick = session.pull(now.position, now.uptimeMillis)
                    if (tick != PullTick.NONE) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (tick == PullTick.CAUGHT) model.senses.touch(com.buildplan.preview.ui.Touch.SNAP)
                    if (tick == PullTick.STEP) model.senses.touch(com.buildplan.preview.ui.Touch.NOTCH)
                }
                if (!now.pressed) {
                    if (held) {
                        session.letGo()
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    } else if (tag == null) onTap(now.position)
                    else if ((now.position - down.position).getDistance() <= viewConfiguration.touchSlop) {
                        session.type(tag.param, tag.handle)
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    break
                }
            }
        }
    }
}

/** How near a finger has to land to take a handle: a full touch target round it. */
private val REACH = 27.dp
