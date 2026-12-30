package com.buildplan.preview

import com.buildplan.preview.costs.*
import com.buildplan.preview.progress.*
import com.buildplan.preview.progress.ConstructionStageKey as Stage
import java.nio.file.Files
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

/** OWNER (1415): what is paid for or marked is what stands on the plot. */
class BuildStateTest {
    private val entry = TestScenes.index.single { it.roomTable != null }
    private val scene = TestScenes.scene(entry.key)
    private val table = RoomTable.of(entry.roomTable)
    private val plan = CostPlan.of(FloorPlans.of(scene), table)
    private val choices = CostTargetChoices.of(table, emptyList(), plan)
    private val projection = StageProjection(scene)
    private var n = 0

    private fun cost(category: String, name: String, target: CostTarget = CostTarget.WholeHouse, stage: Stage? = null, minor: Boolean = false, day: Int = 1) =
        Cost("c${n++}", name, Money.pln(1_00), LocalDate.of(2026, 5, day), category, minor, target, CostType.MATERIAL, stage, null, null, 0, 0)

    private fun evidence(vararg costs: Cost) = BuildCosts.evidence(CostBook(HouseId("h"), costs.toList()), choices)
    private fun state(vararg costs: Cost) = BuildState.of(BuildEvidence.NONE, evidence(*costs))
    private fun phase(category: String, name: String) = state(cost(category, name))?.structure

    @Test fun groundworksAreToldApartByTheirName() {
        val dig = listOf("Wykopanie ławic", "wykop pod ławy", "WYKOP POD LAWY", "Wykopy", "Roboty ziemne", "Zdjęcie humusu", "koparka 8 h",
            "wykop pod płytę fundamentową", "Wykop pod fundamenty", "wykopanie law fundamentowych")
        for (name in dig) assertEquals(name, BuildPhase.EXCAVATION, phase("groundworks_foundations", name))
        for (name in listOf("Ławy fundamentowe", "lawy", "Zbrojenie ław", "Beton B25", "wykop i ławy", "Wykopanie oraz zalanie ław", "Wykop, zbrojenie, beton"))
            assertEquals(name, BuildPhase.FOOTINGS, phase("groundworks_foundations", name))
        for (name in listOf("Bloczki betonowe", "Ściany fundamentowe", "sciany fundamentowe", "hydroizolacja", "Zasypanie fundamentów"))
            assertEquals(name, BuildPhase.FOUNDATION_WALLS, phase("groundworks_foundations", name))
        for (name in listOf("Płyta fundamentowa", "plyta", "Fundamenty", "Ekipa Kowalski", "Beton na płytę", "chudziak", "roboty ziemne i fundamenty"))
            assertEquals(name, BuildPhase.BASE_SLAB, phase("groundworks_foundations", name))
    }

    @Test fun aLaterBillStandsOnEverythingUnderIt() {
        assertEquals(BuildPhase.WALLS, phase("walls", "Pustaki"))
        assertEquals(BuildPhase.ROOF, state(cost("roof", "Dachówka"), cost("groundworks_foundations", "wykop"))!!.structure)
        val order = listOf("groundworks_foundations" to "wykop", "groundworks_foundations" to "ławy", "groundworks_foundations" to "bloczki fundamentowe",
            "groundworks_foundations" to "płyta", "walls" to "cegła", "floor_slab" to "strop", "roof" to "więźba", "windows_doors_gate" to "okna").map { (c, name) -> phase(c, name)!! }
        assertEquals(order.sorted(), order)
        assertEquals(order.size, order.distinct().size)
        // standing: each state holds what the one before it held
        var before = emptySet<String>()
        for (p in BuildPhase.entries) {
            val now = projection.standing(BuildState.of(BuildEvidence(p))!!)!!
            assertTrue("$p", now.containsAll(before))
            before = now
        }
        val walls = projection.standing(state(cost("walls", "mury"))!!)!!.mapTo(HashSet()) { scene.objectById(it)!!.kind }
        assertTrue("wall" in walls)
        assertTrue(walls.intersect(setOf("window", "door", "roof", "chimney", "rooflight", "terrace")).isEmpty())
    }

    @Test fun nothingBegunShowsTheDesign() {
        assertNull(state())
        assertNull(state(cost("formalities_design", "Projekt domu"), cost("site_garden", "Ogrodzenie", CostTarget.Outside), cost("transport", "Transport"),
            cost("equipment_tools", "Betoniarka"), cost("walls", "Rękawice", minor = true)))
        assertEquals(BuildPhase.WALLS, state(cost("transport", "Dostawa pustaków", stage = Stage.WALLS))!!.structure)
        assertEquals(BuildPhase.ROOF, state(cost("custom-x", "Ekipa", stage = Stage.ROOF))!!.structure)
        assertNull(ConstructionTimeline(projection).frame(TimelineCursor.Now, null, evidence(cost("site_garden", "Trawnik"))).visible)
    }

    @Test fun theGardenIsItsOwnWork() {
        val walls = cost("walls", "mury")
        assertFalse(state(walls)!!.lawn)
        val fenced = state(walls, cost("site_garden", "Ogrodzenie panelowe"), cost("site_garden", "brama i furtka"))!!
        assertTrue(fenced.fence); assertFalse(fenced.lawn)
        assertEquals(BuildPhase.WALLS, fenced.structure)
        for (name in listOf("Trawnik z rolki", "Ogród", "sadzonki i drzewa", "Rośliny")) assertTrue(name, state(walls, cost("site_garden", name))!!.lawn)
        for (name in listOf("Kostka brukowa", "zakup działki", "Niwelacja terenu")) assertFalse(name, state(walls, cost("site_garden", name))!!.lawn)
        // the reverse as well: a finished house does not grow grass
        assertFalse(state(cost("painting", "Farby"), cost("insulation_facade", "Tynk elewacyjny"))!!.lawn)
    }

    @Test fun theRobotAndTheLevellingAreReadFromTheirBills() {
        val house = cost("windows_doors_gate", "okna")
        for ((category, name) in listOf("site_garden" to "Robot koszący", "equipment_tools" to "robot do koszenia trawy", "site_garden" to "Automower 310"))
            state(house, cost(category, name))!!.let { assertTrue(name, it.mower && it.lawn) }
        assertFalse(state(house, cost("site_garden", "Kosiarka spalinowa"))!!.mower)
        assertFalse(state(cost("site_utilities", "Przyłącze prądu"))!!.levelled)
        for ((category, name) in listOf("site_garden" to "Niwelacja terenu", "groundworks_foundations" to "wyrównanie działki"))
            state(cost(category, name))!!.let { assertTrue(name, it.levelled) }
        // OWNER (1434): "działka niewyrównana będzie do końca robiona razem z ogrodem".
        assertFalse(state(cost("site_utilities", "Zdjęcie humusu"))!!.levelled)
        assertFalse(state(house)!!.levelled)
    }

    @Test fun oneRoomIsPlasteredWhileTheNextIsBlocks() {
        val rooms = plan.regions.take(4)
        val at = rooms.map { CostTarget.Rooms(listOf(RoomShare(it.ref, Shares.FULL))) }
        val s = state(cost("walls", "mury"), cost("plastering", "Tynk gipsowy", at[0]), cost("plastering", "Gładź", at[1]), cost("drywall", "Płyty GK", at[2]))!!
        assertEquals(listOf(RoomFinish.PLASTER, RoomFinish.SMOOTH, RoomFinish.BOARDS, RoomFinish.BLOCKS), rooms.map { s.insideOf(it.id, it.region.levelId) })
        assertEquals(FacadeFinish.BLOCKS, s.facade)
        assertEquals(RoomFinish.BLOCKS, s.insideEverywhere)

        // the narrower word wins over the house's, the later over the earlier, further work over both
        val house = state(cost("drywall", "regipsy", at[0], day = 1), cost("plastering", "tynki", day = 2), cost("painting", "malowanie", at[1], day = 1))!!
        assertEquals(listOf(RoomFinish.BOARDS, RoomFinish.PAINT, RoomFinish.PLASTER), rooms.take(3).map { house.insideOf(it.id, it.region.levelId) })

        val storey = plan.storeys.first()
        val floor = state(cost("plastering", "gładzie gipsowe", CostTarget.Storey(plan.storeyKeyOf(storey.levelId)!!)))!!
        assertEquals(RoomFinish.SMOOTH, floor.insideOf(null, storey.levelId))
        assertEquals(RoomFinish.BLOCKS, floor.insideOf(null, plan.storeys.last().levelId))
    }

    @Test fun namesSayWhichFinish() {
        fun inside(category: String, name: String) = state(cost(category, name))!!.insideEverywhere
        for (name in listOf("Tynki wewnętrzne", "tynk cementowo-wapienny", "Ekipa")) assertEquals(name, RoomFinish.PLASTER, inside("plastering", name))
        for (name in listOf("Gładź", "gladz szpachlowa", "Gładzie")) assertEquals(name, RoomFinish.SMOOTH, inside("plastering", name))
        for (name in listOf("Regipsy", "płyty GK", "karton-gips", "Materiał")) assertEquals(name, RoomFinish.BOARDS, inside("drywall", name))
        assertEquals(RoomFinish.BLOCKS, inside("drywall", "Sufit podwieszany"))
        assertEquals(FacadeFinish.DONE, state(cost("plastering", "Tynk zewnętrzny"))!!.facade)
        assertEquals(RoomFinish.BLOCKS, inside("plastering", "Tynk zewnętrzny"))
        assertEquals(FacadeFinish.INSULATION, state(cost("insulation_facade", "Styropian grafitowy"))!!.facade)
        assertEquals(FacadeFinish.DONE, state(cost("insulation_facade", "Styropian"), cost("insulation_facade", "Elewacja"))!!.facade)
        assertEquals(BuildPhase.ROOF, state(cost("insulation_facade", "Wełna na poddasze"))!!.structure)
        assertEquals(FacadeFinish.BLOCKS, state(cost("insulation_facade", "Wełna na poddasze"))!!.facade)
    }

    @Test fun progressAndBillsJoinAndNeitherIsWritten() {
        val dir = Files.createTempDirectory("build").toFile()
        try {
            val session = ProgressSession(scene, ProgressStore(dir)) { 7L }
            assertNull(session.frame.build)
            session.costs = evidence(cost("groundworks_foundations", "wykopanie ław"))
            assertEquals(BuildPhase.EXCAVATION, session.frame.build!!.structure)
            assertEquals(BuildSource.COSTS, session.frame.build!!.source)
            assertEquals(emptySet<String>(), session.frame.visible)
            assertTrue(session.view().summary.unset)
            assertEquals(0, dir.listFiles().orEmpty().size)
            // the design is one step away, and Now comes back to the bills
            session.preview(TimelineCursor.Target)
            assertNull(session.frame.visible)
            session.returnToNow()
            assertEquals(emptySet<String>(), session.frame.visible)

            session.startStage("stage-walls")
            assertEquals(BuildPhase.WALLS, session.frame.build!!.structure)
            assertEquals(BuildSource.PROGRESS, session.frame.build!!.source)
            session.costs = evidence(cost("plastering", "tynki"))
            assertEquals(BuildSource.COSTS, session.frame.build!!.source)
        } finally { dir.deleteRecursively() }
    }

    @Test fun foundationsInProgressFollowTheirPercentage() {
        fun at(c: Double) = BuildEvidence.of(Stage.FOUNDATIONS, c, false).structure
        assertEquals(BuildPhase.EXCAVATION, at(0.0))
        assertEquals(BuildPhase.FOOTINGS, at(0.4))
        assertEquals(BuildPhase.FOUNDATION_WALLS, at(0.7))
        assertEquals(BuildPhase.BASE_SLAB, at(1.0))
    }

    @Test fun everythingPaidIsTheDesignOfToday() {
        val all = arrayOf(cost("painting", "farby"), cost("insulation_facade", "elewacja"), cost("site_garden", "ogród"))
        assertTrue(state(*all)!!.isWhole)
        val frame = ConstructionTimeline(projection).frame(TimelineCursor.Now, null, evidence(*all))
        assertNull(frame.visible); assertNull(frame.build); assertTrue(frame.showGarden)
        val done = Stage.entries.fold(ConstructionProgressState.starter(HouseId("h"), 0)) { s, k -> (s.markDone("stage-${k.key}", 1) as ProgressEdit.Applied).state }
        assertNull(ConstructionTimeline(projection).frame(TimelineCursor.Now, done).visible)
        // a look back at each stage holds what it always held, but for the walls on a poured floor, which come after it
        for (k in Stage.entries.filter { it < Stage.GARDEN })
            assertEquals("$k", projection.visibleIds(ConstructionView.AtStage(k))?.minus(if (k < Stage.ROOF) projection.overFloor else emptySet()), projection.standing(BuildState.of(BuildEvidence.through(k))!!))
    }
}
