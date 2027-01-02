package com.buildplan.preview.ui.edit

import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.buildplan.preview.edit.Edit
import com.buildplan.preview.edit.EditNotice
import com.buildplan.preview.edit.EditGuide
import com.buildplan.preview.edit.EditHandle
import com.buildplan.preview.edit.EditOutcome
import com.buildplan.preview.edit.EditParam
import com.buildplan.preview.edit.EditPreview
import com.buildplan.preview.edit.EditRefusal
import com.buildplan.preview.edit.EditSheet
import com.buildplan.preview.edit.EditSpan
import com.buildplan.preview.edit.EditState
import com.buildplan.preview.edit.DrawnPlan
import com.buildplan.preview.edit.HouseChanges
import com.buildplan.preview.edit.EditorStatus
import com.buildplan.preview.edit.HouseEditor
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.BundleVec3
import com.buildplan.preview.presentation.LiveHouse
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.scene.ModelScene
import kotlin.math.floor
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** What the editing glass shows besides the element in hand. */
internal sealed interface EditPage {
    data object Sheet : EditPage

    /** What may be put [here], on the element in hand, and beside the house. */
    data class Add(val here: List<String>, val plot: List<String>) : EditPage

    /** The next touch on the house says where. [start]: a wall's first end, already touched. [what] null: the wall is cut. */
    data class Place(val what: String?, val start: Vec3? = null) : EditPage

    /** A number is typed: [param] of the thing, or with [handle] where that handle is to go. */
    data class Keys(val param: String, val handle: String? = null) : EditPage

    data class Colour(val param: String) : EditPage

    /** Everything [param] can be, in pictures. */
    data class Option(val param: String) : EditPage

    /** What was made of the house, for the designer. */
    data object Changes : EditPage

    /** The element in hand holds others that would go with it. */
    data class Goes(val target: String, val others: List<String>) : EditPage

    /** A wall that others divide: [part] of it goes, or all of it. */
    data class Part(val target: String, val part: Stretch) : EditPage

    /** The next touch says what the thing in hand is to mirror. */
    data object Twin : EditPage

    /** The shapes a part of the wall in hand can be set off in. */
    data object Shapes : EditPage
}

/** One short line for the owner. */
internal sealed interface EditWord {
    /** [handle]: the one that sprang back; its line stands beside it. */
    data class Refused(val refusal: EditRefusal, val handle: String?, val type: String = "LENGTH") : EditWord
    data class Told(val notice: EditNotice) : EditWord
    data object Removed : EditWord
    data object Restored : EditWord
    data object Failed : EditWord
    data object NotEditable : EditWord
    data object NothingHere : EditWord
    data class Magnet(val on: Boolean) : EditWord
    data class Frame(val local: Boolean) : EditWord
    data class Paired(val on: Boolean) : EditWord
}

/** [word], once: the same words said again are news again. */
internal class Said(val word: EditWord)

/** The lines of a preview, in the renderer's frame, six numbers a segment. */
internal class PreviewLines(val at: FloatArray) {
    companion object {
        fun of(p: EditPreview): PreviewLines {
            val n = p.lines.size / 6 * 6
            return PreviewLines(FloatArray(n) { i -> (if (i % 3 == 2) ModelFrame.z(p.lines[i]) else p.lines[i]).toFloat() })
        }
    }
}

/** A number as it is read: whose it is, and how it is said. */
internal class Reading(val param: String, val said: String)

/** What a move of the finger has done, for the hand to feel. */
internal enum class PullTick { NONE, CAUGHT, LIMIT, STEP }

/** A place on the house a finger points at: what is there and where exactly; no host on the bare plot. */
internal class EditSpot(val host: String?, val at: Vec3)

/**
 * One visit to the house editor. It holds what is in hand, what the finger is doing and what the glass shows; the house
 * itself, and every rule about it, is the engine's. Changes go to the engine one after another; a pull begun while one is
 * on its way goes on over the house that comes back, and is never lost.
 */
@Stable
internal class EditSession(
    private val editor: HouseEditor,
    private val scope: CoroutineScope,
    /** What holds an element, the nearest first. */
    private val hostsOf: (String) -> List<String> = { emptyList() },
    private val heavy: CoroutineDispatcher = Dispatchers.Default,
    magnet: Boolean = true,
    private val onMagnet: (Boolean) -> Unit = {},
    local: Boolean = true,
    private val onLocal: (Boolean) -> Unit = {},
    folded: Boolean = false,
    private val onFold: (Boolean) -> Unit = {},
    flat: Boolean = false,
    private val onFlat: (Boolean) -> Unit = {},
    sketched: Boolean = false,
    private val onSketch: (Boolean) -> Unit = {},
    /** A house that has not been built yet: its storeys are approved one after another, then its front and roof. */
    val draft: Draft? = null,
    storey: String? = null,
    /** The house on the screen, and the height a thing of it is cut at while a storey lies open. */
    private val standing: () -> ModelScene? = { null },
    private val cutOf: (String) -> Double? = { null },
    /** The page the house was read from, said on what is sent out of the app. */
    val source: () -> String? = { null },
) {
    var status by mutableStateOf(editor.status.value)
        private set
    var chosen by mutableStateOf<String?>(null)
        private set
    var sheet by mutableStateOf<EditSheet?>(null)
        private set
    var page by mutableStateOf<EditPage>(EditPage.Sheet)
        private set
    var said by mutableStateOf<Said?>(null)
        private set

    /** The pull under the finger. */
    var hold by mutableStateOf<HandleHold?>(null)
        private set
    /** The pull that was let go and waits for the house. */
    var settling by mutableStateOf<HandleHold?>(null)
        private set
    /** A pull the engine refused: its handle goes back from there. */
    var refused by mutableStateOf<HandleHold?>(null)
        private set

    /** The number of the last pull, while it still stands where the finger left it. */
    var riding by mutableStateOf<HandleHold?>(null)
        private set
    /** What the handle under the finger stands in line with now. */
    var caught by mutableStateOf<List<EditGuide>>(emptyList())
        private set
    /** "Przyciąganie": handles stop at lines, faces and middles of the house. Remembered. */
    var magnet by mutableStateOf(magnet)
        private set

    /** The handles go along the thing's own slope; otherwise level and plumb. Remembered. */
    var local by mutableStateOf(local)
        private set

    /** The owner has put the glass down: only its words stay, the house has the rest of the screen. Remembered. */
    var folded by mutableStateOf(folded)
        private set
    /** "Wygląd" is nothing but the glass: chosen, it comes up by itself, and goes down again with the next word. */
    private var raised by mutableStateOf(false)
    /** The glass is down now. */
    val low: Boolean get() = folded && !painting && !(raised && tab == EditTab.LOOK)

    fun fold(on: Boolean) {
        raised = false
        if (folded == on) return
        folded = on
        onFold(on)
    }

    /** Grows with every move of the finger: read where the pull is drawn. */
    var pulse by mutableIntStateOf(0)
        private set
    var lines by mutableStateOf<PreviewLines?>(null)
        private set
    /** The engine cannot do what the finger asks for now. */
    var blocked by mutableStateOf(false)
        private set
    /** What the panel shows ahead of the house. */
    var pending by mutableStateOf<Map<String, JsonElement>>(emptyMap())
        private set
    var working by mutableStateOf(false)
        private set

    /** "Z góry": a storey lies open under the camera and its walls are carried by hand. Remembered. */
    var flat by mutableStateOf(flat)
        private set
    /** "Szkic": the open storey is drawn on paper in place of the house (OWNER, 1444). Remembered. */
    var sketched by mutableStateOf(sketched || draft != null)
        private set
    /** The plans of the house as it stands; null until they have been asked for. */
    var plan by mutableStateOf<DrawnPlan?>(null)
        private set
    /** The plans as the change under the finger would leave them. */
    var ghost by mutableStateOf<DrawnPlan?>(null)
        private set
    /** The plans as the house was delivered. */
    var delivered by mutableStateOf<DrawnPlan?>(null)
        private set
    /** The storey that lies open. */
    var storey by mutableStateOf(storey)
        private set
    /** What the finger makes of the open storey: drawn in place of the house until the house is so. */
    var live by mutableStateOf<LiveHouse?>(null)
        private set
    /** Why it cannot go where the finger is; it stands at the last place where it could. */
    var why by mutableStateOf<EditRefusal?>(null)
        private set
    /** The last change under this finger the engine agreed to. */
    private var good: Edit? = null
    /** "Zmień długość": the ends of the wall in hand can be taken. */
    var ends by mutableStateOf(false)
        private set
    /** Everything there is to say of the thing in hand, not only what is changed most. */
    var more by mutableStateOf(false)
        private set
    /** "Edytuj materiały": a touch on the house takes what it is made of and its colour, never its size or its place. */
    var painting by mutableStateOf(false)
        private set
    /** How far the brush goes from the thing in hand; it stays from one thing to the next. */
    private var breadth by mutableStateOf("PLANE")
    /** What is not as it was delivered, once asked for. */
    var changes by mutableStateOf<HouseChanges?>(null)
        private set

    /** What the owner wants to do with the thing: it stays from one thing to the next, where that can be done. */
    private var wanted by mutableStateOf<EditTab?>(null)
    /**
     * 1441: all that follows from the thing in hand and the chosen word, worked out at once. As five values that each
     * followed from the others, one read outside a frame could find two of them from different moments, and Compose threw.
     */
    private class Tools(val modes: Set<GizmoMode>, val tabs: List<EditTab>, val tab: EditTab, val gizmo: List<Grip>)
    private val tools: Tools by derivedStateOf {
        val of = sheet
        val modes = of?.takeIf { !painting }?.let { Gizmo.modes(it, this.local) }.orEmpty()
        val tabs = of?.let { EditTab.of(it, if (this.flat) emptySet() else modes) }.orEmpty().let { all -> if (painting) all.filter { it == EditTab.LOOK } else all }
        val tab = wanted?.takeIf { it in tabs } ?: tabs.firstOrNull { it.mode in modes } ?: tabs.firstOrNull() ?: EditTab.MOVE
        Tools(modes, tabs, tab, of?.takeIf { tab.mode in modes }?.let { Gizmo.grips(it, this.local, tab.mode ?: GizmoMode.MOVE) }.orEmpty())
    }
    /** What can be done with the thing in hand. */
    val modes: Set<GizmoMode> get() = tools.modes
    /** The words on the glass for it, and the one that is chosen. */
    val tabs: List<EditTab> get() = tools.tabs
    val tab: EditTab get() = tools.tab
    val mode: GizmoMode get() = tab.mode ?: GizmoMode.MOVE

    /** The arms of the thing in hand, whatever the glass shows. */
    val gizmo: List<Grip> get() = tools.gizmo
    /** Those that can be taken: the sheet's, once it is of the thing in hand. */
    val grips: List<Grip> by derivedStateOf { if (page == EditPage.Sheet && sheet?.target == chosen) tools.let { it.gizmo + listOfNotNull(facing(it)) } else emptyList() }

    /** Where the finger went into the house when it took the thing in hand; null: it was taken by its name. */
    var aimed by mutableStateOf<com.buildplan.preview.camera.TapRay.Ray?>(null)
        private set
    /** The flat side of the thing in hand that was touched, as the house is drawn now (1441). */
    var face by mutableStateOf<FlatFace?>(null)
    /** How far that side has been pulled since it was last read off the house. */
    var faceGone: Vec3 = Vec3.ZERO
        private set
    private fun facing(now: Tools): Grip? {
        val f = face?.takeIf { !this.flat && !painting && it.of == chosen && (now.tab.mode == GizmoMode.MOVE || now.tab.mode == GizmoMode.SIZE) }
        val s = sheet
        return if (f == null || s == null || now.gizmo.isEmpty()) null else Gizmo.facing(s, this.local, f)
    }
    fun faced(now: FlatFace?) { face = now; faceGone = Vec3.ZERO }
    val handles: List<EditHandle> by derivedStateOf { if (this.flat) flatHandles else grips.filter { it.kind != Grip.Kind.GHOST }.map { it.handle } }
    private val flatHandles: List<EditHandle> by derivedStateOf { if (page == EditPage.Sheet) sheet?.takeIf { it.target == chosen }?.let(FlatHandles::of).orEmpty() else emptyList() }
    /** The middle of the thing, where its gizmo stands. */
    val middle: Vec3? by derivedStateOf { sheet?.let { Gizmo.middle(it, this.local) } }
    val sloped: Boolean get() = Gizmo.sloped(sheet)
    val state: EditState? get() = (status as? EditorStatus.Ready)?.state
    val canUndo: Boolean get() = state?.canUndo == true
    val canRedo: Boolean get() = state?.canRedo == true

    private val turn = Mutex()
    private var looking: Job? = null
    private var asking: Job? = null
    private var tuning: Job? = null
    private class Wish(val edit: Edit, val carried: String?, val gone: Vec3)
    private var wish: Wish? = null
    /** Answers to questions asked before this number are of no use any more. */
    private var epoch = 0
    private var touched: Offset? = null
    /** Where on the house the thing in hand was touched, for a surface that is part of many things (1435). */
    private var felt: Vec3? = null

    /** Where the finger was on it. */
    val touchedAt: Vec3? get() = felt
    /** Where on the open storey the thing in hand was touched. */
    private var pointed: Vec3? = null
    private var start = Offset.Zero
    private var pace = PullPace(1f)
    /** Where the finger that pulls is; read with [pulse]. */
    var finger = Offset.Zero
        private set
    private val following = scope.launch {
        editor.status.collect { now ->
            val came = status is EditorStatus.Opening && now is EditorStatus.Ready
            status = now
            // What the engine has to say of the house it has just read.
            if (came) told(now.state.notices)?.let(::say)
        }
    }

    // ------------------------------------------------------------------------------------------------- what is in hand

    /**
     * A touch on the house at [at], which may mean any of [ids], nearest first. The same spot again, within [near]
     * pixels, goes on to the next of them. [part]: where on the first of them the finger is, for a thing whose parts are
     * taken in hand by themselves; the second touch then has the whole of it. [spots]: where on each of them it is: paint
     * goes on the surface under the finger, whichever thing of it the ray met first and however often it is touched.
     */
    fun touch(at: Offset, ids: List<String>, near: Float, spot: Vec3? = null, part: Vec3? = null, spots: (String) -> Vec3? = { null }, ray: com.buildplan.preview.camera.TapRay.Ray? = null) {
        settleTuning()
        page = EditPage.Sheet
        pointed = spot
        faced(null)
        aimed = ray
        val again = touched?.let { apart(it, at) <= near / 2 } == true
        touched = at
        if (ids.isEmpty()) {
            if (chosen == null) say(EditWord.NothingHere) else drop(null)
            return
        }
        val whole = chosen?.takeIf { again && EditPick.isPart(it) }?.let(EditPick::objectOf)
        if (whole != null && whole in ids) return look(ids.drop(ids.indexOf(whole)) + ids.take(ids.indexOf(whole)), spots = spots)
        val i = if (again) ids.indexOf(chosen) else -1
        // Going round: the one after it, and at the end the first again.
        look(ids.drop(i + 1) + ids.take(i + 1), not = if (again) sheet else null, part = part.takeIf { i < 0 }, spots = spots)
    }

    /** [id] and nothing else, or what holds it when it cannot be edited itself. Null: nothing in hand. */
    fun choose(id: String?, part: Vec3? = null) {
        settleTuning()
        pointed = null
        touched = null
        faced(null)
        aimed = null
        page = EditPage.Sheet
        if (id == null) drop(null) else look(listOf(id) + hostsOf(id), part = part)
    }

    /** What can be reached from the thing in hand: what it stands in. */
    val hosts: List<String> get() = chosen?.let(hostsOf).orEmpty()

    private fun drop(word: EditWord?) {
        looking?.cancel()
        chosen = null
        sheet = null
        pending = emptyMap()
        ends = false
        more = false
        forgetPull()
        word?.let(::say)
    }

    /** [not]: what was in hand. One thing of many parts (a dormer: its wall, its sides, its roof) answers for each of them alike. */
    private fun look(ids: List<String>, not: EditSheet? = null, part: Vec3? = null, spots: (String) -> Vec3? = { null }) {
        looking?.cancel()
        forgetPull()
        pending = emptyMap()
        if (ids.first() != chosen) { ends = false; more = false }
        chosen = ids.first()
        felt = part
        looking = scope.launch {
            if (!ready()) return@launch
            for (id in ids) {
                val at = part.takeIf { id == ids.first() } ?: if (painting) spots(id) else null
                val found = editor.inspect(id, at?.model(), painting) ?: continue
                if (painting && EditTab.params(found, EditTab.LOOK).none { !it.fixed }) continue
                if (not != null && id != ids.last() && found.kind == not.kind && found.params == not.params && found.handles == not.handles && found.outline == not.outline) continue
                felt = at
                chosen = found.target
                sheet = found
                return@launch
            }
            sheet = null
            say(EditWord.NotEditable)
        }
    }

    /** Waits for the engine; false when there is none to wait for. */
    private suspend fun ready(): Boolean = editor.status.first { it !is EditorStatus.Opening } is EditorStatus.Ready

    // ---------------------------------------------------------------------------------------------------------- pulling

    /** A finger at [finger] takes the handle [key] at [from], a place of the gizmo; [ring]: what it goes round there. */
    fun grab(key: String, finger: Offset, sight: Sight, eye: Vec3, dp: Float, from: Vec3? = null, ring: Ring? = null): Boolean {
        val of = sheet ?: return false
        val handle = handles.firstOrNull { it.key == key } ?: return false
        settleTuning()
        refused = null
        riding = null
        said = null
        start = finger
        pace = PullPace(dp)
        this.finger = finger
        hold = HandleHold(handle, numbers(of), sizes(of), reads(of), sight, eye, dp, from ?: handle.point, ring).also { h -> h.read = readings(h) }
        caught = emptyList()
        blocked = false
        why = null
        good = null
        // While the change before is on its way what it made stays on the screen.
        if (!working) live = carriedBy(handle)?.let(::begun)
        return true
    }

    /** [ms]: when; without it the handle keeps the finger's own pace. */
    fun pull(finger: Offset, ms: Long? = null): PullTick {
        val h = hold ?: return PullTick.NONE
        val before = h.places
        this.finger = finger
        // From above the thing itself is under the finger and stays there; on the house a slow hand is given time to aim.
        val slowly = ms != null && !flat
        val changed = h.move(if (slowly) pace.step(finger - start, ms!!, h.near) else finger - start, magnet, fine = slowly && pace.slow)
        pulse++
        if (!changed) return PullTick.NONE
        h.read = readings(h)
        h.caught.let { if (it != caught) caught = it }
        val target = sheet?.target
        if (target != null && !working) ask(h.values().let { v -> Edit.set(target, v.json()) }, h)
        return when {
            h.places.indices.any { h.places[it].snap >= 0 && h.places[it].snap != before[it].snap } -> PullTick.CAUGHT
            h.places.indices.any { h.places[it].limit != 0 && before[it].limit == 0 } -> PullTick.LIMIT
            (if (typeOf(h) == "ANGLE") TURN_NOTCH else NOTCH).let { n -> h.places.indices.any { floor(h.places[it].value / n + 0.5) != floor(before[it].value / n + 0.5) } } -> PullTick.STEP
            else -> PullTick.NONE
        }
    }

    /** The finger has lifted: the house is changed, or everything stands where it stood. */
    fun letGo() {
        val h = hold ?: return
        val target = sheet?.target
        hold = null
        caught = emptyList()
        if (target == null) return forgetPull()
        if (!working && h.values().isEmpty()) return forgetPull()
        if (h.handle.key.startsWith(Gizmo.FACE)) faceGone += h.gone
        // It stands where it could stand last, and there it stays.
        val last = good
        if (flat && blocked && last == null) { why?.let { say(EditWord.Refused(it, h.handle.key, typeOf(h))) }; return forgetPull() }
        val stopped = blocked && last != null
        settling = h
        riding = h
        val from = sheet
        scope.launch {
            turn.withLock {
                // The house changed while the finger was on its way: the same pull, over the handle as it stands now.
                val now = sheet
                val mine = if (now === from) h else now?.takeIf { it.target == target }?.let { s -> mine(s, h.handle.key)?.let { h.onto(it, numbers(s), reads(s)) } }
                val values = mine?.values().orEmpty()
                if (values.isEmpty()) {
                    if (settling === h) forgetPull()
                    return@withLock
                }
                val wanted = Edit.set(target, values.json())
                val kept = last?.takeIf { now === from }
                change(h) {
                    if (stopped && kept != null) editor.apply(kept)
                    else editor.apply(wanted).let { if (it is EditOutcome.Refused && kept != null && kept != wanted) editor.apply(kept) else it }
                }
            }
        }
    }

    /** What goes along when [handle] is pulled as a whole: the thing in hand; null when only a side of it goes. */
    private fun carriedBy(handle: EditHandle): String? = sheet?.takeIf { s -> if (flat) FlatHandles.carrier(flatHandles)?.key == handle.key else handle.shape == "MOVE" && s.kind in WHOLES }?.target

    private fun begun(target: String): LiveHouse {
        val level = plan?.levels?.firstOrNull { it.id == storey }
        return LiveHouse.begun(standing(), target, level?.openings.orEmpty().filter { it.wallId == target }.map { it.id })
    }

    /** How far the thing in hand has gone from where the house has it; read with [pulse]. */
    val gone: Vec3 get() {
        val l = live ?: return Vec3.ZERO
        if (blocked || l.carried == null) return l.gone
        return hold?.let { it.point - it.from } ?: settling?.gone ?: l.gone
    }

    /** The handle [key] of the thing as it stands now, on the plan or on the house. */
    private fun mine(of: EditSheet, key: String): EditHandle? = if (flat) FlatHandles.of(of).firstOrNull { it.key == key } else Gizmo.handle(of, key)

    /** The touch was taken away. */
    fun cancelPull() {
        hold ?: return
        hold = null
        caught = emptyList()
        if (settling == null) forgetPull()
    }

    fun returned() { refused = null }
    fun rodeOut(what: HandleHold) { if (riding === what) riding = null }

    fun attract(on: Boolean) {
        magnet = on
        onMagnet(on)
        say(EditWord.Magnet(on))
    }

    fun use(mode: GizmoMode) { if (mode in modes) open(EditTab.entries.first { it.mode == mode }) }

    fun open(tab: EditTab) {
        if (tab !in tabs) return
        // The word that is chosen already, touched again: what is under it is wanted.
        if (low && tab == this.tab && tab != EditTab.LOOK) fold(false)
        raised = tab == EditTab.LOOK
        wanted = tab
        forgetPull()
    }

    fun turnGizmo(local: Boolean) {
        this.local = local
        onLocal(local)
        forgetPull()
        say(EditWord.Frame(local))
    }

    private fun forgetPull() {
        hold = null
        settling = null
        riding = null
        caught = emptyList()
        clearLines()
    }

    private fun clearLines() {
        epoch++
        wish = null
        lines = null
        ghost = null
        live = null
        good = null
        why = null
        blocked = false
    }

    /** One question at a time, always the newest: what comes back late for an older one is drawn and overtaken. */
    private fun ask(edit: Edit, pull: HandleHold? = null) {
        val carried = pull?.handle?.let(::carriedBy)
        wish = Wish(edit, carried, if (carried == null) Vec3.ZERO else pull.gone)
        if (asking?.isActive == true) return
        asking = scope.launch {
            while (true) {
                val w = wish ?: break
                val e = w.edit
                wish = null
                val then = epoch
                if (e.type == "SET" && e.values?.isEmpty() == true) {
                    lines = null; ghost = null; blocked = false; why = null; good = null
                    live = w.carried?.let(::begun)
                    continue
                }
                val open = storey
                if (flat && open != null) {
                    val p = editor.preview(e, open)
                    val scene = standing()
                    val cuts = p?.solids?.map { it.id }?.distinct()?.associateWith(cutOf).orEmpty()
                    val made = p?.takeIf { it.refusal == null }?.let { withContext(heavy) { LiveHouse.of(scene, it, w.carried, w.gone, cuts::get) } }
                    if (then != epoch) continue
                    if (made != null) { live = made; ghost = p.plan; good = e; blocked = false; why = null }
                    // A place it cannot go to: it stays where it was last, and the finger may go on past it.
                    else if (p?.refusal != null && settling == null) {
                        if (p.refusal.code == "NOTHING_CHANGED") { blocked = false; why = null } else { blocked = true; why = p.refusal }
                    }
                    pulse++
                    continue
                }
                // The house itself follows the finger; what is covered piece by piece says by its lines what becomes of it.
                val p = editor.preview(e, HouseEditor.WHOLE)
                val scene = standing()
                val made = p?.takeIf { it.refusal == null }?.let { withContext(heavy) { LiveHouse.of(scene, it, w.carried, w.gone) { null } to PreviewLines.of(it) } }
                if (then != epoch) continue
                if (made != null) { live = made.first; lines = made.second; good = e; blocked = false; why = null }
                // Once the finger has lifted the house itself answers; a question left unanswered then is no refusal.
                else if (p?.refusal != null && wish == null && !working && settling == null) {
                    if (p.refusal.code == "NOTHING_CHANGED") { blocked = false; why = null } else { blocked = true; why = p.refusal }
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------ numbers and choices

    fun param(key: String): EditParam? = sheet?.params?.firstOrNull { it.key == key }

    /** What the panel says [p] is: what was asked for, before what the house has. */
    fun shown(p: EditParam): EditParam = (pending[p.key] as? JsonPrimitive)?.let { p.copy(value = it) }
        ?: if (p.key == "scope" && painting) p.options.firstOrNull { it.substringBefore(':') == breadth }?.let { p.copy(value = JsonPrimitive(it)) } ?: p else p

    private fun numbers(of: EditSheet): (String) -> Double? = { key ->
        val p = of.params.firstOrNull { it.key == key }
        if (p != null) shown(p).number else (pending[key] as? JsonPrimitive)?.doubleOrNull
    }

    /** The size a difference is added to: an end of a wall or a side of a window goes by so much, and it comes out so long. */
    private fun sizeOf(of: EditSheet, key: String): EditParam? = if (of.kind == "ROOM" || of.kind == "CHIMNEY" || of.kind == "COLUMN") ACROSS[key]?.let { k -> of.params.firstOrNull { it.key == k } } else if (key == "offsetBottom" || key == "offsetTop") of.params.firstOrNull { it.key == "height" } else if (key !in ENDS) null else of.params.firstOrNull { it.key == "length" } ?: of.params.firstOrNull { it.key == "width" }
    private fun reads(of: EditSheet): (String) -> Double = { key -> sizeOf(of, key)?.number ?: 0.0 }

    private fun readings(h: HandleHold): List<Reading> = h.ways.mapIndexed { i, w -> reading(w.param, h.places[i].value) }

    /** What the owner reads of a way that has come to [value]: the size it gives, or the number itself. */
    fun reading(key: String, value: Double): Reading {
        val of = sheet
        val size = of?.let { sizeOf(it, key) }
        val n = size?.number
        if (n != null) return Reading(size.key, EditNumbers.say(size.type, n + value))
        val said = EditNumbers.say(param(key)?.type ?: "LENGTH", value)
        // "+35 cm": how far it has been pushed from where it stood.
        return Reading(key, if ((key in MOVED || CORNERS.matches(key)) && (param(key)?.number ?: 0.0) == 0.0 && value > 0) "+$said" else said)
    }

    private fun sizes(of: EditSheet): (String) -> Boolean = { key -> of.params.firstOrNull { it.key == key }?.group == "SIZE" }

    /** What a handle can do, for whoever moves it by words: one step of its way [param], with all that goes along. */
    fun nudge(key: String, param: String, up: Boolean) {
        val of = sheet ?: return
        val can = HandleWays(handles.firstOrNull { it.key == key } ?: return, numbers(of), sizes(of))
        val w = can.ways.firstOrNull { it.param == param } ?: return
        val now = param(param)?.let(::shown) ?: EditParam(param, type = "LENGTH", value = JsonPrimitive(numbers(of)(param) ?: 0.0), step = w.axis.step)
        val next = EditNumbers.step(now.copy(min = w.axis.min, max = w.axis.max), now.number, up)
        if (next == now.number) say(EditWord.Refused(EditRefusal("OUT_OF_RANGE", limit = if (up) w.axis.max else w.axis.min), null, now.type))
        else tune(can.values(listOf(w to next)).json(), wait = true)
    }

    /** Where a handle's number stands, asked for or real. */
    fun now(key: String): Double = sheet?.let { numbers(it)(key) } ?: 0.0

    fun waysOf(handle: EditHandle): List<HandleWay> = sheet?.let { HandleWays(handle, numbers(it), sizes(it)).ways }.orEmpty()

    /** One tap on − or +. Quick taps are one change: the lines follow each, the house the last. */
    fun step(key: String, up: Boolean, times: Int = 1) {
        val p = param(key)?.let(::shown) ?: return
        var next = EditNumbers.step(p, p.number, up)
        repeat(times - 1) { next = EditNumbers.step(p, next, up) }
        if (next == p.number) {
            val limit = if (up) p.max else p.min
            say(EditWord.Refused(EditRefusal("OUT_OF_RANGE", limit = limit), null, p.type))
            return
        }
        tune(mapOf(key to EditNumbers.json(p, next)), wait = true)
    }

    fun set(key: String, value: JsonElement) {
        // How far the brush goes is no change of the house yet.
        if (painting && key == "scope") { breadth = (value as? JsonPrimitive)?.content?.substringBefore(':') ?: breadth; return }
        // A surface is painted as one, whatever it is made of; only a thing by itself needs no word of how far.
        val far = param("scope")?.takeIf { painting || key in PAINT }?.let(::shown)?.word?.takeIf { it != "THIS" }
        tune(if (far != null) mapOf(key to value, "scope" to JsonPrimitive(far)) else mapOf(key to value), wait = false)
    }

    /** Into the materials of the house and out again; what is in hand stays there if it has any. */
    fun paintHouse(on: Boolean) {
        if (painting == on) return
        settleTuning()
        forgetPull()
        painting = on
        breadth = "PLANE"
        ends = false
        more = false
        page = EditPage.Sheet
        // From above only edges are seen: what a house is made of is looked at from the side.
        if (on) rise()
        if (on && sheet?.let { s -> EditTab.params(s, EditTab.LOOK).none { !it.fixed } } == true) drop(null)
    }

    private fun tune(values: Map<String, JsonElement>, wait: Boolean) {
        val target = sheet?.target ?: return
        said = null
        pending = pending + values
        tuning?.cancel()
        // On the plan a number typed is seen at once: the house itself takes a moment longer.
        if (flat && !wait && !working) ask(Edit.set(target, pending))
        if (!wait) return settleTuning(force = true)
        if (!working) ask(Edit.set(target, pending))
        tuning = scope.launch {
            delay(TAPS_MS)
            settleTuning(force = true)
        }
    }

    /** Whatever was tapped and not yet sent goes now. */
    private fun settleTuning(force: Boolean = false) {
        if (!force && tuning?.isActive != true) return
        tuning?.cancel()
        tuning = null
        val target = sheet?.target ?: return
        val values = pending
        if (values.isEmpty()) return
        scope.launch {
            turn.withLock {
                change(null) { editor.apply(Edit.set(target, values)) }
                // A tap made meanwhile stays: it goes with the next change.
                pending = pending.filter { (k, v) -> values[k] != v }
            }
        }
    }

    /** The keypad for a number of the thing, or for where its handle [handle] is to go. */
    fun type(key: String, handle: String? = null) {
        settleTuning()
        riding = null
        said = null
        page = EditPage.Keys(key, handle)
    }

    /** The number being typed as the owner reads it, with its limits. */
    fun typing(p: EditPage.Keys): EditParam? {
        val of = sheet ?: return null
        val w = p.handle?.let { h -> Gizmo.handle(of, h) }?.let(::waysOf)?.firstOrNull { it.param == p.param } ?: return param(p.param)?.let(::shown)
        val more = reads(of)(p.param)
        val named = sizeOf(of, p.param) ?: param(p.param)
        return EditParam(named?.key ?: p.param, type = named?.type ?: "LENGTH",
            value = JsonPrimitive(EditNumbers.clean(now(p.param) + more)), min = w.axis.min + more, max = w.axis.max + more, step = w.axis.step)
    }

    fun enter(p: EditPage.Keys, value: Double) {
        val of = sheet ?: return
        val handle = p.handle?.let { h -> Gizmo.handle(of, h) }
        val can = handle?.let { HandleWays(it, numbers(of), sizes(of)) }
        val w = can?.ways?.firstOrNull { it.param == p.param }
        if (w == null) param(p.param)?.let { set(p.param, EditNumbers.json(it, value)) }
        else tune(can.values(listOf(w to EditNumbers.clean(value - reads(of)(p.param)))).json(), wait = false)
    }
    fun options(key: String) { settleTuning(); page = EditPage.Option(key) }
    fun paint(key: String) { settleTuning(); page = EditPage.Colour(key) }

    /** Which shape a part of the surface in hand is to have. */
    fun shapes() { settleTuning(); said = null; page = EditPage.Shapes }

    /** A part of the surface in hand, set off in [shape] where it was touched; then it is what is in hand. */
    fun setOff(shape: String) {
        val at = felt ?: middle ?: return
        val host = chosen?.let(EditPick::objectOf)
        if (painting) paintHouse(false)
        page = EditPage.Sheet
        run { editor.apply(Edit.add(ZONE, at.model(), host, mapOf("zoneShape" to JsonPrimitive(shape)))) }
    }

    fun home() { if (page is EditPage.Part) clearLines(); page = EditPage.Sheet }

    // ----------------------------------------------------------------------------------------------- adding, taking away

    fun offer() {
        settleTuning()
        // With nothing in hand all that can stand on a house is offered: the touch that follows says on which wall or roof.
        val own = sheet?.takeIf { it.target == chosen }?.additions.orEmpty()
        // The plan has no height: what stands in the roof or on the face of a wall is put there on the house itself.
        val here = if (flat) own.filter { it in ON_PLAN }.ifEmpty { ON_PLAN } else if (chosen == null) ON_HOUSE else own
        page = EditPage.Add(here, emptyList())
        scope.launch {
            if (!ready()) return@launch
            val plot = editor.additions().filter { it !in here }
            (page as? EditPage.Add)?.let { page = it.copy(plot = plot) }
        }
    }

    fun add(what: String) { said = null; page = EditPage.Place(what) }

    /** The place was touched; [spots] is what is there, nearest first. The first that takes the thing has it. */
    fun place(spots: List<EditSpot>) {
        val p = page as? EditPage.Place ?: return
        val here = chosen
        // What is in hand was meant when the finger is on it, whatever stands before it.
        val order = spots.sortedByDescending { it.host != null && it.host == here?.let(EditPick::objectOf) }
        val first = order.firstOrNull() ?: return say(EditWord.NothingHere)
        if (p.what == null) {
            val target = here ?: return
            page = EditPage.Sheet
            run { editor.apply(Edit.split(target, first.at.model())) }
            return
        }
        if (p.what in LONG && p.start == null) {
            page = p.copy(start = first.at)
            return
        }
        scope.launch {
            turn.withLock {
                working = true
                var end: EditOutcome = EditOutcome.Failed
                var refusal: EditOutcome.Refused? = null
                val values = if (p.start != null) ends(first.at) else plain(p.what)
                // What the finger is on, what holds it, and at last the place alone: a wall inside stands on no other.
                for (s in (order.take(MOST_HOSTS) + EditSpot(null, first.at)).distinctBy { it.host }) {
                    end = editor.apply(Edit.add(p.what, p.start?.model() ?: s.at.model(), s.host, values))
                    val no = (end as? EditOutcome.Refused) ?: break
                    // "Not here" says less than what a likelier place answered.
                    if (refusal == null || refusal.refusal.code == "NOT_EDITABLE") refusal = no
                }
                if (end is EditOutcome.Refused && refusal != null) end = refusal
                // A place that would not do leaves the thing in hand, and a wall its beginning: another touch may.
                if (end is EditOutcome.Done) page = EditPage.Sheet
                settle(end, null)
            }
        }
    }

    /** On the plan a wall is drawn with one stroke, from [from] to [to]. */
    fun draw(from: EditSpot, to: EditSpot) {
        val p = page as? EditPage.Place ?: return
        if (p.what !in LONG || working) return
        page = p.copy(start = from.at)
        place(listOf(to))
    }

    /** What would come of putting it at [spot], for a finger that has not lifted yet; [from]: where the stroke began. */
    fun hover(spot: EditSpot, from: Vec3? = null) {
        val what = (page as? EditPage.Place)?.what ?: return
        if (working || (what in LONG) != (from != null)) return
        ask(Edit.add(what, (from ?: spot.at).model(), spot.host, from?.let { ends(spot.at) } ?: plain(what)))
    }

    fun unhover() { if (!working) clearLines() }

    /** The house lies down, or stands up again. */
    fun lie(on: Boolean) {
        if (on) paintHouse(false)
        if (flat == on) return
        settleTuning()
        forgetPull()
        flat = on
        onFlat(on)
        ends = false
        more = false
        if (page is EditPage.Place) page = EditPage.Sheet
    }

    /** One of the three ways to have the house: drawn on paper, from above, or whole. */
    fun see(how: Seen) {
        if (how != Seen.WHOLE && sketched != (how == Seen.SKETCH)) { sketched = how == Seen.SKETCH; onSketch(sketched) }
        lie(how != Seen.WHOLE)
    }
    val seen: Seen get() = if (!flat) Seen.WHOLE else if (sketched) Seen.SKETCH else Seen.ABOVE

    /** A sheet of the sketch of a house that is not built yet; null: its front and its roof, on the house itself. */
    fun sheetOf(level: String?) {
        if (level == null) { if (flat) rise(); if (EditPick.sideOf(chosen) == null) front(EditPick.FRONT_SIDE) }
        else { forgetPull(); flat = true; storey = level; choose(null) }
    }

    /** "Front i dach" of the side [side]: what the front is made of and what the roof is like. */
    fun front(side: String) { paintHouse(false); choose(EditPick.FRONT + side) }

    /** The whole house, for a thing that is not on any open storey; what the owner likes better stays remembered. */
    fun rise() {
        if (!flat) return
        forgetPull()
        flat = false
    }

    fun showEnds(on: Boolean) { ends = on }
    fun showMore(on: Boolean) { more = on; if (on) ends = false }

    fun show(storey: String) {
        this.storey = storey
        if (page is EditPage.Place) return
        if (sheet?.kind != "LEVEL") choose(null)
    }

    /** The storey what is in hand stands on: it stays in hand. */
    fun turnTo(storey: String) { this.storey = storey }

    /** The plans of the house as it is now. */
    suspend fun unroll() {
        if (!ready()) return
        editor.plan()?.let { p ->
            plan = p
            if (p.levels.none { it.id == storey }) storey = (p.levels.firstOrNull { it.rooms.isNotEmpty() || it.openings.isNotEmpty() } ?: p.levels.firstOrNull())?.id
        }
        if (delivered == null) delivered = editor.plan(delivered = true)
    }

    /** What has been made of the house, for the designer. */
    fun tell() {
        settleTuning()
        said = null
        page = EditPage.Changes
        scope.launch { turn.withLock { if (ready()) { changes = editor.changes(); unroll() } } }
    }

    fun split() { settleTuning(); said = null; page = EditPage.Place(null) }
    fun duplicate() { val t = chosen ?: return; settleTuning(); run { editor.apply(Edit.duplicate(t)) } }
    /** What is the thing in hand to mirror? The next touch says; a pair there is already is let go. */
    fun twin() {
        val t = chosen ?: return
        settleTuning()
        said = null
        if (sheet?.twin == null) page = EditPage.Twin else run(EditWord.Paired(false)) { editor.apply(Edit.pair(t, null)) }
    }

    /** One of [ids] is under the finger: the first that is of the same kind mirrors the thing in hand from now on. */
    fun pair(ids: List<String>) {
        val target = chosen ?: return home()
        val order = ids.filter { it != target }.take(MOST_HOSTS + 2)
        if (order.isEmpty()) return say(EditWord.NothingHere)
        scope.launch {
            turn.withLock {
                working = true
                var end: EditOutcome = EditOutcome.Failed
                var refusal: EditOutcome.Refused? = null
                for (id in order) {
                    end = editor.apply(Edit.pair(target, id))
                    val no = (end as? EditOutcome.Refused) ?: break
                    // Why the right one could not be made its like says more than that a wall is no window.
                    if (refusal == null || refusal.refusal.code == "NOT_ALIKE") refusal = no
                }
                if (end is EditOutcome.Refused && refusal != null) end = refusal
                if (end is EditOutcome.Done) page = EditPage.Sheet
                settle(end, null, EditWord.Paired(true))
            }
        }
    }

    fun mirror() { val t = chosen ?: return; settleTuning(); run { editor.apply(Edit.mirror(t)) } }

    /** Gone at once, with a way back; asked first only when [others] would go too. */
    fun remove(others: (List<String>) -> List<String> = { it }) {
        val target = chosen ?: return
        settleTuning()
        val run = sheet?.takeIf { it.target == target }?.run
        if (run != null && run.pieces.size > 1 && page !is EditPage.Part) return part(WallParts.first(run, pointed?.let { WallParts.along(run, it) }))
        if (page is EditPage.Part) home()
        scope.launch {
            val goes = turn.withLock { editor.preview(Edit.remove(target)) }?.hidden.orEmpty().filter { it != target }.let(others)
            if (goes.isEmpty()) removeNow(target) else if (chosen == target) page = EditPage.Goes(target, goes)
        }
    }

    /** What has just been taken away: it goes before the engine has said a word, and comes back should it be refused. */
    var parting: Set<String> by mutableStateOf(emptySet())
        private set

    fun removeNow(target: String, along: Collection<String> = (page as? EditPage.Goes)?.takeIf { it.target == target }?.others.orEmpty()) {
        page = EditPage.Sheet
        parting = along.toSet() + target
        run(EditWord.Removed) { editor.apply(Edit.remove(target)) }
    }

    /** [s] of the wall in hand is what would go: seen at once, the rooms on both sides with it. */
    fun part(s: Stretch) {
        val target = chosen ?: return
        if ((page as? EditPage.Part)?.part == s) return
        // A wall inside is seen from above only.
        flat = true
        said = null
        page = EditPage.Part(target, s)
        if (!working) ask(Edit.remove(target, s.span()))
    }

    fun removePart() {
        val p = page as? EditPage.Part ?: return
        // What was seen last stays on the screen until the house is so.
        page = EditPage.Sheet
        run(EditWord.Removed) { editor.apply(Edit.remove(p.target, p.part.span())) }
    }

    private fun Stretch.span() = EditSpan(EditNumbers.clean(from), EditNumbers.clean(to))

    fun undo() { settleTuning(); page = EditPage.Sheet; run { editor.undo() } }
    fun redo() { settleTuning(); page = EditPage.Sheet; run { editor.redo() } }
    fun reset() { settleTuning(); page = EditPage.Sheet; run(EditWord.Restored) { editor.reset() } }

    private fun run(done: EditWord? = null, ask: suspend () -> EditOutcome) {
        scope.launch { turn.withLock { change(null, done, ask) } }
    }

    private suspend fun change(pull: HandleHold?, done: EditWord? = null, ask: suspend () -> EditOutcome) {
        working = true
        settle(ask(), pull, done)
    }

    /** The answer: the house is another one now, or the thing goes back. */
    private suspend fun settle(out: EditOutcome, pull: HandleHold?, done: EditWord? = null) {
        when (out) {
            is EditOutcome.Done -> {
                val s = out.state
                if (flat) editor.plan()?.let { plan = it }
                // The new house stands: the lines that promised it go at once, whatever the next questions take.
                if (hold == null) clearLines()
                val next = s.select ?: chosen?.takeIf { it !in s.removed }
                val found = next?.let { id -> editor.inspect(id, felt.takeIf { s.select == null }?.model(), painting) }
                // Another thing may have been touched meanwhile: that one stays in hand.
                if (looking?.isActive != true || s.select != null) {
                    if (s.select != null) looking?.cancel()
                    if (found != null) { chosen = found.target; sheet = found } else if (chosen != null) { chosen = null; sheet = null }
                }
                (done ?: told(s.notices))?.let(::say)
                // A finger that took a handle meanwhile goes on over the new house.
                hold?.let { h -> hold = sheet?.let { s2 -> mine(s2, h.handle.key)?.let { h.onto(it, numbers(s2), reads(s2)).also { n -> n.read = readings(n) } } } }
                live = hold?.handle?.let(::carriedBy)?.let(::begun)
            }
            is EditOutcome.Refused -> {
                if (pull != null && hold == null) refused = pull
                if (riding === pull) riding = null
                if (out.refusal.code != "NOTHING_CHANGED") say(EditWord.Refused(out.refusal, pull?.handle?.key, typeOf(pull)))
            }
            EditOutcome.Failed -> { if (riding === pull) riding = null; if (pull != null && hold == null) refused = pull; say(EditWord.Failed) }
        }
        working = false
        parting = emptySet()
        if (settling === pull) settling = null
        if (hold == null) clearLines() else { epoch++; lines = null; pulse++; hold?.let { h -> sheet?.let { ask(Edit.set(it.target, h.values().json()), h) } } }
    }

    /** One line, however much went along: what surprises most. */
    private fun told(notices: List<EditNotice>): EditWord? = notices.filter { it.code in TOLD }.minByOrNull { TOLD.indexOf(it.code) }?.let { EditWord.Told(it) }

    private fun typeOf(pull: HandleHold?): String = pull?.ways?.firstOrNull()?.let { param(it.param)?.type } ?: "LENGTH"

    // ----------------------------------------------------------------------------------------------------------- the rest

    fun say(word: EditWord) { said = Said(word) }
    fun heard(what: Said) { if (said === what) said = null }

    /** One step out. False: there is nothing left to step out of but the editor. */
    fun back(): Boolean {
        val p = page
        when {
            p is EditPage.Place && p.start != null -> page = p.copy(start = null)
            p != EditPage.Sheet -> home()
            ends -> ends = false
            more -> more = false
            chosen != null -> choose(null)
            painting -> paintHouse(false)
            else -> return false
        }
        return true
    }

    /** The visit is over: what was tapped last still goes to the house, and [then] the engine may be let go of. */
    fun close(then: () -> Unit) {
        settleTuning()
        looking?.cancel()
        following.cancel()
        scope.launch { turn.withLock { then() } }
    }

    private fun Map<String, Double>.json(): Map<String, JsonElement> = mapValues { (k, v) -> param(k)?.let { EditNumbers.json(it, v) } ?: JsonPrimitive(v) }

    companion object {
        /** Taps closer together than this are one change of the house. */
        const val TAPS_MS = 420L
        private const val MOST_HOSTS = 3
        /** Every so far the hand feels and hears that the thing goes on: metres, degrees. */
        private const val NOTCH = 0.1
        private const val TURN_NOTCH = 5.0

        /** Differences, not sizes: by how much an end is pulled out. */
        private val ENDS = setOf("offsetStart", "offsetEnd")

        /** A side of a room or a stack goes by so much, and it comes out so wide. */
        private val ACROSS = mapOf("edgeMinX" to "width", "edgeMaxX" to "width", "edgeMinZ" to "depth", "edgeMaxZ" to "depth")

        /** How far it has gone from where it stood. */
        private val MOVED = setOf("push", "slide", "across", "offsetTop", "offsetBottom")
        private val CORNERS = Regex("(corner|edge)[1-8].*")

        /** What goes with the finger as it is, drawn by itself, wherever the house is seen from. */
        private val WHOLES = setOf("WINDOW", "DOOR", "GARAGE_DOOR", "COLUMN", "BEAM")

        /** Things drawn from one end to the other. */
        val LONG = setOf("WALL", "PARTITION")

        /** What a house can be given on its walls, roofs and floors. */
        val ON_HOUSE = listOf("WINDOW", "DOOR", "BALCONY_DOOR", "GARAGE_DOOR", "DORMER", "ROOFLIGHT", "CHIMNEY", "BALCONY", "RAILING", "CANOPY", "PARTITION", "PASSAGE", "BEAM")

        /** What is put in on the plan. */
        val ON_PLAN = listOf("PARTITION", "DOOR", "PASSAGE", "WINDOW", "BALCONY_DOOR", "GARAGE_DOOR")

        /** Worth a word, the most surprising first; an alignment is felt and seen already. */
        private val TOLD = listOf("EDITS_SKIPPED", "OPENINGS_REMOVED", "ROOF_NOT_CLOSED", "VALUE_LIMITED", "FINISH_RESET", "ROOF_FOLLOWED", "PARTITIONS_FOLLOWED", "OPENINGS_MOVED", "SLAB_FOLLOWED", "ROOMS_CHANGED")

        /** A part of a wall and the shapes it comes in; what colours and dresses a surface. */
        private const val ZONE = "FACADE_ZONE"
        val SHAPES = listOf("RECT", "BAND", "COLUMN", "ARCH", "TRIANGLE", "SLANT", "OVAL")
        private val PAINT = setOf("colour", "finish")

        /** A part of a wall chosen from the list of things begins as a rectangle. */
        private fun plain(what: String?): Map<String, JsonElement>? = if (what == ZONE) mapOf("zoneShape" to JsonPrimitive("RECT")) else null

        /** The far end of a thing drawn from end to end, in the model's frame. */
        private fun ends(at: Vec3): Map<String, JsonElement> = at.model().let { mapOf("x2" to JsonPrimitive(EditNumbers.clean(it.x)), "z2" to JsonPrimitive(EditNumbers.clean(it.z))) }
    }
}

/** How the house lies under the hand while it is edited. */
internal enum class Seen { SKETCH, ABOVE, WHOLE }

/** What of a house that is not built yet is still to be approved: everything, or only its front and its roof. */
internal enum class Draft { PLANS, FRONT }

/** A point of the picture as the model says it: the one conversion there is, which is its own way back. */
internal fun Vec3.model(): BundleVec3 = ModelFrame.point(x, y, z).let { BundleVec3(it.x, it.y, it.z) }
