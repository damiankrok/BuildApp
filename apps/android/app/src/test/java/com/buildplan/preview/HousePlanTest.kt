package com.buildplan.preview

import androidx.compose.ui.geometry.Offset
import com.buildplan.preview.edit.BeforeAfter
import com.buildplan.preview.edit.ChangedThing
import com.buildplan.preview.edit.ChangedValue
import com.buildplan.preview.edit.DrawnBounds
import com.buildplan.preview.edit.DrawnLevel
import com.buildplan.preview.edit.DrawnOpening
import com.buildplan.preview.edit.DrawnPlan
import com.buildplan.preview.edit.DrawnPoint
import com.buildplan.preview.edit.DrawnRoom
import com.buildplan.preview.edit.DrawnWall
import com.buildplan.preview.edit.EditAxis
import com.buildplan.preview.edit.EditHandle
import com.buildplan.preview.edit.EditSheet
import com.buildplan.preview.edit.HouseChanges
import com.buildplan.preview.math.Vec3
import com.buildplan.preview.scene.BundleVec3
import com.buildplan.preview.ui.edit.ChangeWords
import com.buildplan.preview.ui.edit.FlatHandles
import com.buildplan.preview.ui.edit.FlatPick
import com.buildplan.preview.ui.edit.Ink
import com.buildplan.preview.ui.edit.PlanDxf
import com.buildplan.preview.ui.edit.PlanLayer
import com.buildplan.preview.ui.edit.PlanMarks
import com.buildplan.preview.ui.edit.PlanSheets
import com.buildplan.preview.ui.edit.SheetWords
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The house lying down: what is drawn, what a finger points at, and what the designer gets. */
class HousePlanTest {
    private fun box(x0: Double, x1: Double, z0: Double, z1: Double) = listOf(DrawnPoint(x0, z0), DrawnPoint(x1, z0), DrawnPoint(x1, z1), DrawnPoint(x0, z1))

    /** Ten metres by eight, a wall across it at x = 4, a window in the front. */
    private fun house(middle: Double = 4.0) = DrawnPlan(listOf(DrawnLevel("ground", bounds = DrawnBounds(0.0, 10.0, 0.0, 8.0), area = 70.0,
        walls = listOf(DrawnWall("front", "EXTERIOR", box(0.0, 10.0, 0.0, 0.3)), DrawnWall("back", "EXTERIOR", box(0.0, 10.0, 7.7, 8.0)),
            DrawnWall("across", "INTERIOR", box(middle - 0.05, middle + 0.05, 0.3, 7.7))),
        openings = listOf(DrawnOpening("window", "front", "WINDOW", listOf(box(6.0, 7.5, 0.0, 0.3)), 1.5, 1.4, 0.9)),
        rooms = listOf(DrawnRoom("small", polygon = box(0.0, middle - 0.05, 0.3, 7.7), area = (middle - 0.05) * 7.4, at = DrawnPoint(middle / 2, 4.0)),
            DrawnRoom("large", polygon = box(middle + 0.05, 10.0, 0.3, 7.7), area = (9.95 - middle) * 7.4, at = DrawnPoint(7.0, 4.0))))))
    private val level = house().levels[0]
    /** The model's z is the picture's −z. */
    private fun at(x: Double, z: Double) = Vec3(x, 0.0, -z)

    @Test fun aWallPulledAnywhereGoesAcrossAndAWindowSlides() {
        val right = Offset(1f, 0f); val up = Offset(0f, -1f)
        fun of(p: Vec3, way: Offset, chosen: String? = null) = com.buildplan.preview.ui.edit.Carry.of(level, p, way, 0.3, chosen)
        assertEquals("not chosen first", "across", of(at(4.0, 4.0), right))
        assertEquals("not quite across", "across", of(at(4.1, 2.0), Offset(0.7f, 0.7f)))
        assertNull("along a wall nobody chose the picture moves", of(at(4.0, 4.0), up))
        assertEquals("the one in hand is always taken", "across", of(at(4.0, 4.0), up, "across"))
        assertEquals("window", of(at(6.8, 0.1), right))
        assertEquals("across the window it is its wall", "front", of(at(6.8, 0.1), up))
        assertNull(of(at(7.0, 4.0), right))
        assertEquals("a closet keeps a floor to touch", 0.2, com.buildplan.preview.ui.edit.Carry.reach(DrawnLevel("s", rooms = listOf(DrawnRoom("r", polygon = box(0.0, 0.6, 0.0, 3.0), at = DrawnPoint(0.3, 1.0)))), at(0.3, 1.0), 0.5), 1e-9)
    }

    @Test fun aWallThatStopsShortSaysSo() {
        fun gaps(to: Double) = com.buildplan.preview.ui.edit.WallGaps.of(level, DrawnWall("new", "INTERIOR", box(4.05, to, 3.0, 3.1)).let { it }).map { (a, b) -> kotlin.math.hypot(a.x - b.x, a.z - b.z) }
        assertTrue("both ends stand at a wall", com.buildplan.preview.ui.edit.WallGaps.of(level, level.walls[2]).isEmpty())
        assertTrue("one that ends in the room was meant to", gaps(7.0).isEmpty())
        val short = com.buildplan.preview.ui.edit.WallGaps.of(level, DrawnWall("new", "INTERIOR", box(5.0, 5.1, 0.6, 7.7))).single()
        assertEquals(0.3, short.first.z - short.second.z, 0.011)
    }

    @Test fun aFingerFindsTheSmallestThingFirst() {
        assertEquals(listOf("window", "front", "large"), FlatPick.at(level, at(6.5, 0.32), 0.3))
        assertEquals("a wall is found beside it", "across", FlatPick.at(level, at(4.2, 5.0), 0.3).first())
        assertEquals(listOf("large"), FlatPick.at(level, at(7.0, 4.0), 0.3))
        assertEquals(emptyList<String>(), FlatPick.at(level, at(14.0, 4.0), 0.3))
        assertEquals("front", FlatPick.wall(level, at(2.0, 0.5), 0.4))
        assertNull(FlatPick.wall(level, at(2.0, 4.0), 0.4))
        assertEquals("small", FlatPick.footing(level, at(2.0, 4.0)))
    }

    @Test fun onlyWhatGoesOverTheFloorIsPulledOnThePlan() {
        val x = BundleVec3(x = 1.0); val y = BundleVec3(y = 1.0)
        fun h(key: String, shape: String, vararg axes: EditAxis, frame: String = "WORLD") = EditHandle(key, shape, BundleVec3(), axes.toList(), frame)
        val move = h("move", "MOVE", EditAxis("slide", x, 1.0, 0.0, 5.0, 0.01), EditAxis("sill", y, 1.0, 0.0, 2.0, 0.01))
        val sheet = EditSheet("window", "WINDOW", handles = listOf(h("local", "MOVE", EditAxis("slide", x, 1.0, 0.0, 5.0, 0.01), frame = "LOCAL"), h("top", "TOP", EditAxis("height", y, 1.0, 0.4, 2.0, 0.01)),
            h("bottom", "SIDE", EditAxis("offsetBottom", y, 1.0, 0.0, 1.0, 0.01)), h("start", "SIDE", EditAxis("offsetStart", x, 1.0, 0.0, 1.0, 0.01)), move))
        val flat = FlatHandles.of(sheet)
        assertEquals(listOf("start", "move"), flat.map { it.key })
        assertEquals("up and down is not on the plan", listOf("slide"), flat.last().axes.map { it.param })
        assertEquals("move", FlatHandles.carrier(flat)?.key)
        val wall = FlatHandles.of(EditSheet("front", "WALL", handles = listOf(h("start", "SIDE", EditAxis("offsetStart", x, 1.0, 0.0, 1.0, 0.01)), h("push", "SIDE", EditAxis("push", x, 1.0, -1.0, 1.0, 0.01)))))
        assertEquals("push", FlatHandles.carrier(wall)?.key)
        val z = BundleVec3(z = 1.0)
        val house = FlatHandles.of(EditSheet("front", "WALL", handles = listOf(h("start", "SIDE", EditAxis("offsetStart", x, 1.0, 0.0, 1.0, 0.01)), h("end", "SIDE", EditAxis("offsetEnd", x, 1.0, 0.0, 1.0, 0.01)), h("push", "SIDE", EditAxis("push", z, 1.0, -1.0, 1.0, 0.01)),
            h("cornerEnd", "CORNER", EditAxis("corner2Along", x, 1.0, -1.0, 1.0, 0.01), EditAxis("corner2Out", z, 1.0, -1.0, 1.0, 0.01)))))
        assertEquals("a corner that can be taken stands for the end of the wall", listOf("start", "push", "cornerEnd"), house.map { it.key })
        assertEquals("push", FlatHandles.carrier(house)?.key)
    }

    @Test fun onlyTheWallsThatWentAreDrawnAsTheyWere() {
        assertEquals(listOf("across"), PlanMarks.was(level, house(5.0).levels[0]).map { it.id })
        assertTrue(PlanMarks.was(level, level).isEmpty())
        val marks = PlanMarks.of(level)
        assertEquals(1, marks.count { it.layer == PlanLayer.HOLE })
        assertTrue("a hole is cut out of the wall drawn before it", marks.indexOfFirst { it.layer == PlanLayer.HOLE } > marks.indexOfLast { it.layer == PlanLayer.WALL_OUT })
    }

    private val names = mapOf("small" to "Łazienka", "large" to "Salon")
    private val words = words(names, mapOf("ground" to "Parter"))
    private val changes = HouseChanges(listOf(
        ChangedThing("CHANGED", "small", "ROOM", levelId = "ground", values = listOf(ChangedValue("area", "AREA", JsonPrimitive(29.23), JsonPrimitive(36.63)))),
        ChangedThing("CHANGED", "across", "PARTITION", levelId = "ground", rooms = listOf("small", "large"), moved = 1.0),
        ChangedThing("REMOVED", "gone", "WINDOW", levelId = "ground", rooms = listOf("large"), values = listOf(ChangedValue("width", "LENGTH", JsonPrimitive(1.2), null)))),
        listOf("LINTEL", "SOMETHING_NEW"), BeforeAfter(70.0, 70.0))

    @Test fun theChangesReadAsSentences() {
        val s = words.sections(changes)
        assertEquals(listOf("Pokoje", "Ściany", "Okna i drzwi"), s.map { it.title })
        assertEquals("Zmieniono: Łazienka (Parter)", s[0].lines[0].title)
        assertEquals("Powierzchnia: 29,2\u00A0m² → 36,6\u00A0m²", s[0].lines[0].more)
        assertTrue(s[1].lines[0].title, s[1].lines[0].title.endsWith("(Łazienka / Salon, Parter)"))
        assertTrue(s[1].lines[0].more, s[1].lines[0].more.contains("przesunięcie"))
        assertNull("nothing to touch any more", s[2].lines[0].target)
        assertEquals("a code without words is left out", 1, words.checks(changes).size)
    }

    private fun sheets(plan: DrawnPlan = house(5.0)) = PlanSheets(plan, house(), names, mapOf("ground" to "Parter"),
        SheetWords("Dom", "1.01.2027", { "1:$it" }, "Pomieszczenia", "Razem", "Było", "Zmiany", "Bez zmian", "Zapytaj", "Szkic", { n, of -> "$n z $of" }),
        words.sections(changes), words.checks(changes), words.sums(changes)) { t, size, _ -> t.length * size * 0.52f }.sheets()

    @Test fun theSheetIsToScaleAndNothingLeavesThePaper() {
        val pages = sheets()
        assertEquals(2, pages.size)
        val said = pages[0].inks.filterIsInstance<Ink.Words>().map { it.text }
        assertTrue(said.toString(), "1:75" in said && "Łazienka" in said && "150/140 hp 90" in said)
        val front = pages[0].inks.filterIsInstance<Ink.Shape>().first { it.fill == Ink.BLACK }
        val wide = front.at.filterIndexed { i, _ -> i % 2 == 0 }.let { it.max() - it.min() }
        assertEquals("ten metres at 1:75, in points", 10.0 / 75 / 0.0254 * 72, wide.toDouble(), 0.1)
        for (p in pages) for (i in p.inks) when (i) {
            is Ink.Shape -> for (k in i.at.indices) assertTrue(i.at[k] in 0f..(if (k % 2 == 0) p.width else p.height))
            is Ink.Words -> assertTrue(i.text, i.x in 0f..p.width && i.y in 0f..p.height)
            is Ink.Picture -> error("a plan holds no pictures")
        }
        assertTrue("the wall that went is dashed", pages[0].inks.any { it is Ink.Shape && it.dashed && it.at.size == 8 })
    }

    @Test fun aLongListGoesOnToAnotherSheet() {
        val many = List(80) { ChangedThing("CHANGED", "w$it", "WINDOW", levelId = "ground", rooms = listOf("large"), values = listOf(ChangedValue("width", "LENGTH", JsonPrimitive(1.0), JsonPrimitive(1.2)))) }
        val pages = PlanSheets(house(), null, names, emptyMap(), SheetWords("Dom", "", { "" }, "", "", "", "Zmiany", "", "", "", { n, of -> "$n z $of" }), words.sections(HouseChanges(many)), emptyList(), emptyList()) { t, s, _ -> t.length * s * 0.52f }.sheets()
        assertTrue(pages.size > 3)
        assertEquals(160, pages.drop(1).sumOf { p -> p.inks.count { it is Ink.Words && (it.text.startsWith("Zmieniono") || it.text.startsWith("Szerokość")) } })
    }

    @Test fun theDrawingFileIsPlainPairsInMetres() {
        val dxf = PlanDxf.of(house(5.0), house(), names, mapOf("ground" to "Parter"), "Szkic")
        val lines = dxf.trimEnd('\n').split('\n')
        assertEquals("a code and its value, all the way", 0, lines.size % 2)
        assertTrue(lines.filterIndexed { i, _ -> i % 2 == 0 }.all { it.toIntOrNull() != null })
        assertEquals("EOF", lines.last())
        assertTrue("only letters the old file knows", dxf.all { it.code < 128 })
        assertTrue("\\U+0141azienka" in dxf)
        assertFalse("NaN" in dxf || "Infinity" in dxf)
        // The front wall comes in two pieces with the window between them.
        assertEquals(3, Regex("POLYLINE\n8\nSCIANY_ZEWNETRZNE\n").findAll(dxf).count())
        assertEquals(1, Regex("POLYLINE\n8\nBYLO\n").findAll(dxf).count())
    }

    companion object {
        internal fun words(rooms: Map<String, String>, storeys: Map<String, String>) = ChangeWords({ id, a -> Resources.text(id, *a) }, rooms, storeys)
        internal fun sheetWords(house: String) = SheetWords(house, "1.01.2027", { Resources.text(R.string.house_sheet_scale, it) }, Resources.text(R.string.house_sheet_rooms), Resources.text(R.string.house_sheet_together), Resources.text(R.string.house_sheet_old),
            Resources.text(R.string.house_changes), Resources.text(R.string.house_changes_none), Resources.text(R.string.house_changes_checks), Resources.text(R.string.house_sheet_foot), { n, of -> Resources.text(R.string.house_sheet_page, n, of) })

        /** The sheet for an eye without a phone. */
        internal fun svg(p: com.buildplan.preview.ui.edit.Paper): String = buildString {
            fun c(v: Int) = "#%06x".format(v and 0xFFFFFF)
            append("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 ${p.width} ${p.height}'><rect width='100%' height='100%' fill='white'/>")
            for (i in p.inks) when (i) {
                is Ink.Shape -> append("<path d='M${i.at.toList().chunked(2).joinToString("L") { "${it[0]} ${it[1]}" }}${if (i.closed) "Z" else ""}' fill='${i.fill?.let(::c) ?: "none"}' stroke='${i.line?.let(::c) ?: "none"}' stroke-width='${i.wide}'${if (i.dashed) " stroke-dasharray='4 2.5'" else ""}/>")
                is Ink.Words -> append("<text x='${i.x}' y='${i.y}' font-family='Roboto,Arial,sans-serif' font-size='${i.size}' font-weight='${if (i.bold) 700 else 400}' fill='${c(i.ink)}' text-anchor='${when (i.align) { Ink.Align.LEFT -> "start"; Ink.Align.MIDDLE -> "middle"; Ink.Align.RIGHT -> "end" }}' transform='rotate(${i.turn} ${i.x} ${i.y})'>${i.text.replace("&", "&amp;").replace("<", "&lt;")}</text>")
                is Ink.Picture -> append("<rect x='${i.x}' y='${i.y}' width='${i.width}' height='${i.height}' fill='#eef1f3' stroke='#c5ccd2'/>")
            }
            append("</svg>")
        }
    }

    /** The app's own words, read from its files: there is no Android here to ask. */
    private object Resources {
        private val dir = listOf("src/main/res/values", "app/src/main/res/values", "apps/android/app/src/main/res/values").map { java.io.File(it) }.first { it.exists() }
        private val all = dir.listFiles { f -> f.extension == "xml" }!!.flatMap { f -> Regex("""<string name="([^"]+)"[^>]*>([^<]*)</string>""").findAll(f.readText()).map { it.groupValues[1] to it.groupValues[2] } }.toMap()
        private val ids = R.string::class.java.fields.associate { it.getInt(null) to it.name }
        fun text(id: Int, vararg a: Any) = all.getValue(ids.getValue(id)).format(*a)
    }
}
