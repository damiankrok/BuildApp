package com.buildplan.preview

import com.buildplan.preview.edit.EngineEvents
import com.buildplan.preview.edit.EngineLauncher
import com.buildplan.preview.edit.EnginePort
import com.buildplan.preview.scene.AnalysisOrigin
import com.buildplan.preview.scene.AnalysisRecord
import com.buildplan.preview.scene.DownloadedScenes
import com.buildplan.preview.scene.SaveResult
import com.buildplan.preview.sketch.SketchAnswer
import com.buildplan.preview.sketch.SketchBuilder
import com.buildplan.preview.sketch.SketchDraft
import com.buildplan.preview.sketch.SketchHand
import com.buildplan.preview.sketch.SketchHole
import com.buildplan.preview.sketch.SketchLevel
import com.buildplan.preview.sketch.SketchPart
import com.buildplan.preview.sketch.SketchPoint
import com.buildplan.preview.sketch.SketchRoof
import com.buildplan.preview.sketch.SketchRooms
import com.buildplan.preview.sketch.SketchShapes
import com.buildplan.preview.sketch.SketchStair
import com.buildplan.preview.sketch.SketchWall
import com.buildplan.preview.ui.Sheet
import com.buildplan.preview.ui.ShellState
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Drawing a house with a finger, and the engine of the APK building what was drawn. */
class SketchTest {
    private fun p(x: Double, z: Double) = SketchPoint(x, z)
    private fun near(a: SketchPoint, b: SketchPoint) = assertTrue("$a is not $b", (a - b).length < 1e-6)

    /** Two rooms across the front, a door between them, a window in the right-hand wall, a front door. */
    private fun plain(): SketchLevel {
        var l = SketchLevel(SketchShapes.RECTANGLE)
        l = SketchHand.addWall(l, SketchHand.drawnWall(l, p(0.4, 4.1), p(11.8, 4.3))!!)
        l = SketchHand.addWall(l, SketchHand.drawnWall(l, p(6.0, 0.3), p(6.1, 4.0))!!)
        for ((k, at) in listOf(SketchHole.WINDOW to p(12.0, 6.5), SketchHole.DOOR to p(3.0, 0.1), SketchHole.DOOR to p(6.1, 2.0))) l = l.copy(openings = l.openings + SketchHand.opening(l, k, at)!!)
        return l
    }

    @Test fun gapsBetweenRoomsBecomeDoorsAndPassages() {
        // A wall across with a door's gap in it, and one that stops 2 m short of the front wall.
        val l = SketchLevel(SketchShapes.RECTANGLE, listOf(SketchWall(p(0.42, 4.5), p(5.0, 4.5)), SketchWall(p(6.0, 4.5), p(11.58, 4.5)), SketchWall(p(8.0, 4.5), p(8.0, 2.4))))
        assertEquals(1, SketchRooms.of(l).rooms.size)
        val linked = SketchRooms.linked(l)
        assertEquals(3, SketchRooms.of(linked).rooms.size)
        assertEquals(listOf(SketchHole.DOOR, SketchHole.PASSAGE), linked.openings.map { it.kind }.sorted())
        assertEquals(linked, SketchRooms.linked(linked))
        // A wall standing free in a room parts nothing.
        val free = SketchLevel(SketchShapes.RECTANGLE, listOf(SketchWall(p(6.0, 4.0), p(7.0, 4.0))))
        assertEquals(free, SketchRooms.linked(free))
        // Without the wall its door goes too.
        assertEquals(1, SketchHand.removeWall(linked, linked.walls.lastIndex).openings.size)
    }

    @Test fun aDrawnWallIsStraightAndEndsAtTheWallsItNearlyReaches() {
        val (across, short) = plain().walls
        assertEquals(across.a.z, across.b.z, 1e-9)
        assertTrue(across.a.x <= SketchHand.WALL_M && across.b.x >= 12 - SketchHand.WALL_M)
        near(p(6.0, across.a.z), short.b)
        assertNull("a touch is no wall", SketchHand.drawnWall(plain(), p(3.0, 6.0), p(3.1, 6.0)))
        assertNull("no wall in the garden", SketchHand.drawnWall(plain(), p(20.0, 1.0), p(24.0, 1.0)))
    }

    @Test fun aPushedSideTakesItsWallsAndWindowsAlong() {
        val l = plain()
        val wide = SketchHand.moveSide(l, 1, p(14.04, 0.0))
        near(p(14.0, 0.0), wide.outline[1]); near(p(14.0, 9.0), wide.outline[2])
        assertEquals("the wall that ended there still does", l.walls[0].b.x + 2, wide.walls[0].b.x, 1e-6)
        assertEquals(l.openings[0].at.x + 2, wide.openings[0].at.x, 1e-6)
        assertEquals(l.openings[0].at.z, wide.openings[0].at.z, 1e-6)
        assertEquals("the rest stays", l.openings[2], wide.openings[2])
        assertEquals("nothing smaller than a house", l, SketchHand.moveSide(l, 1, p(0.4, 0.0)))
        assertEquals(10.0, SketchHand.sideLength(SketchHand.setSide(l, 0, 10.0), 0), 1e-6)
    }

    @Test fun aPushedPartitionTakesTheOneThatEndsOnItAndItsDoor() {
        val l = plain()
        val next = SketchHand.moveWall(l, 0, p(0.0, 5.0))
        assertEquals(5.0, next.walls[0].a.z, 1e-9)
        assertEquals(5.0, next.walls[1].b.z, 1e-9)
        assertEquals(0.0, abs(next.openings[2].at.x - next.walls[1].a.x), 1e-9)
    }

    @Test fun cornersAndBays() {
        val l = plain()
        assertEquals("slanting", 13.0, SketchHand.moveCorner(l, 1, p(13.02, 0.0)).outline[1].x, 1e-9)
        val bay = SketchHand.stepIn(l, 0)
        assertEquals(6, bay.outline.size)
        assertTrue(SketchHand.canStand(bay.outline))
        assertEquals(3, SketchHand.removeCorner(l, 0).outline.size)
        assertTrue("a bow tie is no house", !SketchHand.canStand(listOf(p(0.0, 0.0), p(9.0, 9.0), p(9.0, 0.0), p(0.0, 9.0))))
    }

    @Test fun theFingerFindsTheSmallThingBeforeTheWallItIsIn() {
        val l = plain()
        assertEquals(SketchPart.Opening(0), SketchHand.partAt(l, p(11.9, 6.4), 0.5, false))
        assertEquals(SketchPart.Side(1), SketchHand.partAt(l, p(11.9, 3.0), 0.5, false))
        assertEquals(SketchPart.Corner(2), SketchHand.partAt(l, p(12.1, 9.1), 0.5, false))
        assertEquals(SketchPart.Wall(0), SketchHand.partAt(l, p(9.0, 4.2), 0.5, false))
        assertNull(SketchHand.partAt(l, p(3.0, 7.0), 0.5, false))
    }

    @Test fun oneKnownLengthSizesThePlanAndTheDraftIsKeptWhole() {
        val draft = SketchDraft("a", levels = listOf(plain()))
        val twice = draft.scaled(2.0)
        assertEquals(24.0, SketchHand.sideLength(twice.levels[0], 0), 1e-9)
        assertEquals(draft.levels[0].openings[0].width * 2, twice.levels[0].openings[0].width, 1e-9)
        assertEquals(twice, Json.decodeFromString(SketchDraft.serializer(), Json.encodeToString(SketchDraft.serializer(), twice)))
    }

    @Test fun backFromTheDrawingIsToAddingAHouse() {
        assertEquals(ShellState(sheet = Sheet.ADD), ShellState().openSketch().back())
        assertEquals(ShellState().openSketch(), ShellState.decode(ShellState().openSketch().encode()))
    }

    // --- the engine -------------------------------------------------------------------------------------------------

    private val program = EngineLauncher { events: EngineEvents ->
        val process = ProcessBuilder("node", File(EngineBundle.folder, "main.mjs").path).redirectError(ProcessBuilder.Redirect.to(File("/dev/null"))).start()
        thread(isDaemon = true) { process.inputStream.bufferedReader().useLines { all -> all.forEach(events::onLine) }; events.onGone("over") }
        val out = process.outputStream
        object : EnginePort {
            override fun send(line: String) { try { out.write((line + "\n").encodeToByteArray()); out.flush() } catch (e: java.io.IOException) { /* it is gone */ } }
            override fun end() { process.destroyForcibly() }
        }
    }

    @Test fun whatWasDrawnIsBuiltKeptAndListedAsTheOwnersOwn() {
        assumeTrue(EngineBundle.ready)
        val folder = AnalyzerFixtures.tempDir("sketch")
        val builder = SketchBuilder(program, File(folder, "work"))
        val stair = SketchHand.stairAt(plain(), p(9.0, 6.6), "PLUS_Z")
        val draft = SketchDraft("szkic-test", levels = listOf(plain().copy(stair = stair)), roof = SketchRoof.HIP, knee = 1.2)
        val built = runBlocking { builder.build(draft, "Mój dom") }
        val house = (built as SketchAnswer.Done).value
        assertEquals(emptyList<Any>(), house.notices)
        val scenes = DownloadedScenes(File(folder, "analyses"))
        val record = AnalysisRecord("Mój dom", "Mój dom", house.sceneSha256, house.contentHash, "", house.modelHash, "", draft.id, "2026-12-29T10:00:00Z", 0, 0, 0, 0, 0, "", AnalysisOrigin.SKETCH)
        val saved = scenes.save(house.scene, house.sceneSha256, record, house.model)
        assertTrue("$saved", saved is SaveResult.Saved)
        assertEquals(AnalysisOrigin.SKETCH, scenes.catalog().single().origin)
        assertNotNull(scenes.modelFile((saved as SaveResult.Saved).entry.key))
        // what cannot be a house is said, not built
        val tie = SketchLevel(listOf(p(0.0, 0.0), p(9.0, 9.0), p(9.0, 0.0), p(0.0, 9.0)))
        assertEquals("UNSUPPORTED_SHAPE", (runBlocking { builder.build(draft.copy(levels = listOf(tie)), "x") } as SketchAnswer.No).code)
    }

    @Test fun aPictureOfNothingIsNoPlan() {
        assumeTrue(EngineBundle.ready)
        val folder = AnalyzerFixtures.tempDir("sketch-plan")
        val white = File(folder, "white.rgba").apply { writeBytes(ByteArray(60 * 40 * 4) { -1 }) }
        val answer = runBlocking { SketchBuilder(program, File(folder, "work")).read(white, 60, 40) }
        assertNull((answer as SketchAnswer.Done).value)
        assertTrue(runBlocking { SketchBuilder(null, folder).read(white, 60, 40) } is SketchAnswer.Broken)
    }

    @Test fun stairsStayInsideAndTurnAboutTheirMiddle() {
        val l = plain()
        for (d in listOf("PLUS_X", "PLUS_Z", "MINUS_X", "MINUS_Z")) {
            val (a, b) = SketchHand.stairBox(SketchHand.stairAt(l, p(-5.0, 30.0), d))
            assertTrue("$d $a $b", a.x >= 0.42 && b.x <= 11.58 && a.z >= 0.42 && b.z <= 8.58)
        }
        val s = SketchHand.stairAt(l, p(6.0, 6.0), "PLUS_Z")
        val turned = generateSequence(s) { SketchHand.stairTurned(l, it) }.take(5).toList()
        assertEquals(4, turned.map(SketchStair::direction).distinct().size)
        assertTrue((SketchHand.stairMiddle(turned[4]) - SketchHand.stairMiddle(s)).length < 0.15)
    }
}
