package com.buildplan.preview

import com.buildplan.preview.edit.*
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.ModelFrame
import com.buildplan.preview.ui.edit.EditPage
import com.buildplan.preview.ui.edit.EditSession
import com.buildplan.preview.ui.edit.EditWord
import com.buildplan.preview.ui.edit.Stretch
import com.buildplan.preview.ui.edit.WallParts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

/** A wall that others divide: a part of it goes, the rest stays. */
class WallPartTest {
    /** Seven metres along x from (1, 2), met by two walls. */
    private val run = EditRun(DrawnPoint(1.0, 2.0), DrawnPoint(1.0, 0.0), DrawnPoint(0.0, 0.1), 7.0, listOf(EditSpan(0.0, 2.0), EditSpan(2.1, 4.0), EditSpan(4.1, 7.0)))
    private val engine = ScriptedEditor().apply {
        sheets["wall"] = EditSheet("wall", "PARTITION", params = listOf(ScriptedEditor.length("length", 7.0, max = 20.0)), actions = listOf(EditAction("REMOVE")), run = run)
        sheets["short"] = sheets["wall"]!!.copy(target = "short", run = run.copy(length = 2.0, pieces = listOf(EditSpan(0.0, 2.0))))
        plan = DrawnPlan(listOf(DrawnLevel("ground", rooms = listOf(DrawnRoom("room", polygon = emptyList(), at = DrawnPoint(0.0, 0.0))))))
    }
    private val session = EditSession(engine, CoroutineScope(Dispatchers.Unconfined + Job()), { emptyList() }, Dispatchers.Unconfined).also { it.lie(true); runBlocking { it.unroll() } }
    private fun spot(t: Double) = Vec3(1.0 + t, 2.5, ModelFrame.z(2.05))
    private val part get() = (session.page as? EditPage.Part)?.part

    @Test fun `the part that was touched is the one that goes`() {
        session.touch(Offset(10f, 10f), listOf("wall"), 20f, spot(3.0))
        session.remove()
        assertEquals(Stretch(2.1, 4.0), part)
        assertEquals("nothing has gone yet", 0, engine.done.size)
        assertEquals(EditSpan(2.1, 4.0), engine.above.last().span)
        session.removePart()
        assertEquals(Edit.remove("wall", EditSpan(2.1, 4.0)), engine.done.single())
        assertEquals(EditPage.Sheet, session.page)
        assertEquals(EditWord.Removed, session.said?.word)
    }

    @Test fun `all of it still can go, and back leaves everything`() {
        session.touch(Offset(10f, 10f), listOf("wall"), 20f, spot(3.0))
        session.remove()
        assertTrue(session.back())
        assertEquals(EditPage.Sheet, session.page)
        assertEquals("wall", session.chosen)
        assertNull(session.ghost)
        session.remove()
        session.remove()
        assertEquals(Edit.remove("wall"), engine.done.single())
    }

    @Test fun `a wall in one piece goes at once`() {
        session.choose("short")
        session.remove()
        assertEquals(Edit.remove("short"), engine.done.single())
    }

    @Test fun `why a part cannot go is known before it is asked for`() {
        engine.refuse = { EditRefusal("STRUCTURE_REQUIRED").takeIf { _ -> it.span != null } }
        session.touch(Offset(10f, 10f), listOf("wall"), 20f, spot(1.0))
        session.remove()
        assertTrue(session.blocked)
        assertEquals("STRUCTURE_REQUIRED", session.why?.code)
        engine.refuse = { null }
        session.part(Stretch(2.1, 4.0))
        assertFalse(session.blocked)
    }

    @Test fun `touching joins the next part and an end stops where a wall meets it`() {
        assertEquals("the longest, when nothing was touched", Stretch(4.1, 7.0), WallParts.first(run, null))
        assertEquals("on the wall that meets it: the nearer", Stretch(0.0, 2.0), WallParts.first(run, 2.04))
        val two = WallParts.touched(run, Stretch(0.0, 2.0), 3.0)
        assertEquals(Stretch(0.0, 4.0), two)
        assertEquals("one of the two again: that one alone", Stretch(0.0, 2.0), WallParts.touched(run, two, 1.0))
        assertEquals(Stretch(0.0, 4.0), WallParts.pulled(run, Stretch(0.0, 2.0), true, 3.95))
        assertEquals(3.3, WallParts.pulled(run, Stretch(0.0, 2.0), true, 3.31).to, 1e-9)
        assertEquals("never past the other end", 0.1, WallParts.pulled(run, Stretch(0.0, 2.0), true, -4.0).to, 1e-9)
        assertEquals(Stretch(0.0, 2.0), WallParts.pulled(run, Stretch(1.0, 2.0), false, -4.0))
        assertEquals(3.0, WallParts.along(run, spot(3.0)), 1e-9)
        assertEquals(0.0, WallParts.beside(run, spot(3.0)), 1e-9)
        assertEquals(0.5, WallParts.beside(run, Vec3(3.0, 0.0, ModelFrame.z(2.55))), 1e-9)
    }
}
