package com.buildplan.preview

import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostCategory
import com.buildplan.preview.costs.CostLoad
import com.buildplan.preview.costs.CostSave
import com.buildplan.preview.costs.CostStore
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.Quantity
import com.buildplan.preview.costs.QuantityUnit
import com.buildplan.preview.costs.RoomRef
import com.buildplan.preview.costs.RoomTable
import com.buildplan.preview.costs.SceneLevelRef
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.scene.SceneRoomTableDto
import com.buildplan.preview.scene.SceneRoomTableRowDto
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** K1: saved costs survive a restart byte for byte, a damaged record never costs the owner their data, and rooms come from the page's table. */
class CostStoreTest {
    private val dir: File = Files.createTempDirectory("cost-store").toFile()
    private val store = CostStore(dir)
    private val house = HouseId("m-analysis-dom-w-testowych")

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun sample(): CostBook {
        val custom = CostCategory.Custom("custom-1", "Kontener")
        return CostBook(house)
            .addCustomCategory(custom)
            .add(Cost("a", "Pustaki 25 cm", Money.pln(1_284_500), LocalDate.of(2026, 12, 1), "walls", false, CostTarget.WholeHouse, CostType.MATERIAL, ConstructionStageKey.WALLS, Quantity(2_500, QuantityUnit.CUBIC_METRE), "z rozładunkiem", 1_000, 2_000))
            .add(Cost("b", "Wkręty", Money.pln(1), LocalDate.of(2026, 12, 2), "drywall", true, CostTarget.Rooms(Shares.reset(listOf("GROUND#4", "GROUND#3", "ATTIC#2").map { RoomRef.table(it) })), CostType.MATERIAL, null, null, null, 3_000, 3_000))
            .add(Cost("c", "Kontener", Money.pln(45_000), LocalDate.of(2026, 12, 3), "custom-1", false, CostTarget.Storey("GROUND"), CostType.RENTAL, null, null, null, 4_000, 4_000))
            .add(Cost("d", "Brama", Money.pln(500_000), LocalDate.of(2026, 12, 4), "windows_doors_gate", false, CostTarget.Outside, CostType.LABOR, ConstructionStageKey.JOINERY, null, null, 5_000, 5_000))
    }

    @Test
    fun `nothing saved is missing, not an empty book`() {
        assertEquals(CostLoad.Missing, store.load(house))
    }

    @Test
    fun `a saved book comes back equal, in the same bytes`() {
        val book = sample()
        assertEquals(CostSave.Saved, store.save(book))
        assertEquals(CostLoad.Loaded(book), CostStore(dir).load(house))
        assertEquals(CostStore.encode(book), store.fileFor(house).readText())
        assertEquals(CostStore.encode(book), CostStore.encode(sample()))
        assertFalse("no temporary file is left", dir.listFiles().orEmpty().any { it.name.endsWith(".tmp") })
    }

    @Test
    fun `a file that is not a costs record is moved aside, never deleted`() {
        dir.mkdirs()
        store.fileFor(house).writeText("{ not json")
        val load = store.load(house)
        assertTrue(load is CostLoad.Corrupt)
        val kept = (load as CostLoad.Corrupt).keptAs
        assertNotNull(kept)
        assertEquals("{ not json", kept!!.readText())
        assertEquals(CostLoad.Missing, store.load(house))
    }

    @Test
    fun `one broken entry is left out, and the file is copied aside first`() {
        store.save(sample())
        val file = store.fileFor(house)
        val original = file.readText()
        // "b" shares no longer sum to 100 %, and "d" names a type no build knows
        val broken = original.replace("\"basisPoints\": 3334", "\"basisPoints\": 9999").replace("\"type\": \"LABOR\"", "\"type\": \"BRIBE\"")
        file.writeText(broken)
        val load = store.load(house) as CostLoad.Loaded
        assertEquals(2, load.dropped)
        assertEquals(listOf("a", "c"), load.book.costs.map { it.id })
        assertEquals(broken, load.keptAs?.readText())
    }

    @Test
    fun `a record from a newer app is left alone and never overwritten`() {
        dir.mkdirs()
        val newer = """{ "schema": "buildplan.costs", "schemaVersion": 99, "houseId": "${house.value}" }"""
        store.fileFor(house).writeText(newer)
        assertEquals(CostLoad.Unsupported(99), store.load(house))
        assertTrue(store.save(CostBook(house)) is CostSave.Failed)
        assertEquals(newer, store.fileFor(house).readText())
    }

    @Test
    fun `another house's record is not read as this one's`() {
        store.save(sample())
        val other = HouseId("m-analysis-inny")
        store.fileFor(house).copyTo(store.fileFor(other))
        assertTrue(store.load(other) is CostLoad.Corrupt)
    }

    @Test
    fun `the shipped house's room table loads from the scene index, keyed by storey and page number`() {
        val entry = TestScenes.index.first { it.roomTable != null }
        val table = assertNotNullAnd(RoomTable.of(entry.roomTable))
        assertEquals(18, table.rooms.size)
        assertTrue(table.rooms.all { it.key == "${it.storey}#${it.index}" && it.areaM2 > 0.0 && it.label.isNotBlank() })
        assertEquals(listOf("GROUND", "ATTIC"), table.rooms.map { it.storey }.distinct())
        val choices = CostTargetChoices.of(table, levels = listOf(SceneLevelRef(0, "Ground"), SceneLevelRef(1, "Level 1")))
        assertTrue(choices.hasRooms)
        assertEquals(listOf("GROUND", "ATTIC"), choices.storeys.map { it.key })
        assertEquals(9, choices.roomsOf("GROUND").size)
        // only shipped houses with a source table carry one; the room key never comes from a mesh id
        assertTrue(TestScenes.index.filter { it.showcase == null }.all { it.roomTable == null })
        assertFalse(table.rooms.any { it.key.contains("room-") })
    }

    @Test
    fun `without a room table the targets are the whole house, the scene's storeys and outside`() {
        val choices = CostTargetChoices.of(null, levels = listOf(SceneLevelRef(1, "Level 1"), SceneLevelRef(0, "Ground")))
        assertFalse(choices.hasRooms)
        assertEquals(listOf("LEVEL#0", "LEVEL#1"), choices.storeys.map { it.key })
    }

    @Test
    fun `a table of another schema, or rows that break a rule, are not trusted`() {
        val good = SceneRoomTableRowDto("GROUND#1", "GROUND", 1, "Hol", 9.18)
        assertNull(RoomTable.of(SceneRoomTableDto("other", 1, "src", listOf(good))))
        assertNull(RoomTable.of(SceneRoomTableDto(RoomTable.SCHEMA, 2, "src", listOf(good))))
        assertNull(RoomTable.of(null))
        val table = RoomTable.of(
            SceneRoomTableDto(
                RoomTable.SCHEMA, RoomTable.VERSION, "src",
                listOf(good, good, SceneRoomTableRowDto("GROUND#2", "GROUND", 2, " ", 3.0), SceneRoomTableRowDto("GROUND#3", "GROUND", 3, "Kuchnia", 0.0), SceneRoomTableRowDto("main-room-0-3", "GROUND", 4, "Salon", 29.0)),
            ),
        )
        assertEquals(listOf("GROUND#1"), table?.rooms?.map { it.key })
    }

    private fun <T> assertNotNullAnd(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
