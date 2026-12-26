package com.buildplan.preview.costs

import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.HouseId
import java.time.LocalDate
import java.time.YearMonth

/**
 * OWNER (1425): "nie widzę przykładowych statystyk, aby zobaczyć, jak działa".
 *
 * A whole build in bills — fifteen months of them, on the open house's own storeys and rooms — for looking round before
 * there are any. The amounts are round and made up: they say nothing about what anything costs. It is a book like any
 * other to every screen, kept in memory alone ([com.buildplan.preview.ui.CostsViewModel.startSample]); no file knows of it.
 */
internal object SampleBuild {
    const val MONTHS = 15

    fun book(house: HouseId, currency: CurrencyCode, choices: CostTargetChoices, today: LocalDate): CostBook {
        val first = YearMonth.from(today).minusMonths(MONTHS - 1L)
        val out = ArrayList<Cost>()
        fun add(month: Int, day: Int, category: String, amount: Long, name: String, target: CostTarget = CostTarget.WholeHouse, type: CostType = CostType.MATERIAL, stage: ConstructionStageKey? = CostCatalog.builtIn(category)?.defaultStage) {
            // Nothing is paid tomorrow, not even in a story.
            val date = minOf(first.plusMonths(month.toLong()).atDay(day), today)
            out += Cost("$ID${out.size}", name, Money.ofMajorUnits(amount, currency), date, category, false, target, type, stage, null, null, out.size.toLong(), out.size.toLong())
        }
        val storeys = choices.plan.storeys.sortedBy { it.levelIndex }
        fun storey(i: Int): CostTarget = storeys.getOrNull(i)?.let { choices.plan.storeyKeyOf(it.levelId) }?.let(CostTarget::Storey) ?: CostTarget.WholeHouse
        fun room(r: CostRegion) = CostTarget.Rooms(listOf(RoomShare(r.ref, Shares.FULL)))

        add(0, 6, "formalities_design", 9_800, "Projekt domu", type = CostType.SERVICE)
        add(0, 21, "formalities_design", 3_400, "Mapa i pozwolenia", type = CostType.SERVICE)
        add(1, 7, "site_utilities", 2_100, "Prąd na budowie", type = CostType.SERVICE)
        add(1, 15, "groundworks_foundations", 6_200, "Wykop pod ławy", type = CostType.LABOR)
        add(1, 26, "groundworks_foundations", 14_800, "Beton i zbrojenie ław")
        add(2, 9, "groundworks_foundations", 18_600, "Ściany fundamentowe i izolacja")
        add(2, 23, "groundworks_foundations", 16_400, "Płyta na gruncie")
        add(3, 5, "walls", 31_200, "Pustaki i zaprawa", storey(0))
        add(3, 22, "walls", 17_500, "Murowanie parteru", storey(0), CostType.LABOR)
        if (storeys.size > 1) {
            add(4, 10, "floor_slab", 27_800, "Strop lany: stal i beton")
            add(4, 18, "floor_slab", 12_600, "Szalunek i wylanie stropu", type = CostType.LABOR)
            add(5, 14, "walls", 21_400, "Ściany poddasza", storey(1))
        }
        add(5, 24, "floor_slab", 19_400, "Strop pod dachem: stal i beton")
        add(5, 25, "windows_doors_gate", 15_000, "Zaliczka na okna")
        add(6, 8, "roof", 26_500, "Więźba dachowa")
        add(6, 24, "roof", 38_900, "Dachówka z montażem")
        add(7, 19, "windows_doors_gate", 29_400, "Okna i drzwi")
        add(8, 6, "electrical", 14_200, "Instalacja elektryczna", type = CostType.SERVICE)
        add(8, 13, "water_sewage", 11_800, "Instalacja wodna i kanalizacja", type = CostType.SERVICE)
        add(8, 27, "heating", 42_500, "Pompa ciepła i podłogówka")
        add(9, 11, "plastering", 19_800, "Tynki wewnętrzne", type = CostType.LABOR)
        add(9, 26, "screed", 12_400, "Wylewki", type = CostType.LABOR)
        add(10, 12, "insulation_facade", 24_600, "Ocieplenie ścian")
        add(11, 8, "insulation_facade", 21_300, "Tynk elewacyjny", type = CostType.LABOR)
        for (s in storeys) {
            val rooms = choices.plan.regionsOn(s.levelId).filter { it.region.areaM2 >= 2.0 }.sortedByDescending { it.region.areaM2 }
            // A floor for every room; what lies on it differs, so the rooms do too.
            for ((i, r) in rooms.withIndex()) add(12, 5 + i % 20, "flooring", round(r.region.areaM2 * PER_M2[i % PER_M2.size]), if (i % 3 == 1) "Płytki" else "Podłoga", room(r))
            rooms.filter { it.region.areaM2 in 2.5..12.0 }.minByOrNull { it.region.areaM2 }?.let { add(12, 24, "bathroom_fixtures", if (s === storeys.first()) 3_200 else 7_600, "Łazienka: armatura i ceramika", room(it)) }
        }
        add(12, 27, "painting", 8_600, "Malowanie", type = CostType.LABOR)
        storeys.firstOrNull()?.let { s -> choices.plan.regionsOn(s.levelId).maxByOrNull { it.region.areaM2 } }?.let { add(13, 10, "kitchen_fitted_furniture", 28_900, "Kuchnia na wymiar", room(it)) }
        add(13, 18, "site_garden", 17_800, "Ogrodzenie", CostTarget.Outside)
        add(14, 6, "site_garden", 15_200, "Podjazd z kostki", CostTarget.Outside)
        add(14, 20, "site_garden", 6_900, "Trawnik i rośliny", CostTarget.Outside)
        return CostBook(house, out, currency = currency)
    }

    private fun round(amount: Double) = maxOf(1L, Math.round(amount / 100)) * 100
    private val PER_M2 = doubleArrayOf(240.0, 390.0, 180.0, 460.0, 310.0)
    private const val ID = "sample-"
}
