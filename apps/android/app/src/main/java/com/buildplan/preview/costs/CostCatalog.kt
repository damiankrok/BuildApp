package com.buildplan.preview.costs

import com.buildplan.preview.progress.ConstructionStageKey

/**
 * One category a cost is filed under. The key is stable English and is what a cost stores; the Polish name is a UI
 * label (built in) or the owner's own words (custom). [defaultStage] is only a suggestion the entry card starts the
 * stage with — the owner can change it, and a stage never adds a second amount.
 */
sealed interface CostCategory {
    val key: String
    val defaultStage: ConstructionStageKey?

    data class BuiltIn(override val key: String, override val defaultStage: ConstructionStageKey?) : CostCategory

    /** The owner's own category, kept with the house's costs. */
    data class Custom(override val key: String, val label: String, override val defaultStage: ConstructionStageKey? = null) : CostCategory {
        init {
            require(key.startsWith(PREFIX) && key.length > PREFIX.length) { "a custom category key starts with $PREFIX" }
            require(label.isNotBlank() && label.length <= MAX_LABEL) { "a custom category has a name of 1..$MAX_LABEL characters" }
        }

        companion object {
            const val PREFIX = "custom-"
            const val MAX_LABEL = 40
        }
    }
}

/**
 * The prepared catalog of a Polish single-family build's spending, in the order the work usually runs. Keys are
 * part of the saved format: never rename one; a new category is a new key.
 */
object CostCatalog {
    val BUILT_IN: List<CostCategory.BuiltIn> = listOf(
        CostCategory.BuiltIn("formalities_design", ConstructionStageKey.DESIGN),
        CostCategory.BuiltIn("groundworks_foundations", ConstructionStageKey.FOUNDATIONS),
        CostCategory.BuiltIn("walls", ConstructionStageKey.WALLS),
        CostCategory.BuiltIn("floor_slab", ConstructionStageKey.FLOOR_SLAB),
        CostCategory.BuiltIn("roof", ConstructionStageKey.ROOF),
        CostCategory.BuiltIn("windows_doors_gate", ConstructionStageKey.JOINERY),
        CostCategory.BuiltIn("electrical", ConstructionStageKey.ELECTRICAL),
        CostCategory.BuiltIn("water_sewage", ConstructionStageKey.PLUMBING),
        CostCategory.BuiltIn("heating", ConstructionStageKey.HEATING),
        CostCategory.BuiltIn("plastering", ConstructionStageKey.PLASTERING),
        CostCategory.BuiltIn("screed", ConstructionStageKey.SCREED),
        CostCategory.BuiltIn("drywall", ConstructionStageKey.FINISHING),
        CostCategory.BuiltIn("insulation_facade", ConstructionStageKey.FACADE),
        CostCategory.BuiltIn("flooring", ConstructionStageKey.FINISHING),
        CostCategory.BuiltIn("bathroom_fixtures", ConstructionStageKey.FINISHING),
        CostCategory.BuiltIn("painting", ConstructionStageKey.FINISHING),
        CostCategory.BuiltIn("kitchen_fitted_furniture", ConstructionStageKey.FINISHING),
        CostCategory.BuiltIn("garage", null),
        CostCategory.BuiltIn("site_garden", ConstructionStageKey.GARDEN),
        CostCategory.BuiltIn("equipment_tools", null),
        CostCategory.BuiltIn("transport", null),
        CostCategory.BuiltIn("site_utilities", ConstructionStageKey.SITE_PREPARATION),
    )

    private val byKey = BUILT_IN.associateBy { it.key }

    fun builtIn(key: String): CostCategory.BuiltIn? = byKey[key]

    /** The category a key names: built in first, then the owner's own; null for a key neither knows. */
    fun resolve(key: String, custom: List<CostCategory.Custom>): CostCategory? = byKey[key] ?: custom.firstOrNull { it.key == key }

    /**
     * The chips in the order the card offers them: the categories used most recently first (newest use first), then
     * the rest of the catalog in its order, then the owner's unused categories.
     */
    fun ordered(recentKeys: List<String>, custom: List<CostCategory.Custom>): List<CostCategory> {
        val all: List<CostCategory> = BUILT_IN + custom
        val recent = recentKeys.mapNotNull { key -> all.firstOrNull { it.key == key } }
        return (recent + all).distinctBy { it.key }
    }
}
