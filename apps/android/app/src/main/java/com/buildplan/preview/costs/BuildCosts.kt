package com.buildplan.preview.costs

import com.buildplan.preview.progress.BuildEvidence
import com.buildplan.preview.progress.BuildPhase
import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.FacadeFinish
import com.buildplan.preview.progress.FinishClaim
import com.buildplan.preview.progress.FinishScope
import com.buildplan.preview.progress.RoomFinish

/**
 * What the paid bills say about how far the house has got (`progress.BuildState`). Read from a cost's category, its
 * name and what it is for — nothing is asked, and nothing is written back.
 *
 * The category decides which work it is; the name only tells apart works that share one category (digging, footings
 * and slab; plaster and gładź; a fence and a lawn). Names are matched folded (`CostCatalog.fold`), by the beginnings of
 * their words, so "Wykopanie ław", "wykop pod lawy" and "WYKOP" are one thing. A name that says nothing means the usual
 * work of its category is done. Accessories ("drobne") prove nothing: a bucket is not a wall.
 */
internal object BuildCosts {
    fun evidence(book: CostBook, choices: CostTargetChoices): BuildEvidence = evidence(book.costs, choices)

    fun evidence(costs: List<Cost>, choices: CostTargetChoices): BuildEvidence = costs
        .sortedWith(compareBy({ it.date }, { it.createdAtEpochMs }))
        .fold(BuildEvidence.NONE) { sum, cost ->
            val next = evidence(cost, choices)
            // Walls paid for once the floor lies are the walls on it.
            sum + if (next.structure == BuildPhase.WALLS && (sum.structure ?: BuildPhase.SITE) >= BuildPhase.FLOOR_SLAB) BuildEvidence(BuildPhase.UPPER_WALLS) else next
        }

    fun evidence(cost: Cost, choices: CostTargetChoices): BuildEvidence {
        if (cost.minor) return BuildEvidence.NONE
        val name = Words(cost.name)
        // Paid ahead: the money is gone, the work is not done.
        if (name.has("zaliczk", "zadatek", "zadatk", "przedplat")) return BuildEvidence.NONE
        return when (cost.categoryKey) {
            "formalities_design" -> BuildEvidence.NONE
            "site_garden" -> garden(name)
            "site_utilities" -> BuildEvidence(BuildPhase.SITE, levelled = name.levels)
            "groundworks_foundations" -> BuildEvidence(groundworks(name), levelled = name.levels)
            "walls" -> BuildEvidence(if (name.has("fundament")) BuildPhase.FOUNDATION_WALLS else if (name.has("poddasz", "pietr", "szczyt", "kolank") || upstairs(cost, choices)) BuildPhase.UPPER_WALLS else BuildPhase.WALLS)
            "floor_slab" -> BuildEvidence(if (name.has("dach", "poddasz", "skos", "stropodach", "strych")) BuildPhase.ROOF_SLAB else BuildPhase.FLOOR_SLAB)
            "roof" -> BuildEvidence(BuildPhase.ROOF)
            "windows_doors_gate" -> BuildEvidence(BuildPhase.JOINERY)
            // A connection to the street is dug beside the house and says nothing about the house.
            "electrical", "water_sewage", "heating" ->
                BuildEvidence(if (name.has("przylacz", "szamb", "studni", "oczyszczaln")) BuildPhase.SITE else BuildPhase.JOINERY)
            "plastering" -> if (name.outside) facade(name) else inside(cost, choices, wall(name, RoomFinish.PLASTER))
            "screed" -> inside(cost, choices, RoomFinish.PLASTER)
            // A hung ceiling leaves the walls as they are.
            "drywall" -> if (name.has("sufit") && !name.has("scian")) BuildEvidence(BuildPhase.JOINERY)
                else inside(cost, choices, wall(name, RoomFinish.BOARDS))
            "insulation_facade" -> facade(name)
            "painting" -> if (name.outside) facade(name) else inside(cost, choices, RoomFinish.PAINT)
            "flooring", "bathroom_fixtures", "kitchen_fitted_furniture" -> inside(cost, choices, RoomFinish.PAINT)
            // Bought with tools or under a category of one's own, a robot that mows still mows.
            // The garage's fittings, tools, transport and the owner's own categories: only the stage chosen for them speaks.
            else -> if (name.has("robot") && name.has("kos", "traw", "ogrod")) BuildEvidence(lawn = true, mower = true) else cost.stage?.let { stageOf(it, cost, choices) } ?: BuildEvidence.NONE
        }
    }

    private fun upstairs(cost: Cost, choices: CostTargetChoices): Boolean {
        val key = (cost.target as? CostTarget.Storey)?.storeyKey ?: return false
        val level = choices.plan.storeyOf(key)?.levelIndex ?: return false
        return level > choices.plan.storeys.minOf { it.levelIndex }
    }

    private fun stageOf(stage: ConstructionStageKey, cost: Cost, choices: CostTargetChoices): BuildEvidence = when (stage) {
        // A designer's bill filed under an own category builds nothing, exactly as in the catalogue's.
        ConstructionStageKey.PLOT_PURCHASE, ConstructionStageKey.DESIGN, ConstructionStageKey.PERMITS -> BuildEvidence.NONE
        ConstructionStageKey.FOUNDATIONS -> BuildEvidence(groundworks(Words(cost.name)))
        ConstructionStageKey.GARDEN -> garden(Words(cost.name))
        ConstructionStageKey.PLASTERING -> inside(cost, choices, wall(Words(cost.name), RoomFinish.PLASTER))
        ConstructionStageKey.FINISHING -> inside(cost, choices, wall(Words(cost.name), RoomFinish.PAINT))
        else -> BuildEvidence.of(stage, 1.0, true)
    }

    private fun groundworks(name: Words): BuildPhase {
        val dig = name.first("wykop", "kopan", "kopark", "ziemn", "humus", "urob", "odwodnien")
        val strip = name.first("law", "zbrojen", "szalun", "strzemion", "beton", "stop", "drut", "stal", "pret")
        val wall = name.first("blocz", "murowan", "sciany", "sciana", "scian", "zasyp", "izolacj", "hydroizolacj", "styro", "dysperb", "papa", "papy")
        val slab = name.first("plyt", "chudziak", "chudy", "podbudow", "podsypk")
        // "Wykop pod ławy" is a hole; "wykop i ławy" is both.
        if (dig != null) {
            val rest = listOfNotNull(strip, wall, slab, name.first("fundament")).filter { it > dig }
            if (rest.isEmpty() || !name.joined(dig, rest.min())) return BuildPhase.EXCAVATION
        }
        return when {
            slab != null -> BuildPhase.BASE_SLAB
            wall != null -> BuildPhase.FOUNDATION_WALLS
            strip != null -> BuildPhase.FOOTINGS
            name.has("niwelacj", "wyrown", "rownani", "geode", "tyczen", "wytyczen", "ogrodz") -> BuildPhase.SITE
            else -> BuildPhase.BASE_SLAB
        }
    }

    private fun wall(name: Words, usual: RoomFinish): RoomFinish = when {
        name.has("glad") || name.has("szpachl") && usual != RoomFinish.BOARDS -> RoomFinish.SMOOTH
        name.has("regip", "karton", "gk", "gkb", "gkbi", "rigips") -> RoomFinish.BOARDS
        name.has("tynk") -> RoomFinish.PLASTER
        else -> usual
    }

    private fun inside(cost: Cost, choices: CostTargetChoices, finish: RoomFinish): BuildEvidence {
        val scopes: List<FinishScope> = when (val t = cost.target) {
            CostTarget.WholeHouse -> listOf(FinishScope.House)
            CostTarget.Outside -> emptyList()
            is CostTarget.Storey -> listOfNotNull((choices.plan.storeyOf(t.storeyKey)?.levelId
                ?: choices.plan.storeys.firstOrNull { "LEVEL#${it.levelIndex}" == t.storeyKey }?.levelId)?.let(FinishScope::Level))
            // A room the model no longer has is not guessed at: the bill still says the house stands.
            is CostTarget.Rooms -> t.rooms.mapNotNull { choices.plan.resolve(it)?.id }.map(FinishScope::Room)
        }
        return BuildEvidence(BuildPhase.JOINERY, scopes.map { FinishClaim(it, finish) })
    }

    private fun facade(name: Words): BuildEvidence = when {
        name.has("fundament") -> BuildEvidence(BuildPhase.FOUNDATION_WALLS)
        name.has("poddasz", "dach", "strop", "skos") -> BuildEvidence(BuildPhase.ROOF)
        name.has("podlog", "posadzk") -> BuildEvidence(BuildPhase.JOINERY)
        name.has("tynk", "elewac", "farb", "malow", "deska", "desek", "kamien", "plytk", "klinkier", "podbitk") ->
            BuildEvidence(BuildPhase.JOINERY, facade = FacadeFinish.DONE)
        name.has("styro", "weln", "ociepl", "docieplen", "izolacj", "siatk", "klej", "kolk", "grafit") ->
            BuildEvidence(BuildPhase.JOINERY, facade = FacadeFinish.INSULATION)
        else -> BuildEvidence(BuildPhase.JOINERY, facade = FacadeFinish.DONE)
    }

    private fun garden(name: Words): BuildEvidence = when {
        name.has("zakup", "kupn", "nabyci") && name.has("dzialk", "grunt", "parcel") -> BuildEvidence.NONE
        name.levels -> BuildEvidence(BuildPhase.SITE, levelled = true)
        name.has("humus") || name.has("przygotowan") && name.has("teren") -> BuildEvidence(BuildPhase.SITE)
        // The machine comes to a lawn (1433).
        name.has("robot", "kosiark", "automower", "mammotion", "landroid") -> BuildEvidence(lawn = true, mower = name.has("robot", "automower", "mammotion", "landroid", "automat"))
        name.has("taras", "trawn", "traw", "ogrod", "rosl", "drzew", "krzew", "nasadz", "sadzon") && !name.has("ogrodz") -> BuildEvidence(lawn = true)
        name.has("ogrodz", "plot", "furtk", "bram", "siatk", "slupk", "przesl") -> BuildEvidence(fence = true)
        // Paving is laid before the garden: the earth stays.
        name.has("kostk", "podjazd", "bruk", "krawezn", "obrzez") -> BuildEvidence.NONE
        else -> BuildEvidence(lawn = true)
    }

    /** A name's folded words. */
    private class Words(text: String) {
        private val folded = CostCatalog.fold(text)
        private val at = Regex("""[\p{L}\p{N}]+""").findAll(folded).toList()
        val outside get() = has("zewn", "elewac", "fasad")
        /** The plot is made even. */
        val levels get() = has("niwelacj", "wyrown", "rownani")

        fun has(vararg stems: String) = first(*stems) != null

        /** Where the first word beginning with one of [stems] stands. "gk" and the like are words, not beginnings. */
        fun first(vararg stems: String): Int? = at.indexOfFirst { w ->
            stems.any { if (it.length <= 4 && it.startsWith("gk")) w.value == it else w.value.startsWith(it) }
        }.takeIf { it >= 0 }

        /** Two works in one bill: "i", "oraz", "z", a plus, a comma or a stroke between them. */
        fun joined(a: Int, b: Int): Boolean {
            if (at.subList(a + 1, b).any { it.value in AND }) return true
            return folded.substring(at[a].range.last + 1, at[b].range.first).any { it in "+,/&;" }
        }
    }

    private val AND = setOf("i", "oraz", "z", "ze", "plus")
}
