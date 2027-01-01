package com.buildplan.preview

import androidx.compose.ui.geometry.Offset
import com.buildplan.preview.edit.*
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.BundleVec3
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.ui.edit.AddKind
import com.buildplan.preview.ui.edit.EditPage
import com.buildplan.preview.ui.edit.EditPick
import com.buildplan.preview.ui.edit.EditSession
import com.buildplan.preview.ui.edit.EditSpot
import com.buildplan.preview.ui.edit.EditTab
import com.buildplan.preview.ui.edit.EditWord
import com.buildplan.preview.ui.edit.Gizmo
import com.buildplan.preview.ui.edit.GizmoMode
import com.buildplan.preview.ui.edit.PullTick
import com.buildplan.preview.ui.edit.Sight
import com.buildplan.preview.ui.edit.pagesOf
import com.buildplan.preview.ui.edit.model
import com.buildplan.preview.ui.edit.number
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

/** An engine that answers what the test says, when the test says it. */
internal class ScriptedEditor : HouseEditor {
    override val status = MutableStateFlow<EditorStatus>(EditorStatus.Ready(EditState()))
    val sheets = HashMap<String, EditSheet>()
    val asked = ArrayList<Edit>()
    val done = ArrayList<Edit>()
    var refuse: (Edit) -> EditRefusal? = { null }
    var goes: List<String> = emptyList()
    var plot = listOf("TERRACE", "WALL")
    var lines = listOf(0.0, 0.0, 1.0, 1.0, 0.0, 2.0)
    /** Held back until completed; then every answer waits for it. */
    var gate: CompletableDeferred<Unit>? = null
    var previewGate: CompletableDeferred<Unit>? = null
    var next: (EditState) -> EditState = { it }
    /** The plans asked for: null for the house as it stands. */
    val drawn = ArrayList<Edit?>()
    var plan: com.buildplan.preview.edit.DrawnPlan? = null
    var told: com.buildplan.preview.edit.HouseChanges? = null
    override suspend fun plan(edit: Edit?, delivered: Boolean): com.buildplan.preview.edit.DrawnPlan? {
        if (!delivered) drawn += edit
        return if (edit != null && refuse(edit) != null) null else plan
    }
    override suspend fun changes() = told
    private var state = EditState()

    override fun open(scene: ModelScene) = Unit
    override fun close() { status.value = EditorStatus.Closed }
    /** What a finger on a thing of parts has in hand there. */
    var parts: (String, BundleVec3) -> String? = { _, _ -> null }
    /** What was asked about, where, and whether to paint it. */
    val looked = ArrayList<Triple<String, BundleVec3?, Boolean>>()
    override suspend fun inspect(target: String, at: BundleVec3?, paint: Boolean): EditSheet? { looked += Triple(target, at, paint); return sheets[at?.let { parts(target, it) } ?: target] }
    override suspend fun additions() = plot
    /** Asked for whoever looks from above. */
    val above = ArrayList<Edit>()
    override suspend fun preview(edit: Edit, storey: String?): EditPreview? {
        val whole = storey == com.buildplan.preview.edit.HouseEditor.WHOLE
        if (storey != null && !whole) above += edit else asked += edit
        previewGate?.await()
        if (storey != null && !whole) return refuse(edit)?.let { EditPreview(refusal = it) } ?: EditPreview(plan = plan,
            moved = listOfNotNull(edit.values?.get("push")?.let { com.buildplan.preview.edit.EditMoved(edit.target!!, listOf(0, 0, (it.jsonPrimitive.double * 1000).toInt())) }))
        refuse(edit)?.let { return EditPreview(refusal = it) }
        return EditPreview(lines = lines, hidden = if (edit.type == "REMOVE") goes + edit.target!! else emptyList())
    }
    override suspend fun apply(edit: Edit): EditOutcome {
        gate?.await()
        refuse(edit)?.let { return EditOutcome.Refused(it) }
        done += edit
        edit.target?.let { t -> sheets[t] }?.let { s ->
            edit.values?.let { v -> sheets[s.target] = s.copy(params = s.params.map { p -> v[p.key]?.let { p.copy(value = it.jsonPrimitive) } ?: p }) }
            if (edit.type == "REMOVE") sheets.remove(s.target)
        }
        return grow(EditState(removed = if (edit.type == "REMOVE") goes + edit.target!! else emptyList()))
    }
    private fun grow(s: EditState): EditOutcome {
        state = next(s.copy(revision = state.revision + 1, canUndo = true))
        status.value = EditorStatus.Ready(state)
        return EditOutcome.Done(state)
    }
    override suspend fun undo() = grow(EditState())
    override suspend fun redo() = grow(EditState())
    override suspend fun reset() = grow(EditState())

    companion object {
        fun length(key: String, value: Double, min: Double = 0.4, max: Double = 6.0, group: String = "SIZE") =
            EditParam(key, group, "LENGTH", JsonPrimitive(value), min, max, 0.05)
        fun side(key: String, param: String, at: BundleVec3 = BundleVec3(), axis: BundleVec3 = BundleVec3(x = 1.0), min: Double = 0.4, max: Double = 6.0) =
            EditHandle(key, "SIDE", at, listOf(EditAxis(param, axis, 1.0, min, max, 0.01)))
    }
}

/** The visit to the house editor, without a screen and without an engine. */
class HouseEditSessionTest {
    private val engine = ScriptedEditor().apply {
        sheets["window"] = EditSheet("window", "WINDOW", params = listOf(ScriptedEditor.length("width", 1.2), ScriptedEditor.length("sill", 0.9, 0.0, 2.0, "PLACE")),
            handles = listOf(ScriptedEditor.side("right", "width")), actions = listOf(EditAction("REMOVE")))
        sheets["wall"] = EditSheet("wall", "WALL", params = listOf(ScriptedEditor.length("length", 8.0, max = 20.0)), additions = listOf("WINDOW", "DOOR"))
    }
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())
    private val hosts = mapOf("window" to listOf("wall", "ground"), "glass" to listOf("window", "wall"), "wall" to listOf("ground"))
    private val session = EditSession(engine, scope, { hosts[it].orEmpty() }, Dispatchers.Unconfined)
    /** A metre is a hundred pixels to the right, wherever. */
    private val sight = Sight { Offset((it.x * 100).toFloat(), (-it.y * 100).toFloat()) }
    private val at = Offset(300f, 300f)

    private fun grab() = session.grab("right", at, sight, Vec3(0.0, 0.0, 10.0), 1f)
    private fun pull(px: Float) = session.pull(at + Offset(px, 0f))
    private val width get() = session.param("width")?.number

    @Test fun theSameSpotAgainGoesOnToWhatHoldsIt() {
        val ids = listOf("window", "wall", "ground")
        session.touch(at, ids, 20f)
        assertEquals("window", session.chosen)
        session.touch(at + Offset(5f, 5f), ids, 20f)
        assertEquals("wall", session.chosen)
        // The storey has no sheet: round again to the first.
        session.touch(at, ids, 20f)
        assertEquals("window", session.chosen)
        session.touch(at + Offset(200f, 0f), listOf("wall", "window"), 20f)
        assertEquals("wall", session.chosen)
        session.touch(at + Offset(400f, 0f), emptyList(), 20f)
        assertNull(session.chosen)
    }

    /** OWNER (1434): "jak wybierzesz edytuj materiały i po naciśnięciu elementu do wyboru kolor i materiał". */
    @Test fun inMaterialsATouchTakesWhatAThingIsMadeOf() {
        fun look(key: String, type: String, value: String, vararg options: String) = com.buildplan.preview.edit.EditParam(key, "LOOK", type, JsonPrimitive(value), options = options.toList())
        engine.sheets["front"] = EditSheet("front", "WALL", params = listOf(ScriptedEditor.length("length", 8.0, max = 20.0), look("colour", "COLOUR", "#e8e4dc"),
            look("finish", "CHOICE", "RENDER", "RENDER", "BRICK"), look("scope", "CHOICE", "PLANE:front:OUTER", "PLANE:front:OUTER", "SIDE:front:OUTER", "ALL")), handles = listOf(ScriptedEditor.side("end", "length")))
        session.paintHouse(true)
        // What has neither a colour nor a material is passed over.
        val spot = com.buildplan.preview.math.Vec3(1.0, 2.0, 3.0)
        session.touch(at, listOf("front"), 20f, part = spot)
        assertEquals("front", session.chosen)
        assertEquals(Triple("front", spot.model(), true), engine.looked.last())
        session.touch(at + Offset(300f, 0f), listOf("window", "front"), 20f)
        assertEquals("front", session.chosen)
        assertEquals(listOf(com.buildplan.preview.ui.edit.EditTab.LOOK), session.tabs)
        assertTrue("nothing to pull", session.grips.isEmpty())
        session.set("finish", JsonPrimitive("BRICK"))
        // OWNER (1435): "jedna płaszczyzna razem jako jedno malowanie" – the surface is painted, whatever it is made of.
        assertEquals(mapOf("finish" to JsonPrimitive("BRICK"), "scope" to JsonPrimitive("PLANE:front:OUTER")), engine.done.last().values)
        // How far it goes changes nothing by itself, and stays.
        val before = engine.done.size
        session.set("scope", JsonPrimitive("SIDE:front:OUTER"))
        assertEquals(before, engine.done.size)
        assertEquals("SIDE:front:OUTER", session.shown(session.param("scope")!!).value!!.content)
        session.set("colour", JsonPrimitive("#a5563c"))
        assertEquals(mapOf("colour" to JsonPrimitive("#a5563c"), "scope" to JsonPrimitive("SIDE:front:OUTER")), engine.done.last().values)
        assertTrue(session.back()); assertTrue(session.painting)
        assertTrue(session.back()); assertTrue(!session.painting)
    }

    /** OWNER (1435): "opcje po przytrzymaniu ścian na rozdział ścian w wybranym kształcie i miejscu". */
    @Test fun aPartOfAWallIsSetOffWhereItWasHeld() {
        engine.sheets["front"] = EditSheet("front", "WALL", params = listOf(ScriptedEditor.length("length", 8.0, max = 20.0)))
        val spot = com.buildplan.preview.math.Vec3(1.0, 2.0, 3.0)
        session.choose("front", spot)
        session.shapes()
        assertEquals(com.buildplan.preview.ui.edit.EditPage.Shapes, session.page)
        assertTrue(session.back())
        assertEquals("front", session.chosen)
        session.shapes()
        session.setOff("ARCH")
        val e = engine.done.last()
        assertEquals(listOf("ADD", "FACADE_ZONE", "front", spot.model(), mapOf("zoneShape" to JsonPrimitive("ARCH"))), listOf(e.type, e.what, e.host, e.at, e.values))
        assertEquals(com.buildplan.preview.ui.edit.EditPage.Sheet, session.page)
    }

    private fun lying(): EditSession {
        engine.plan = com.buildplan.preview.edit.DrawnPlan(listOf(com.buildplan.preview.edit.DrawnLevel("low"), com.buildplan.preview.edit.DrawnLevel("ground", rooms = listOf(com.buildplan.preview.edit.DrawnRoom("room", polygon = emptyList(), at = com.buildplan.preview.edit.DrawnPoint(0.0, 0.0))))))
        engine.sheets["room"] = EditSheet("room", "ROOM", params = listOf(ScriptedEditor.length("width", 4.0, max = 9.0)), handles = listOf(ScriptedEditor.side("sideMaxX", "edgeMaxX", min = -2.0, max = 3.0)))
        session.lie(true)
        kotlinx.coroutines.runBlocking { session.unroll() }
        return session
    }

    @Test fun fromAboveAPullAsksForTheStoreyAndTheHouseIsChangedOnce() {
        lying()
        assertEquals("the first storey with something on it", "ground", session.storey)
        session.choose("room")
        assertEquals(listOf("sideMaxX"), session.handles.map { it.key })
        assertTrue(session.grab("sideMaxX", at, sight, Vec3(0.0, 100.0, 0.0), 1f))
        session.pull(at + Offset(50f, 0f))
        assertNotNull(session.ghost)
        assertTrue("no lines over the house", engine.asked.isEmpty())
        assertEquals("the room says how wide it comes out", "width", session.hold!!.read.single().param)
        session.letGo()
        assertEquals(0.5, engine.done.single().values!!.getValue("edgeMaxX").jsonPrimitive.double, 1e-9)
        assertNull("the plan itself has it now", session.ghost)
        assertNull("the plan was read again after the change", engine.drawn.last())
    }

    /** The wall of the owner's bathroom: it runs along x, and goes across, −0.1 … 1.75 m. A metre is a hundred pixels. */
    private fun wallAbove(): Sight {
        lying()
        engine.sheets["partition"] = EditSheet("partition", "PARTITION", params = listOf(ScriptedEditor.length("length", 2.98), ScriptedEditor.length("push", 0.0, -0.1, 1.75)), handles = listOf(
            EditHandle("push", "MOVE", BundleVec3(1.0, 2.5, 1.0), listOf(EditAxis("push", BundleVec3(z = 1.0), 1.0, -0.1, 1.75, 0.01))),
            ScriptedEditor.side("start", "offsetStart"), ScriptedEditor.side("end", "offsetEnd")))
        session.choose("partition")
        return Sight { Offset((it.x * 100).toFloat(), (it.z * 100).toFloat()) }
    }
    private fun down(px: Float, ms: Long) = session.pull(at + Offset(0f, px), ms)

    @Test fun aWallGoesWithTheFingerAcrossItself() {
        val plan = wallAbove()
        assertEquals("the wall itself is taken, not its end", "push", com.buildplan.preview.ui.edit.FlatHandles.carrier(session.handles)!!.key)
        engine.previewGate = CompletableDeferred()
        assertTrue(session.grab("push", at, plan, Vec3(0.0, 60.0, 0.0), 1f))
        assertEquals("before the engine has said anything", "partition", session.live!!.carried)
        // The picture's floor runs down as the model's z runs up.
        for (i in 1..50) down(-i.toFloat(), i * 8L)
        assertEquals("one to one, however slowly", -0.5, session.gone.z, 0.011)
        assertEquals(session.gone.z, session.live!!.place("partition", session.gone).z, 1e-9)
        engine.previewGate!!.complete(Unit)
        assertEquals("answered, it stands where it stood", -0.5, session.live!!.place("partition", session.gone).z, 0.011)
        session.letGo()
        assertEquals(0.5, engine.done.single().values!!.getValue("push").jsonPrimitive.double, 0.011)
        assertNull(session.live)
    }

    @Test fun whereItCannotGoTheWallWaitsAtTheLastGoodPlaceAndStaysThere() {
        val plan = wallAbove()
        // A door is in the way, from half a metre on to seventy centimetres.
        engine.refuse = { e -> e.values?.get("push")?.jsonPrimitive?.double?.let { if (it > 0.505 && it < 0.695) EditRefusal("NO_ROOM", "door") else null } }
        session.grab("push", at, plan, Vec3(0.0, 60.0, 0.0), 1f)
        for (i in 1..60) down(-i.toFloat(), i * 8L)
        assertTrue(session.blocked)
        assertEquals("NO_ROOM", session.why!!.code)
        assertEquals(-0.5, session.live!!.place("partition", session.gone).z, 0.011)
        down(-90f, 600)
        assertFalse("past the door it goes on", session.blocked)
        assertEquals(-0.9, session.gone.z, 0.011)
        down(-60f, 620)
        assertTrue(session.blocked)
        session.letGo()
        assertEquals("the last place it could stand", 0.9, engine.done.single().values!!.getValue("push").jsonPrimitive.double, 0.011)
        assertNull(session.said?.word as? EditWord.Refused)
    }

    @Test fun theEndsAndTheRestComeWhenAskedForAndGoWithTheThing() {
        wallAbove()
        session.showEnds(true)
        assertTrue(session.back())
        assertFalse(session.ends)
        assertEquals("partition", session.chosen)
        session.showMore(true)
        session.choose("room")
        assertFalse(session.more)
    }

    @Test fun aWallIsDrawnWithOneStroke() {
        lying()
        session.offer()
        assertEquals(EditSession.ON_PLAN, (session.page as EditPage.Add).here)
        session.add("PARTITION")
        session.hover(EditSpot("room", Vec3(3.0, 0.0, 0.0)), Vec3(0.0, 0.0, 0.0))
        assertEquals("ADD", engine.above.last().type)
        session.draw(EditSpot("room", Vec3(0.0, 0.0, 0.0)), EditSpot("room", Vec3(3.0, 0.0, 0.0)))
        val e = engine.done.single()
        assertEquals(3.0, e.values!!.getValue("x2").jsonPrimitive.double, 1e-9)
        assertEquals(EditPage.Sheet, session.page)
        assertNull(session.ghost)
    }

    @Test fun whereNothingFitsTheFingerIsToldAndTheHouseStays() {
        lying()
        engine.refuse = { EditRefusal("NO_ROOM") }
        session.add("DOOR")
        session.hover(EditSpot("wall", Vec3(1.0, 1.0, 0.0)))
        assertTrue(session.blocked)
        session.unhover()
        assertFalse(session.blocked)
        session.place(listOf(EditSpot("wall", Vec3(1.0, 1.0, 0.0))))
        assertTrue(engine.done.isEmpty())
        assertTrue("another touch may do", session.page is EditPage.Place)
    }

    @Test fun theChangesAreAskedForAndLeftAgain() {
        engine.told = com.buildplan.preview.edit.HouseChanges(checks = listOf("ROOF"))
        session.tell()
        assertEquals(EditPage.Changes, session.page)
        assertEquals(listOf("ROOF"), session.changes!!.checks)
        assertTrue(session.back())
        assertEquals(EditPage.Sheet, session.page)
    }

    @Test fun whatCannotBeEditedGivesWayToWhatHoldsIt() {
        session.choose("glass")
        assertEquals("window", session.chosen)
        session.choose("nothing")
        assertEquals(EditWord.NotEditable, session.said?.word)
    }

    @Test fun aThingTouchedWhileTheEngineStartsIsTakenOnceItIsUp() {
        engine.status.value = EditorStatus.Opening
        session.choose("window")
        assertEquals("window", session.chosen)
        assertNull(session.sheet)
        engine.status.value = EditorStatus.Ready(EditState())
        assertEquals("window", session.sheet?.target)
    }

    @Test fun aPullAsksOneQuestionAtATimeAndSetsTheLast() {
        session.choose("window")
        assertTrue(grab())
        val gate = CompletableDeferred<Unit>().also { engine.previewGate = it }
        for (px in 1..40) pull(px * 2f)
        assertEquals("one on its way, the rest wait", 1, engine.asked.size)
        gate.complete(Unit)
        assertEquals("then only the newest", 2, engine.asked.size)
        assertEquals(2.0, engine.asked.last().values!!.getValue("width").jsonPrimitive.double, 1e-9)
        assertNotNull(session.lines)
        assertEquals("the model's z is the picture's −z", -1f, session.lines!!.at[2], 0f)
        session.letGo()
        assertEquals(1, engine.done.size)
        assertEquals(2.0, width!!, 1e-9)
        assertNull(session.hold)
        assertNull(session.settling)
        assertNull(session.lines)
    }

    @Test fun onTheHouseTooAPullPastWhatItTakesEndsAtTheLastGoodPlace() {
        session.choose("window")
        engine.refuse = { e -> if (e.values!!.getValue("width").jsonPrimitive.double > 1.605) EditRefusal("NO_ROOM", "door") else null }
        grab()
        for (px in 1..35) pull(px * 2f)
        assertTrue(session.blocked)
        assertEquals("NO_ROOM", session.why!!.code)
        assertNotNull("the house stays as it was at that place", session.live)
        session.letGo()
        assertEquals(1.6, engine.done.single().values!!.getValue("width").jsonPrimitive.double, 0.021)
        assertNull(session.live)
    }

    @Test fun aPullLetGoBeforeAnyAnswerIsNotLost() {
        session.choose("window")
        engine.previewGate = CompletableDeferred()
        grab(); pull(50f); session.letGo()
        assertEquals(1.7, width!!, 1e-9)
    }

    @Test fun aQuestionOvertakenByTheLiftIsNoRefusal() {
        session.choose("window")
        grab(); pull(50f)
        // The last question is still open when the finger lifts; the engine is busy with the house and leaves it.
        engine.previewGate = CompletableDeferred()
        engine.gate = CompletableDeferred()
        pull(80f)
        session.letGo()
        engine.refuse = { e -> if (engine.asked.last() == e) EditRefusal("BUSY") else null }
        engine.previewGate!!.complete(Unit)
        assertFalse("the lines that promise the change do not turn to a warning", session.blocked)
        engine.refuse = { null }
        engine.gate!!.complete(Unit)
        assertEquals(2.0, width!!, 1e-9)
    }

    @Test fun aRefusalSpringsBackAndSaysWhy() {
        session.choose("window")
        engine.refuse = { EditRefusal("NO_ROOM") }
        grab(); pull(80f)
        assertTrue(session.blocked)
        session.letGo()
        assertEquals("right", session.refused?.handle?.key)
        val word = session.said!!.word as EditWord.Refused
        assertEquals("NO_ROOM", word.refusal.code)
        assertEquals("right", word.handle)
        assertEquals(1.2, width!!, 1e-9)
        assertNull(session.lines)
        session.returned()
        assertNull(session.refused)
    }

    @Test fun aHandleTakenWhileTheHouseChangesGoesOnOverTheNewOne() {
        session.choose("window")
        grab(); pull(50f)
        val gate = CompletableDeferred<Unit>().also { engine.gate = it }
        session.letGo()
        assertTrue(session.working)
        assertEquals("right", session.settling?.handle?.key)
        // The finger is back before the house is: 30 cm more.
        assertTrue(grab()); pull(30f)
        gate.complete(Unit)
        assertEquals(1.7, width!!, 1e-9)
        assertEquals("over the new house", 2.0, session.hold!!.places[0].value, 1e-9)
        session.letGo()
        assertEquals(2.0, width!!, 1e-9)
        assertEquals(2, engine.done.size)
    }

    @Test fun aSecondPullLetGoWhileTheFirstIsOnItsWayIsAddedToIt() {
        session.choose("window")
        val gate = CompletableDeferred<Unit>().also { engine.gate = it }
        grab(); pull(50f); session.letGo()
        grab(); pull(30f); session.letGo()
        gate.complete(Unit)
        assertEquals(2.0, width!!, 1e-9)
    }

    @Test fun aPullThatEndsWhereItBeganChangesNothing() {
        session.choose("window")
        grab(); pull(50f); pull(0f); session.letGo()
        assertTrue(engine.done.isEmpty())
        assertNull(session.settling)
        grab(); pull(50f); session.cancelPull()
        assertTrue(engine.done.isEmpty())
        assertNull(session.lines)
    }

    @Test fun theLimitIsFeltOnce() {
        session.choose("window")
        grab()
        assertEquals(PullTick.STEP, pull(100f))
        assertEquals(PullTick.LIMIT, pull(900f))
        assertEquals(PullTick.NONE, pull(950f))
        session.letGo()
        assertEquals(6.0, width!!, 0.0)
    }

    @Test fun quickTapsAreOneChange() {
        session.choose("window")
        repeat(4) { session.step("width", true) }
        assertTrue("nothing is built for each tap", engine.done.isEmpty())
        assertEquals(1.4, session.shown(session.param("width")!!).number!!, 1e-9)
        Thread.sleep(EditSession.TAPS_MS + 250)
        assertEquals(1, engine.done.size)
        assertEquals(1.4, width!!, 1e-9)
        assertTrue(session.pending.isEmpty())
        // What was tapped goes to the house before anything else happens to it.
        session.step("width", false)
        session.undo()
        assertEquals(2, engine.done.size)
    }

    @Test fun aTapAtTheLimitSaysTheLimit() {
        engine.sheets["window"] = engine.sheets.getValue("window").let { it.copy(params = listOf(ScriptedEditor.length("width", 6.0))) }
        session.choose("window")
        session.step("width", true)
        assertEquals(6.0, (session.said!!.word as EditWord.Refused).refusal.limit!!, 0.0)
        assertTrue(engine.done.isEmpty())
    }

    @Test fun aWindowGoesAtOnceAWallWithWindowsAsks() {
        session.choose("window")
        session.remove()
        assertEquals("REMOVE", engine.done.single().type)
        assertEquals(EditWord.Removed, session.said?.word)
        assertNull(session.chosen)
        session.choose("wall")
        engine.goes = listOf("window", "hole")
        session.remove { ids -> ids - "hole" }
        assertEquals(EditPage.Goes("wall", listOf("window")), session.page)
        assertEquals(1, engine.done.size)
        assertTrue("one step back keeps it", session.back())
        assertEquals("wall", session.chosen)
        session.remove { it }
        session.removeNow("wall")
        assertEquals(2, engine.done.size)
    }

    @Test fun withNothingInHandAllThatAHouseCarriesIsOffered() {
        session.offer()
        assertEquals(EditPage.Add(EditSession.ON_HOUSE, listOf("TERRACE", "WALL")), session.page)
    }

    @Test fun aThingIsAddedWhereTheFingerSaysAndTakenInHand() {
        session.choose("wall")
        session.offer()
        assertEquals(EditPage.Add(listOf("WINDOW", "DOOR"), listOf("TERRACE", "WALL")), session.page)
        session.add("DOOR")
        engine.sheets["door-1"] = EditSheet("door-1", "DOOR")
        engine.next = { it.copy(select = "door-1") }
        // The window stands before the wall; the wall in hand is what is meant.
        session.place(listOf(EditSpot("window", Vec3(1.0, 1.0, 1.0)), EditSpot("wall", Vec3(1.0, 1.0, 2.0))))
        val add = engine.done.single()
        assertEquals("wall", add.host)
        assertEquals(BundleVec3(1.0, 1.0, -2.0), add.at)
        assertEquals("door-1", session.chosen)
        assertEquals(EditPage.Sheet, session.page)
    }

    @Test fun aPlaceThatWouldNotDoKeepsTheThingInHandAndTriesWhatHoldsIt() {
        session.add("WINDOW")
        engine.refuse = { e -> if (e.host == "wall") null else EditRefusal(if (e.host == null) "NOT_EDITABLE" else "OVERLAPS") }
        session.place(listOf(EditSpot("window", Vec3.ZERO)))
        assertEquals("OVERLAPS", (session.said!!.word as EditWord.Refused).refusal.code)
        assertEquals(EditPage.Place("WINDOW"), session.page)
        session.place(listOf(EditSpot("window", Vec3.ZERO), EditSpot("wall", Vec3.ZERO)))
        assertEquals("wall", engine.done.single().host)
    }

    @Test fun aWallIsDrawnFromEndToEnd() {
        session.add("PARTITION")
        session.place(listOf(EditSpot(null, Vec3(1.0, 0.0, -2.0))))
        assertTrue(engine.done.isEmpty())
        assertTrue("back takes the start back", session.back())
        session.place(listOf(EditSpot(null, Vec3(1.0, 0.0, -2.0))))
        session.place(listOf(EditSpot(null, Vec3(4.0, 0.0, -2.0))))
        val e = engine.done.single()
        assertEquals(BundleVec3(1.0, 0.0, 2.0), e.at)
        assertEquals(4.0, e.values!!.getValue("x2").jsonPrimitive.double, 0.0)
        assertEquals(2.0, e.values!!.getValue("z2").jsonPrimitive.double, 0.0)
    }

    @Test fun aWallThatCannotEndThereKeepsItsBeginning() {
        session.add("PARTITION")
        session.place(listOf(EditSpot(null, Vec3(1.0, 0.0, -2.0))))
        engine.refuse = { EditRefusal("WALLS_WOULD_CROSS") }
        session.place(listOf(EditSpot(null, Vec3(9.0, 0.0, -2.0))))
        assertEquals(Vec3(1.0, 0.0, -2.0), (session.page as EditPage.Place).start)
        engine.refuse = { null }
        session.place(listOf(EditSpot(null, Vec3(4.0, 0.0, -2.0))))
        assertEquals(BundleVec3(1.0, 0.0, 2.0), engine.done.single().at)
    }

    /** OWNER (1441): "dotknąć trójkąt powstały pod elewacją" and two sides at once. */
    @Test fun theSideThatWasTouchedIsPulledByItselfAndATilePullsTwo() {
        engine.sheets["leg"] = EditSheet("leg", "FRAME_LEG", params = listOf(ScriptedEditor.length("width", 0.6, 0.2, 2.0), ScriptedEditor.length("offsetBottom", 0.0, -1.0, 3.0)),
            handles = listOf(EditHandle("inner", "SIDE", BundleVec3(1.0, 1.0, 0.0), listOf(EditAxis("width", BundleVec3(1.0, 0.0, 0.0), 1.0, 0.2, 2.0, 0.01))),
                EditHandle("under", "SIDE", BundleVec3(0.5, 0.0, 0.0), listOf(EditAxis("offsetBottom", BundleVec3(0.0, -1.0, 0.0), 1.0, -1.0, 3.0, 0.01)))))
        session.touch(Offset(5f, 5f), listOf("leg"), 20f, ray = com.buildplan.preview.camera.TapRay.Ray(Vec3(0.0, -3.0, 0.0), Vec3.UP))
        assertNotNull(session.aimed)
        session.use(GizmoMode.SIZE)
        assertTrue(session.handles.any { it.key == "inner&under" })
        session.faced(com.buildplan.preview.ui.edit.FlatFace("leg", Vec3(0.3, 0.0, 0.0), Vec3.UP * -1.0, emptyList(), emptyList()))
        assertEquals("face|under", session.handles.last().key)
        assertTrue(session.grab("face|under", Offset.Zero, sight, Vec3(0.0, 0.0, 9.0), 1f))
        session.pull(Offset(0f, 60f))
        val by = session.hold!!.values().getValue("offsetBottom")
        assertTrue("$by", by > 0)
        session.letGo()
        assertEquals(setOf("offsetBottom"), engine.done.last().values!!.keys)
        assertEquals("the side is looked for where it was pulled to", -by, session.faceGone.y, 1e-6)
        assertTrue(session.grab("inner&under", Offset.Zero, sight, Vec3(0.0, 0.0, 9.0), 1f))
        session.pull(Offset(40f, 60f))
        session.letGo()
        assertEquals(setOf("width", "offsetBottom"), engine.done.last().values!!.keys)
        session.choose("leg")
        assertNull("taken by its name it has no side in hand", session.face)
    }

    @Test fun aSlopeHasTwoGizmosAndAThingCarriedAnArrowForEachWay() {
        val across = listOf(EditAxis("slide", BundleVec3(0.8, 0.6, 0.0), 1.0, -1.0, 1.0, 0.05), EditAxis("across", BundleVec3(-0.6, 0.8, 0.0), 1.0, -1.0, 1.0, 0.05))
        val level = listOf(EditAxis("offset", BundleVec3(1.0, 0.0, 0.0), 1.0, 0.0, 3.0, 0.05), EditAxis("sill", BundleVec3(0.0, 1.0, 0.0), 1.0, 0.0, 2.0, 0.05))
        engine.sheets["raked"] = EditSheet("raked", "WINDOW", params = listOf(ScriptedEditor.length("offset", 1.0, 0.0, 3.0), ScriptedEditor.length("sill", 0.5, 0.0, 2.0), ScriptedEditor.length("slide", 0.0, -1.0, 1.0), ScriptedEditor.length("across", 0.0, -1.0, 1.0)),
            handles = listOf(EditHandle("move", "MOVE", BundleVec3(), level, "WORLD"), EditHandle("move-local", "MOVE", BundleVec3(), across, "LOCAL"), ScriptedEditor.side("end", "width")))
        session.choose("raked")
        assertTrue(session.sloped)
        assertEquals(listOf("move-local", "move-local:slide", "move-local:across"), session.handles.map { it.key }.filter { Gizmo.BOTH !in it })
        assertSame("one list while nothing changes: the drawing keeps its places by it", session.handles, session.handles)
        assertTrue(session.grab("move-local:slide", Offset(0f, 0f), sight, Vec3(0.0, 0.0, 9.0), 1f))
        session.pull(Offset(40f, -10f))
        session.letGo()
        assertEquals("one way only", setOf("slide"), engine.done.single().values!!.keys)
        session.turnGizmo(false)
        assertEquals(listOf("move", "move:offset", "move:sill"), session.handles.map { it.key }.filter { Gizmo.BOTH !in it })
        session.use(GizmoMode.SIZE)
        assertEquals("the sides are another tool", listOf("end"), session.handles.map { it.key })
        session.use(GizmoMode.TURN)
        assertEquals("what cannot be done is not chosen", GizmoMode.SIZE, session.mode)
        assertEquals(EditWord.Frame(false), session.said!!.word)
    }

    /** 1436: the outline of a side is drawn for whoever stands before it, and of a roof for the slope that is seen. */
    @Test fun anOutlineIsSeenFromTheSideItIsToldFor() {
        // As the engine tells a wall that looks along +z of the model: along its foot from the right, and back along its top.
        val wall = listOf(BundleVec3(x = 9.0), BundleVec3(), BundleVec3(y = 3.0), BundleVec3(x = 9.0, y = 3.0))
        val o = com.buildplan.preview.ui.edit.outlineOf(listOf(wall))
        fun seen(z: Double) = (0 until o.count).all { o.faces(com.buildplan.preview.scene.ModelFrame.point(4.0, 1.0, z), it) }
        assertTrue("from outside", seen(20.0))
        assertFalse("from behind", seen(-20.0))
    }

    /** 1436: a band is met first, and it is the wall it lies in that is painted, by the point the finger is on. */
    @Test fun paintAsksForWhateverIsTouchedByThePointUnderTheFinger() {
        val line = listOf(listOf(BundleVec3(), BundleVec3(x = 9.0), BundleVec3(x = 9.0, y = 3.0)))
        engine.sheets["side"] = EditSheet("side", "WALL", params = listOf(EditParam("colour", "LOOK", "COLOUR", JsonPrimitive("#ffffff"))), actions = listOf(EditAction("PART")), outline = line)
        engine.parts = { id, _ -> "side".takeIf { id == "band" || id == "face:pillar" } }
        session.paintHouse(true)
        val on = Vec3(1.0, 2.0, 3.0)
        for ((n, id) in listOf("band", "face:pillar").withIndex()) {
            session.touch(Offset(100f + 300f * n, 100f), listOf("ground", id), 20f, spots = { if (it == id) on else null })
            assertEquals(id, "side", session.chosen)
            assertEquals(line, session.sheet!!.outline)
            assertEquals(Triple(id, on.model(), true), engine.looked.last())
        }
        assertTrue("it is called a wall and not a band", com.buildplan.preview.ui.edit.EditWords.isSurface(session.sheet!!))
        assertFalse(com.buildplan.preview.ui.edit.EditWords.isSurface(engine.sheets["window"]!!))
    }

    @Test fun aFingerOnAPartHasThePartAndTheNextTouchTheWhole() {
        fun of(id: String, kind: String) = EditSheet(id, kind, params = listOf(ScriptedEditor.length("width", 0.4, 0.2, 1.5)), handles = listOf(ScriptedEditor.side("s", "width")))
        engine.sheets["frame"] = of("frame", "GABLE_FRAME")
        engine.sheets["leg:end:frame"] = of("leg:end:frame", "FRAME_LEG")
        engine.parts = { id, at -> if (id == "frame" && at.x > 3) "leg:end:frame" else null }
        val at = Offset(100f, 100f)
        val leg = Vec3(4.0, 1.0, 0.0)
        val got = List(4) { session.touch(at, listOf("frame", "wall"), 40f, part = leg); session.chosen }
        assertEquals("the leg, the frame, what stands behind, the frame again", listOf("leg:end:frame", "frame", "wall", "frame"), got)
        session.touch(Offset(400f, 100f), listOf("frame", "wall"), 40f, part = Vec3(1.0, 5.0, 0.0))
        assertEquals("on the band it is the frame at once", "frame", session.chosen)
        session.touch(at, listOf("frame"), 40f, part = leg)
        session.touch(at, listOf("frame"), 40f, part = leg)
        assertEquals("frame", session.chosen)
        val nothing = ModelScene(key = "none", title = "", subtitle = "", bundle = com.buildplan.preview.scene.SceneBundle(generatedFrom = com.buildplan.preview.scene.BundleOrigin(modelId = "")),
            objects = emptyList(), levels = emptyList(), bounds = com.buildplan.preview.math.Bounds(Vec3.ZERO, Vec3.ZERO), materials = emptyMap())
        assertEquals("a part stands in its whole", listOf("frame"), EditPick.hosts("leg:end:frame", nothing).take(1))
        assertEquals("frame", EditPick.objectOf("leg:end:frame"))
    }

    @Test fun oneWordSaysWhatTheArrowsDoAndWhichNumbersStandUnderIt() {
        fun p(key: String, group: String, type: String = "LENGTH", options: List<String> = emptyList()) = EditParam(key, group, type, JsonPrimitive(1.0), 0.0, 3.0, 0.05, options)
        val turn = EditHandle("turn", "TURN", BundleVec3(), listOf(EditAxis("rotation", BundleVec3(0.0, -1.0, 0.0), 1.0, -90.0, 90.0, 1.0)))
        val sheet = EditSheet("post", "COLUMN", params = listOf(p("height", "SIZE"), p("offset", "PLACE"), p("distanceStart", "PLACE"), p("rotation", "PLACE"), p("section", "SHAPE", "CHOICE", listOf("SQUARE", "ROUND")), p("colour", "LOOK", "COLOUR"), p("odd", "UNHEARD"), EditParam("fixed", "SIZE", "LENGTH", JsonPrimitive(1.0), 1.0, 1.0), p("one", "LOOK", "CHOICE", listOf("ONLY"))),
            handles = listOf(ScriptedEditor.side("top", "height"), turn))
        fun keys(t: EditTab) = EditTab.params(sheet, t).map { it.key }
        assertEquals("the place along the wall is the distance under another name", listOf("distanceStart"), keys(EditTab.MOVE))
        assertEquals("what cannot be changed comes last", listOf("height", "fixed"), keys(EditTab.SIZE))
        assertEquals("nothing is lost", listOf("section", "odd"), keys(EditTab.SHAPE))
        assertEquals(listOf("rotation"), keys(EditTab.TURN))
        assertEquals("a choice of one is none", listOf("colour"), keys(EditTab.LOOK))
        val edges = listOf(p("offsetStart", "PLACE"), p("offsetEnd", "PLACE"))
        val sides = listOf(ScriptedEditor.side("start", "offsetStart"), ScriptedEditor.side("end", "offsetEnd"))
        assertEquals("a side that is dragged needs no number beside the width", listOf("width"),
            EditTab.params(EditSheet("window", "WINDOW", params = listOf(p("width", "SIZE")) + edges, handles = sides), EditTab.SIZE).map { it.key })
        assertEquals("a side with no width to change it by is a size", listOf("offsetStart", "offsetEnd"),
            EditTab.params(EditSheet("rail", "RAILING", params = edges, handles = sides), EditTab.SIZE).map { it.key })
        engine.sheets["post"] = sheet
        session.choose("post")
        assertEquals(EditTab.entries, session.tabs)
        session.open(EditTab.SIZE)
        assertEquals(listOf("top"), session.handles.map { it.key })
        session.open(EditTab.LOOK)
        assertEquals("nothing stands in front of what is being painted", emptyList<EditHandle>(), session.handles)
        engine.sheets["stone"] = EditSheet("stone", "OTHER", params = listOf(p("height", "SIZE")))
        session.choose("stone")
        assertEquals("what it has not got falls back", EditTab.SIZE, session.tab)
        session.choose("post")
        assertEquals("whoever paints goes on painting", EditTab.LOOK, session.tab)
        session.options("section")
        assertEquals(EditPage.Option("section"), session.page)
        assertTrue(session.back())
        assertEquals(EditPage.Sheet, session.page)
    }

    @Test fun nothingLiesBeyondTheEdgeOfTheGlass() {
        assertEquals("six stand at once", listOf(6), pagesOf(List(6) { it }, 6, 4).map { it.size })
        assertEquals("more are pages", listOf(4, 4, 4, 4), pagesOf(List(16) { it }, 6, 4).map { it.size })
        assertEquals("none is still a page", 1, pagesOf(emptyList<Int>(), 6, 4).size)
        val here = listOf("WINDOW", "DOOR", "SCREEN", "NEW_THING")
        val plot = listOf("WALL", "TERRACE", "ROOF", "COLUMN", "BEAM", "STEPS", "DOOR")
        val pages = AddKind.pages(here, plot, inHand = true)
        assertEquals("first what goes here", here, pages.first().second)
        assertEquals("then everything, once each", (here + plot).toSet(), pages.drop(1).flatMap { it.second }.also { assertEquals(it.size, it.toSet().size) }.toSet())
        assertTrue(pages.all { it.second.size <= AddKind.FEW })
        assertEquals("a few need no words over them", listOf(null to listOf("WALL", "ROOF")), AddKind.pages(emptyList(), listOf("WALL", "ROOF"), inHand = false))
    }

    @Test fun aWallIsCutWhereItIsTouched() {
        session.choose("wall")
        session.split()
        session.place(listOf(EditSpot("wall", Vec3(3.0, 1.0, 0.0))))
        assertEquals("SPLIT", engine.done.single().type)
        assertEquals(3.0, engine.done.single().at!!.x, 0.0)
    }

    @Test fun whatWentAlongIsSaidInOneLineTheMostSurprisingFirst() {
        session.choose("window")
        engine.next = { it.copy(notices = listOf(EditNotice("ROOF_FOLLOWED"), EditNotice("OPENINGS_REMOVED", count = 1), EditNotice("NEW_THING"))) }
        session.set("width", JsonPrimitive(2.0))
        assertEquals("OPENINGS_REMOVED", (session.said!!.word as EditWord.Told).notice.code)
        engine.next = { it.copy(notices = listOf(EditNotice("SNAPPED"), EditNotice("NEW_THING"))) }
        session.heard(session.said!!)
        session.set("width", JsonPrimitive(1.0))
        assertNull(session.said)
    }

    @Test fun aHandleMovedByWordsDoesWhatTheFingerWould() {
        engine.sheets["window"] = engine.sheets.getValue("window").let { it.copy(params = it.params + ScriptedEditor.length("offset", 2.0, 0.0, 9.0, "PLACE"),
            handles = listOf(EditHandle("left", "SIDE", BundleVec3(), listOf(EditAxis("offset", BundleVec3(x = 1.0), 1.0, 0.0, 3.0), EditAxis("width", BundleVec3(x = 1.0), -1.0, 0.4, 3.2))))) }
        session.choose("window")
        session.nudge("left", "width", true)
        session.nudge("left", "width", true)
        assertEquals(1.3, session.shown(session.param("width")!!).number!!, 1e-9)
        assertEquals(1.9, session.shown(session.param("offset")!!).number!!, 1e-9)
    }

    @Test fun anEndPulledOutIsReadAsTheLengthItGives() {
        engine.sheets["wall"] = engine.sheets.getValue("wall").copy(handles = listOf(ScriptedEditor.side("end", "offsetEnd", min = -2.0, max = 3.0)))
        session.choose("wall")
        assertTrue(session.grab("end", at, sight, Vec3(0.0, 0.0, 10.0), 1f))
        pull(35f)
        val read = session.reading("offsetEnd", session.hold!!.places[0].value)
        assertEquals("length", read.param)
        assertEquals("8,35 m", read.said.replace('\u00A0', ' '))
        session.letGo()
        assertEquals(0.35, engine.done.single().values!!.getValue("offsetEnd").jsonPrimitive.double, 1e-9)
        // By words the same, twice, though the wall has no such row.
        session.nudge("end", "offsetEnd", true); session.nudge("end", "offsetEnd", true)
        assertEquals(0.02, session.now("offsetEnd"), 1e-9)
        assertEquals("+35 cm", session.reading("push", 0.35).said.replace('\u00A0', ' '))
    }

    @Test fun aNumberTappedOnTheHouseIsTypedForThatEnd() {
        engine.sheets["wall"] = engine.sheets.getValue("wall").copy(handles = listOf(ScriptedEditor.side("end", "offsetEnd", min = -2.0, max = 3.0)))
        session.choose("wall")
        session.type("offsetEnd", "end")
        val page = session.page as EditPage.Keys
        val p = session.typing(page)!!
        assertEquals("length", p.key)
        assertEquals(8.0, p.number!!, 1e-9)
        assertEquals(6.0, p.min!!, 1e-9)
        assertEquals(11.0, p.max!!, 1e-9)
        session.home()
        session.enter(page, 8.6)
        assertEquals(0.6, engine.done.single().values!!.getValue("offsetEnd").jsonPrimitive.double, 1e-9)
        session.type("length")
        session.enter(session.page as EditPage.Keys, 7.25)
        assertEquals(7.25, engine.done.last().values!!.getValue("length").jsonPrimitive.double, 1e-9)
    }

    @Test fun theNumberStaysAMomentAndTheMagnetIsRemembered() {
        var kept: Boolean? = null
        val s = EditSession(engine, scope, { emptyList() }, Dispatchers.Unconfined, magnet = false, onMagnet = { kept = it })
        engine.sheets["window"] = engine.sheets.getValue("window").let { w -> w.copy(handles = listOf(w.handles[0].copy(axes = listOf(w.handles[0].axes[0].copy(guides = listOf(EditGuide(1.7, "CENTRE", "door"))))))) }
        s.choose("window")
        s.grab("right", at, sight, Vec3(0.0, 0.0, 10.0), 1f)
        s.pull(at + Offset(47f, 0f))
        assertTrue(s.caught.isEmpty())
        s.cancelPull()
        s.attract(true)
        assertEquals(true, kept)
        s.grab("right", at, sight, Vec3(0.0, 0.0, 10.0), 1f)
        assertEquals(PullTick.CAUGHT, s.pull(at + Offset(47f, 0f)))
        assertEquals("CENTRE", s.caught.single().code)
        s.letGo()
        assertTrue(s.caught.isEmpty())
        assertEquals("1,70 m", s.riding!!.read.single().said.replace('\u00A0', ' '))
        s.rodeOut(s.riding!!)
        assertNull(s.riding)
    }

    @Test fun theSameThingByAnotherOfItsPartsIsNotOfferedAgain() {
        val dormer = EditSheet("front", "DORMER", params = listOf(ScriptedEditor.length("width", 3.0)))
        engine.sheets["front"] = dormer
        engine.sheets["side"] = dormer.copy(target = "side")
        val ids = listOf("front", "side", "wall")
        session.touch(at, ids, 20f)
        session.touch(at, ids, 20f)
        assertEquals("wall", session.chosen)
    }

    @Test fun backGoesOneStepAtATime() {
        session.choose("window")
        session.type("width")
        assertTrue(session.back()); assertEquals(EditPage.Sheet, session.page)
        assertTrue(session.back()); assertNull(session.chosen)
        assertFalse(session.back())
    }

    @Test fun leavingSendsTheLastTapFirst() {
        session.choose("window")
        session.step("width", true)
        var closed = false
        session.close { closed = true; assertEquals(1, engine.done.size) }
        assertTrue(closed)
    }

    @Test fun theSecondOfAPairIsWhatIsTouchedNext() {
        engine.sheets["window"] = engine.sheets.getValue("window").copy(actions = listOf(EditAction("PAIR"), EditAction("REMOVE")))
        session.choose("window")
        session.twin()
        assertEquals(EditPage.Twin, session.page)
        // A wall is no window: what stands behind it is tried too, and the one that is alike has it.
        engine.refuse = { e -> EditRefusal("NOT_ALIKE").takeIf { e.type == "PAIR" && e.with == "wall" } }
        session.pair(listOf("wall"))
        assertEquals("still asking", EditPage.Twin, session.page)
        session.pair(listOf("window", "wall", "other"))
        assertEquals(EditPage.Sheet, session.page)
        assertEquals("window" to "other", engine.done.single().let { it.target to it.with })
        assertEquals("window", session.chosen)
        // Paired, the same word lets it go.
        engine.sheets["window"] = engine.sheets.getValue("window").copy(twin = "other")
        session.choose(null); session.choose("window")
        session.twin()
        assertEquals("window" to null, engine.done.last().let { it.target to it.with })
        assertEquals("PAIR", engine.done.last().type)
    }

    @Test fun theGlassPutDownStaysDownAndOnlyTheLookBringsItUp() {
        engine.sheets["window"] = engine.sheets.getValue("window").let { w -> w.copy(params = w.params + EditParam("frame", "LOOK", "COLOUR", JsonPrimitive("#333333"))) }
        var kept: Boolean? = null
        val s = EditSession(engine, scope, { emptyList() }, Dispatchers.Unconfined, onFold = { kept = it })
        s.choose("window")
        assertFalse(s.low)
        s.fold(true)
        assertTrue(s.low); assertEquals(true, kept)
        assertTrue(EditTab.LOOK in s.tabs)
        val first = s.tab!!
        s.open(EditTab.LOOK)
        assertFalse("colours are nothing but the glass", s.low); assertTrue(s.folded)
        s.open(first)
        assertTrue(s.low)
        // The word that is chosen, touched again, asks for what is under it.
        s.open(first)
        assertFalse(s.low); assertEquals(false, kept)
    }
}
