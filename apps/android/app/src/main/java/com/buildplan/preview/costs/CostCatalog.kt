package com.buildplan.preview.costs

import com.buildplan.preview.progress.ConstructionStageKey
import java.text.Normalizer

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

    private val marks = Regex("""\p{M}+""")
    private val spaces = Regex("""[\s\p{Z}]+""")
    private val separators = Regex("""[^\p{L}\p{N}]+""")

    /** For matching only. Keep the original label and key on the bill. */
    fun fold(text: String): String = Normalizer.normalize(text.lowercase().replace('ł', 'l'), Normalizer.Form.NFD)
        .replace(marks, "").replace(spaces, " ").trim()

    /** New drafts only. Historical entries and manual choices keep their stored values. */
    fun suggestedType(key: String?, name: String = ""): CostType? {
        // Only a clear leading expense type overrides the category's default.
        if (key == null || key !in byKey) return null
        when (fold(name).takeWhile { it.isLetter() }) {
            "robocizna" -> return CostType.LABOR
            "wynajem", "wypozyczenie", "najem" -> return CostType.RENTAL
            "transport", "dostawa", "dowoz" -> return CostType.TRANSPORT
            "usluga", "uslugi" -> return CostType.SERVICE
        }
        return when (key) {
            "transport" -> CostType.TRANSPORT
            "site_utilities" -> CostType.SERVICE
            "formalities_design", "site_garden" -> when (specificStage(key, name)) {
                ConstructionStageKey.PLOT_PURCHASE -> CostType.OTHER
                ConstructionStageKey.DESIGN -> CostType.SERVICE
                else -> if (key == "formalities_design") CostType.FORMALITIES else null
            }
            else -> null
        }
    }

    fun suggestedStage(key: String?, name: String): ConstructionStageKey? =
        specificStage(key, name) ?: key?.let { byKey[it]?.defaultStage }

    /**
     * Only disambiguate a category that spans several stages. "Projekt zagospodarowania działki"
     * stays under design. A delivery of bricks does not inherit the stage of the goods.
     */
    private fun specificStage(key: String?, name: String): ConstructionStageKey? {
        if (name.isBlank()) return null
        if (key != "formalities_design" && key != "site_garden" && key != "groundworks_foundations") return null
        val words = fold(name).replace(separators, " ").trim().split(' ')
        fun hasStem(stem: String) = words.any { it.startsWith(stem) }
        val purchase = words.indexOfFirst { it.startsWith("zakup") || it.startsWith("kupn") || it.startsWith("nabyci") }
        if (key != "groundworks_foundations" && purchase >= 0) {
            when (words.getOrNull(purchase + 1)) {
                "dzialki", "dzialek", "gruntu", "parceli" -> return ConstructionStageKey.PLOT_PURCHASE
            }
        }
        if (key == "formalities_design") {
            if (hasStem("projekt") || hasStem("adaptacj") || hasStem("architekt")) return ConstructionStageKey.DESIGN
            if (hasStem("pozwolen") || hasStem("zgloszen") || hasStem("zezwolen") ||
                hasStem("formalnos") || ("oplata" in words && "skarbowa" in words) ||
                ("warunki" in words && "zabudowy" in words)) return ConstructionStageKey.PERMITS
        } else if (hasStem("niwelacj") || ("przygotowanie" in words && "terenu" in words) ||
            ("humusu" in words && words.any { it == "zdjecie" || it == "usuniecie" || it == "zebranie" })) {
            return ConstructionStageKey.SITE_PREPARATION
        }
        return null
    }

    // Search terms are deliberately separate from saved labels. They never select a category.
    private val searchWords = mapOf(
        "formalities_design" to "zakup działki pozwolenie zgłoszenie urzędowe opłaty projekt architekt adaptacja notariusz geodeta",
        "groundworks_foundations" to "wykopy roboty ziemne niwelacja terenu humus ławy płyta fundamentowa zbrojenie beton",
        "walls" to "pustaki cegła bloczki zaprawa nadproża nadproże murowanie ściany działowe",
        "floor_slab" to "strop płyta stropowa schody żelbetowe zbrojenie beton",
        "roof" to "więźba dachówka dachówki pokrycie blachodachówka komin rynny membrana",
        "windows_doors_gate" to "stolarka okno okna drzwi brama garażowa rolety parapety",
        "electrical" to "instalacja elektryczna rozdzielnica przewody kable gniazdka oświetlenie",
        "water_sewage" to "instalacja wodna kanalizacyjna hydraulika rury odpływy przyłącza szambo",
        "heating" to "pompa ciepła piec kocioł grzejniki podłogówka ogrzewanie podłogowe",
        "plastering" to "tynk gipsowy cementowy tynki wewnętrzne gładź",
        "screed" to "wylewka posadzka jastrych anhydryt",
        "drywall" to "karton gips płyty gk gipsowo kartonowe regips sufit podwieszany",
        "insulation_facade" to "izolacja styropian wełna mineralna tynk zewnętrzny ocieplenie",
        "flooring" to "panele parkiet płytki podłogowe gres deski listwy",
        "bathroom_fixtures" to "armatura wc umywalka wanna prysznic płytki ścienne",
        "painting" to "farby gruntowanie wałek malarz",
        "kitchen_fitted_furniture" to "meble kuchenne szafki blaty zabudowa",
        "garage" to "wyposażenie garażu",
        "site_garden" to "teren ogród ogrodzenie płot furtka brama wjazdowa podjazd kostka brukowa taras trawnik",
        "equipment_tools" to "wynajem sprzętu wypożyczenie rusztowanie betoniarka narzędzia",
        "transport" to "transport dostawa dostawy dowóz przewóz przesyłka",
        "site_utilities" to "media na budowie prąd budowlany energia woda tymczasowa",
    )
    private val searchTerms = searchWords.mapValues { fold(it.value) }

    /** The search terms' words as they are written: what the built-in keyboard completes from. */
    val vocabulary: List<String> by lazy { searchWords.values.flatMap { it.split(' ') }.distinct() }

    /** All typed words must match the label or its aliases, in any order. */
    fun matches(key: String, label: String, query: String): Boolean {
        if (query.isBlank()) return true
        val haystack = fold(label) + " " + searchTerms[key].orEmpty()
        val needle = fold(query)
        val words = needle.split(separators).filter { it.isNotEmpty() }
        return if (words.isEmpty()) needle in haystack else words.all { it in haystack }
    }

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
