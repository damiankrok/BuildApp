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
import com.buildplan.preview.costs.MoneyText
import com.buildplan.preview.costs.Quantity
import com.buildplan.preview.costs.QuantityUnit
import com.buildplan.preview.costs.RoomRef
import com.buildplan.preview.costs.RoomShare
import com.buildplan.preview.costs.RoomTable
import com.buildplan.preview.costs.SceneLevelRef
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.scene.SceneRoomTableDto
import com.buildplan.preview.scene.SceneRoomTableRowDto
import com.buildplan.preview.ui.CostSearch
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

    @Test
    fun `a damaged or swapped record is never overwritten by a pending edit`() {
        val file = store.fileFor(house)
        for (text in listOf("{", CostStore.encode(sample()).replace(house.value, "other-house"))) {
            file.writeText(text)
            assertTrue(store.save(sample()) is CostSave.Failed)
            assertEquals(text, file.readText())
        }
    }

    @Test
    fun `an unreadable record is not reported as a first visit`() {
        val file = store.fileFor(house)
        assertTrue(file.mkdir())
        val result = store.load(house) as CostLoad.Corrupt
        assertTrue(result.keptAs == null)
        assertTrue(store.save(sample()) is CostSave.Failed)
        assertTrue(file.isDirectory)
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun `search finds Polish notes categories normalized amounts and dates and preserves newest order`() {
        val b = sample()
        val search = CostSearch(b) { if (it.id == "a") "Ściany" else "" }
        assertEquals("a", search.find("SCIANY rozladunkiem").single().id)
        assertEquals("a", search.find("01.12.2026 12845").single().id)
        assertEquals("b", search.find("wkrety").single().id)
        assertTrue(search.find("wkrety pustaki").isEmpty())
        assertEquals(b.newestFirst, search.find("2026"))
    }

    @Test
    fun `search accepts prices copied from the list with Polish grouping and optional grosze`() {
        val b = sample()
        val search = CostSearch(b) { "" }
        assertEquals("a", search.find(MoneyText.format(b.cost("a")!!.amount)).single().id)
        assertEquals("a", search.find("12\u202F845,00 zł").single().id)
        assertEquals("b", search.find("0,01 zł").single().id)
        assertTrue(search.find("12 845,01 zł").isEmpty())
    }

    @Test
    fun `an edit may reuse its old balance but extra money cannot overflow the book`() {
        val first = sample().costs.first().copy(amount = Money.pln(Long.MAX_VALUE))
        val b = CostBook(house).add(first)
        assertEquals(b, b.update(first))
        assertFalse(b.fits(Money.pln(1)))
        assertTrue(runCatching { b.add(first.copy(id = "over", amount = Money.pln(1))) }.isFailure)
        val oversized = b.copy(costs = listOf(first, first.copy(id = "extra")))
        val bytes = CostStore.encode(oversized)
        store.fileFor(house).writeText(bytes)
        val load = store.load(house) as CostLoad.Corrupt
        assertEquals(bytes, load.keptAs?.readText())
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

    /** The bytes APK 1390 (K1, schema 1) wrote for a cost split between two table rooms. */
    private fun schema1(): String = """
        {
            "schema": "buildplan.costs",
            "schemaVersion": 1,
            "houseId": "${house.value}",
            "currency": "PLN",
            "customCategories": [],
            "costs": [
                {
                    "id": "k1",
                    "name": "Panele",
                    "amountMinor": 130000,
                    "currency": "PLN",
                    "date": "2026-12-08",
                    "categoryKey": "flooring",
                    "minor": false,
                    "target": {
                        "kind": "ROOMS",
                        "storeyKey": null,
                        "rooms": [
                            { "roomKey": "GROUND#4", "basisPoints": 5000 },
                            { "roomKey": "ATTIC#2", "basisPoints": 5000 }
                        ]
                    },
                    "type": "MATERIAL",
                    "stage": null,
                    "quantityThousandths": null,
                    "quantityUnit": null,
                    "note": null,
                    "createdAtEpochMs": 1000,
                    "updatedAtEpochMs": 1000
                }
            ]
        }
    """.trimIndent()

    @Test
    fun `K1 costs (schema 1, a table key per room) load as table rooms, nothing dropped`() {
        dir.mkdirs()
        store.fileFor(house).writeText(schema1())
        val load = store.load(house) as CostLoad.Loaded
        assertEquals(0, load.dropped)
        val target = load.book.costs.single().target as CostTarget.Rooms
        assertEquals(listOf(RoomRef.table("GROUND#4"), RoomRef.table("ATTIC#2")), target.rooms)
        assertEquals(listOf(5_000, 5_000), target.shares.map { it.basisPoints })
    }

    @Test
    fun `the first save over schema 1 writes schema 2 and keeps the old file beside it, once`() {
        dir.mkdirs()
        val file = store.fileFor(house)
        file.writeText(schema1())
        val book = (store.load(house) as CostLoad.Loaded).book
        val edited = book.update(book.costs.single().copy(target = CostTarget.Rooms(listOf(RoomShare(RoomRef("main-room-0-3", listOf("GROUND#2", "GROUND#4")), 6_000), RoomShare(RoomRef.table("ATTIC#2"), 4_000)))))
        assertEquals(CostSave.Saved, store.save(edited))
        val text = file.readText()
        assertTrue(text.contains("\"schemaVersion\": 2"))
        assertTrue(text.contains("\"regionId\": \"main-room-0-3\""))
        assertFalse("schema 2 never writes the K1 field", text.contains("roomKey"))
        val old = java.io.File(dir, "${file.nameWithoutExtension}.schema-1.json")
        assertEquals(schema1(), old.readText())
        assertEquals(CostLoad.Loaded(edited), CostStore(dir).load(house))
        store.save(edited.delete("k1").first)
        assertEquals("kept once, not replaced by a later save", schema1(), old.readText())
    }

    private fun <T> assertNotNullAnd(value: T?): T {
        assertNotNull(value)
        return value!!
    }

    @Test
    fun `a missing mandatory field drops one bill only and an edit keeps its original backup`() {
        val file = store.fileFor(house)
        val original = sample()
        val damaged = CostStore.encode(original).replace("\"amountMinor\": 1284500,", "")
        file.writeText(damaged)
        assertTrue(store.save(original) is CostSave.Failed)
        assertEquals(damaged, file.readText())
        val result = store.load(house) as CostLoad.Loaded
        assertEquals(1, result.dropped)
        assertEquals(original.delete("a").first, result.book)
        assertEquals(CostSave.Saved, store.save(result.book))
        assertEquals(damaged, result.keptAs!!.readText())
        assertEquals(CostLoad.Loaded(result.book), CostStore(dir).load(house))
    }

    @Test
    fun `a malformed nested share cannot hide the remaining ledger or be overwritten by a stale edit`() {
        val file = store.fileFor(house)
        val original = sample()
        assertEquals(CostSave.Saved, store.save(original))
        val damaged = file.readText().replace("\"basisPoints\": 3334", "\"basisPoints\": null")
        file.writeText(damaged)
        assertTrue(store.save(original) is CostSave.Failed)
        val result = store.load(house) as CostLoad.Loaded
        assertEquals(1, result.dropped)
        assertEquals(original.delete("b").first, result.book)
        assertEquals(damaged, result.keptAs!!.readText())
    }

    @Test
    fun `the optional equal split survives restart while existing records keep their percentages`() {
        val original = sample()
        val bill = original.cost("b")!!
        val manual = bill.target as CostTarget.Rooms
        assertFalse(CostStore.encode(original).contains("equalAmounts"))
        val book = original.update(bill.copy(target = manual.copy(equalAmounts = true), amount = Money.pln(10_000_000)))
        assertEquals(CostSave.Saved, store.save(book))
        val loaded = (CostStore(dir).load(house) as CostLoad.Loaded).book
        assertEquals(book, loaded)
        val saved = loaded.cost("b")!!
        val target = saved.target as CostTarget.Rooms
        assertEquals(3_333_334L, target.split(saved.amount).first().second.minorUnits)
        assertEquals(3_334_000L, manual.split(saved.amount).first().second.minorUnits)
    }

    @Test
    fun `a directly constructed overflowing book cannot replace a readable one`() {
        val original = sample()
        assertEquals(CostSave.Saved, store.save(original))
        val overflow = original.copy(costs = original.costs + original.costs.first().copy(id = "too-big", amount = Money.pln(Long.MAX_VALUE)))
        assertTrue(store.save(overflow) is CostSave.Failed)
        assertEquals(CostLoad.Loaded(original), store.load(house))
    }
}
