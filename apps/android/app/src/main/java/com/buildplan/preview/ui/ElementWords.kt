package com.buildplan.preview.ui

import androidx.annotation.StringRes
import com.buildplan.preview.R
import com.buildplan.preview.scene.BundleFact
import com.buildplan.preview.scene.SceneObject

/**
 * The owner's words for a scene element, read off the exporter's machine
 * vocabulary (INTEGRATION-003C, audit cycle 1, C1-03).
 *
 * The scene bundle describes elements in English engineering terms — kinds
 * ("wall", "roof"), fact labels ("Ridge axis", "Eave offset"), enum values
 * ("Gable", "Exterior") and, for an analysed house, fallback names like
 * "Wall main-iwall-1-x-0". The bundle is the analyzer's contract and stays
 * as it is; this file only chooses what the inspector says in Polish:
 *
 * - a headline from the kind and its type ("Ściana zewnętrzna", "Dach
 *   dwuspadowy") — so the type is not repeated as a row; a room keeps the
 *   name the source gave it;
 * - the storey by the source's own Polish name, or by its position;
 * - the facts an owner asks about, with Polish labels and decimal commas.
 *
 * Every word it does not know goes under "Dane techniczne" untranslated,
 * where the export's own terms are the honest record. Nothing is guessed
 * from a name: the mapping is from exact vocabulary to exact words.
 */
object ElementWords {
    /** The headline: what this is. A resource, or the source's own room name. */
    sealed interface Title {
        data class Words(@StringRes val res: Int) : Title
        data class SourceName(val name: String) : Title
    }

    fun title(obj: SceneObject): Title {
        val meta = obj.metadata
        if (obj.kind == "room" && meta != null && meta.label.isNotBlank() && !isFallbackName(obj)) return Title.SourceName(meta.label)
        val type = meta?.facts?.firstOrNull { it.label == "Type" || it.label == "Role" }?.value
        return Title.Words(qualifiedNoun(obj.kind, type) ?: noun(obj.kind))
    }

    /** The exporter names an element it knows nothing more about "<Kind label> <id>": a name only in form. */
    fun isFallbackName(obj: SceneObject): Boolean {
        val meta = obj.metadata ?: return true
        return meta.label.isBlank() || meta.label == "${meta.kindLabel} ${obj.id}" || meta.label.endsWith(" ${obj.id}")
    }

    @StringRes
    fun noun(kind: String): Int = when (kind) {
        "wall" -> R.string.el_wall
        "opening" -> R.string.el_opening
        "room" -> R.string.el_room
        "door" -> R.string.el_door
        "window" -> R.string.el_window
        "surfaceRegion" -> R.string.el_surface
        "roofOpening" -> R.string.el_roof_opening
        "balcony" -> R.string.el_balcony
        "slab" -> R.string.el_slab
        "rooflight" -> R.string.el_rooflight
        "chimney" -> R.string.el_chimney
        "railing" -> R.string.el_railing
        "roof" -> R.string.el_roof
        "stair" -> R.string.el_stair
        com.buildplan.preview.presentation.AtticStory.STAIR -> R.string.el_attic_stair
        "terrace" -> R.string.el_terrace
        "roofPlane" -> R.string.el_roof_plane
        "wallPanel" -> R.string.el_wall_panel
        "linearSolid" -> R.string.el_member
        "platform" -> R.string.el_platform
        else -> R.string.el_other
    }

    @StringRes
    private fun qualifiedNoun(kind: String, type: String?): Int? = when (kind to type) {
        "wall" to "Exterior" -> R.string.el_wall_exterior
        "wall" to "Interior" -> R.string.el_wall_interior
        "roof" to "Flat" -> R.string.el_roof_flat
        "roof" to "Gable" -> R.string.el_roof_gable
        // stage R: a roof of planes that meet in valleys (a T or L junction), or of several forms
        "roof" to "Intersecting", "roof" to "Composite" -> R.string.el_roof_composite
        "slab" to "Balcony" -> R.string.el_balcony
        "slab" to "Terrace", "balcony" to "Terrace" -> R.string.el_terrace
        "wallPanel" to "Dormer cheek" -> R.string.el_dormer_cheek
        "wallPanel" to "Gable frame" -> R.string.el_gable_frame
        "linearSolid" to "Pergola beam" -> R.string.el_pergola_beam
        "linearSolid" to "Pergola post" -> R.string.el_pergola_post
        "linearSolid" to "Fascia" -> R.string.el_fascia
        "linearSolid" to "Coping" -> R.string.el_coping
        else -> null
    }

    /**
     * The storey in the owner's words: the source's own name where the
     * export keeps it before an English gloss ("Parter (ground floor)"),
     * otherwise by position — the lowest is the ground floor.
     */
    sealed interface Storey {
        data class SourceName(val name: String) : Storey
        data object Ground : Storey
        data class Numbered(val number: Int) : Storey
    }

    fun storey(label: String?, index: Int?): Storey? {
        val text = label?.trim().orEmpty()
        if (text.contains(" (")) return Storey.SourceName(text.substringBefore(" (").trim())
        return when {
            index == null -> null
            index <= 0 -> Storey.Ground
            else -> Storey.Numbered(index)
        }
    }

    /** A fact an owner asks about, in Polish; null means it belongs under "Dane techniczne". */
    data class OwnerFact(@StringRes val label: Int, val value: String?, @StringRes val valueRes: Int? = null)

    fun ownerFact(fact: BundleFact): OwnerFact? {
        val label = OWNER_FACTS[fact.label] ?: return null
        return when (fact.label) {
            "Usage" -> USAGE[fact.value.lowercase()]?.let { OwnerFact(label, null, it) }
            // A flat roof's "pitch 0°" and "overhang 0 m" say nothing its name does not (cycle 3, C3-10).
            in ZERO_IS_NOTHING -> if (MEASURE.matches(fact.value) && !isZero(fact.value)) OwnerFact(label, decimalComma(toCentimetres(fact.value))) else null
            else -> if (MEASURE.matches(fact.value)) OwnerFact(label, decimalComma(toCentimetres(fact.value))) else null
        }
    }

    /** The owner facts that are sizes of the element: when the export gives them, the model's extent is not repeated. */
    val SIZE_FACTS: Set<Int> = setOf(
        R.string.fact_length, R.string.fact_width, R.string.fact_height, R.string.fact_thickness, R.string.fact_footprint, R.string.fact_opening_size,
    )

    private val ZERO_IS_NOTHING = setOf("Pitch", "Overhang")

    private fun isZero(value: String): Boolean = Regex("""[\d.]+""").findAll(value).all { it.value.toDoubleOrNull() == 0.0 }

    /** The material in Polish, or null when the export's word is not one this file knows. */
    @StringRes
    fun material(label: String?): Int? = label?.let { MATERIAL[it.trim().lowercase()] ?: MATERIAL[it.substringBefore(" (").trim().lowercase()] }

    /** Whether the export's "material" names an element, not what it is made of: never shown as a material (C3-10). */
    fun isNotAMaterial(label: String): Boolean = label.trim().lowercase() in NOT_A_MATERIAL

    private val NOT_A_MATERIAL = setOf("partition")

    /**
     * Lengths in metres to the centimetre, as every size in the app ("0.448 m" → "0.45 m"): the export
     * keeps millimetres, which read as a precision this model does not have. Areas and angles stay.
     */
    fun toCentimetres(value: String): String {
        if (!value.trimEnd().endsWith(" m")) return value
        return LONG_DECIMAL.replace(value) { m ->
            java.math.BigDecimal(m.value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        }
    }

    private val LONG_DECIMAL = Regex("""\d+\.\d{3,}""")

    /** "4.15 m" → "4,15 m": the decimal point of a number, never of anything else. */
    fun decimalComma(value: String): String = DECIMAL.replace(value) { "${it.groupValues[1]},${it.groupValues[2]}" }

    private val DECIMAL = Regex("""(\d)\.(\d)""")

    /** A measured value: numbers, their separators and a unit — nothing to translate. */
    private val MEASURE = Regex("""^[\d.,\s×x]+\s*(m|m²|m2|°|mm|cm)?$""")

    private val OWNER_FACTS: Map<String, Int> = mapOf(
        "Usage" to R.string.fact_usage,
        "Floor area" to R.string.fact_floor_area,
        "Area" to R.string.fact_area,
        "Length" to R.string.fact_length,
        "Width" to R.string.fact_width,
        "Height" to R.string.fact_height,
        "Thickness" to R.string.fact_thickness,
        "Footprint" to R.string.fact_footprint,
        "Pitch" to R.string.fact_pitch,
        "Sill" to R.string.fact_sill,
        "Opening size" to R.string.fact_opening_size,
        "Openings" to R.string.fact_openings,
        "Overhang" to R.string.fact_overhang,
        "Risers" to R.string.fact_risers,
    )

    private val USAGE: Map<String, Int> = mapOf(
        "bathroom" to R.string.usage_bathroom,
        "bedroom" to R.string.usage_bedroom,
        "boiler" to R.string.usage_boiler,
        "corridor" to R.string.usage_corridor,
        "entry" to R.string.usage_entry,
        "garage" to R.string.usage_garage,
        "hall" to R.string.usage_hall,
        "kitchen" to R.string.usage_kitchen,
        "laundry" to R.string.usage_laundry,
        "living" to R.string.usage_living,
        "pantry" to R.string.usage_pantry,
        "room" to R.string.usage_room,
        "stair" to R.string.usage_stair,
        "wardrobe" to R.string.usage_wardrobe,
    )

    private val MATERIAL: Map<String, Int> = mapOf(
        "dark render" to R.string.material_dark_render,
        "light render" to R.string.material_light_render,
        "rendered wall" to R.string.material_render,
        "timber" to R.string.material_timber,
        "timber cladding" to R.string.material_timber_cladding,
        "dark joinery" to R.string.material_dark_joinery,
        "flat roof membrane" to R.string.material_roof_membrane,
        "roof covering" to R.string.material_roof_covering,
        "concrete slab" to R.string.material_concrete,
        "glazing" to R.string.material_glazing,
        "chimney" to R.string.material_chimney,
        "white render" to R.string.material_light_render,
        "grey render" to R.string.material_grey_render,
        "dark plaster" to R.string.material_dark_render,
        "facing brick" to R.string.material_brick,
        "brick" to R.string.material_brick,
        "roof tile" to R.string.material_roof_tile,
        "terrace paving" to R.string.material_paving,
        "timber decking" to R.string.material_decking,
    )
}
