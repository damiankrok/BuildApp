package com.buildplan.preview.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.buildplan.preview.PRODUCT_LOCALE
import com.buildplan.preview.R
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.costs.CostCategory
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostRegion
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.QuantityUnit
import com.buildplan.preview.costs.RegionName
import com.buildplan.preview.costs.RoomRef
import com.buildplan.preview.costs.StoreyChoice
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The Polish words of the cost record: categories, units, types, storeys, targets (K1). */

/** A built-in category's Polish name; null for a key the catalog does not know. */
@StringRes
fun builtInCategoryRes(key: String): Int? = when (key) {
    "formalities_design" -> R.string.costs_cat_formalities_design
    "groundworks_foundations" -> R.string.costs_cat_groundworks_foundations
    "walls" -> R.string.costs_cat_walls
    "floor_slab" -> R.string.costs_cat_floor_slab
    "roof" -> R.string.costs_cat_roof
    "windows_doors_gate" -> R.string.costs_cat_windows_doors_gate
    "electrical" -> R.string.costs_cat_electrical
    "water_sewage" -> R.string.costs_cat_water_sewage
    "heating" -> R.string.costs_cat_heating
    "plastering" -> R.string.costs_cat_plastering
    "screed" -> R.string.costs_cat_screed
    "drywall" -> R.string.costs_cat_drywall
    "insulation_facade" -> R.string.costs_cat_insulation_facade
    "flooring" -> R.string.costs_cat_flooring
    "bathroom_fixtures" -> R.string.costs_cat_bathroom_fixtures
    "painting" -> R.string.costs_cat_painting
    "kitchen_fitted_furniture" -> R.string.costs_cat_kitchen_fitted_furniture
    "garage" -> R.string.costs_cat_garage
    "site_garden" -> R.string.costs_cat_site_garden
    "equipment_tools" -> R.string.costs_cat_equipment_tools
    "transport" -> R.string.costs_cat_transport
    "site_utilities" -> R.string.costs_cat_site_utilities
    else -> null
}

@Composable
fun categoryLabel(category: CostCategory): String = when (category) {
    is CostCategory.Custom -> category.label
    is CostCategory.BuiltIn -> builtInCategoryRes(category.key)?.let { stringResource(it) } ?: category.key
}

@Composable
fun categoryLabel(key: String, custom: List<CostCategory.Custom>): String =
    CostCatalog.resolve(key, custom)?.let { categoryLabel(it) } ?: stringResource(R.string.costs_cat_unknown)

@StringRes
fun QuantityUnit.labelRes(): Int = when (this) {
    QuantityUnit.PIECE -> R.string.costs_unit_pcs
    QuantityUnit.KILOGRAM -> R.string.costs_unit_kg
    QuantityUnit.TONNE -> R.string.costs_unit_t
    QuantityUnit.METRE -> R.string.costs_unit_m
    QuantityUnit.SQUARE_METRE -> R.string.costs_unit_m2
    QuantityUnit.CUBIC_METRE -> R.string.costs_unit_m3
    QuantityUnit.LITRE -> R.string.costs_unit_l
    QuantityUnit.PACK -> R.string.costs_unit_pack
}

@StringRes
fun CostType.labelRes(): Int = when (this) {
    CostType.MATERIAL -> R.string.costs_type_material
    CostType.LABOR -> R.string.costs_type_labor
    CostType.SERVICE -> R.string.costs_type_service
    CostType.TRANSPORT -> R.string.costs_type_transport
    CostType.RENTAL -> R.string.costs_type_rental
    CostType.FORMALITIES -> R.string.costs_type_formalities
    CostType.OTHER -> R.string.costs_type_other
}

/** A storey in the owner's words: the room table's heading, or the scene level's words. */
@Composable
fun storeyLabel(choice: StoreyChoice): String = when (choice.role) {
    "GROUND" -> stringResource(R.string.costs_storey_ground)
    "ATTIC" -> stringResource(R.string.costs_storey_attic)
    "UPPER" -> stringResource(R.string.costs_storey_upper)
    "BASEMENT" -> stringResource(R.string.costs_storey_basement)
    null -> ElementWords.storey(choice.levelLabel, choice.levelIndex)?.let { storeyText(it) } ?: choice.key
    else -> choice.role
}

@Composable
fun storeyLabel(key: String, choices: CostTargetChoices): String =
    choices.storey(key)?.let { storeyLabel(it) } ?: when {
        key == "GROUND" -> stringResource(R.string.costs_storey_ground)
        key == "ATTIC" -> stringResource(R.string.costs_storey_attic)
        else -> key
    }

/** A room by its table key, with what the table says; a key the table no longer has is still named. */
@Composable
fun roomLabel(key: String, choices: CostTargetChoices): String =
    choices.room(key)?.label ?: stringResource(R.string.costs_room_unknown, key)

/**
 * A plan region's name (K1.5): the table rows it is, joined ("Hol / Kuchnia / Salon + Jadalnia" for an open plan);
 * readings that both fit, said as such ("Hol lub Pokój") unless they share one name; otherwise the model's own word
 * for it, or its area ("Pomieszczenie 5,8 m²").
 */
@Composable
fun regionLabel(region: CostRegion, choices: CostTargetChoices, short: Boolean = false): String {
    LocalOwnerNames.current[region.id]?.let { return it }
    fun rows(keys: List<String>) = keys.map { k -> choices.room(k)?.label ?: k }.joinToString(" / ")
    return when (val n = region.name) {
        is RegionName.Table -> rows(n.keys)
        is RegionName.Ambiguous -> {
            val readings = n.readings.map { rows(it) }.distinct()
            if (readings.size == 1) {
                readings[0]
            } else {
                readings.drop(1).fold(readings[0]) { acc, r -> stringResource(R.string.costs_region_or, acc, r) }
            }
        }
        // inside its own outline on the plan an unnamed room is just its area ("5,8 m²")
        RegionName.Unnamed -> region.region.usage ?: String.format(PRODUCT_LOCALE, "%.1f", region.region.areaM2).let {
            stringResource(if (short) R.string.costs_area else R.string.costs_region_area, it)
        }
    }
}

/**
 * The room of a saved share: its region's name when the plan resolves it; else what the room table calls its keys
 * (a K1 cost, or a room the model no longer has); else that it is gone from the model.
 */
@Composable
fun roomLabel(room: RoomRef, choices: CostTargetChoices): String {
    choices.plan.resolve(room)?.let { return regionLabel(it, choices) }
    if (room.tableKeys.isNotEmpty()) return room.tableKeys.map { roomLabel(it, choices) }.joinToString(" / ")
    return stringResource(R.string.costs_region_gone)
}

/** "29,52" — an area as the page prints it, Polish decimal comma. */
fun areaText(areaM2: Double): String = String.format(PRODUCT_LOCALE, "%.2f", areaM2).trimEnd('0').trimEnd(',')

/** "33,34" — basis points as a percentage, exact, no trailing zeros. */
fun percentText(basisPoints: Int): String {
    val whole = basisPoints / 100
    val rest = (basisPoints % 100).toString().padStart(2, '0').trimEnd('0')
    return if (rest.isEmpty()) whole.toString() else "$whole,$rest"
}

/** Equal thirds are all ⅓, even though a manual percentage slider has only two decimal places. */
internal fun sharePercentText(basisPoints: Int, equalRoomCount: Int): String =
    if (equalRoomCount > 0 && Shares.FULL % equalRoomCount != 0) {
        "≈" + percentText((Shares.FULL + equalRoomCount / 2) / equalRoomCount)
    } else percentText(basisPoints)

/** The target in one short line. */
@Composable
fun targetText(target: CostTarget, choices: CostTargetChoices): String = when (target) {
    CostTarget.WholeHouse -> stringResource(R.string.costs_target_house)
    CostTarget.Outside -> stringResource(R.string.costs_target_outside)
    is CostTarget.Storey -> storeyLabel(target.storeyKey, choices)
    is CostTarget.Rooms -> target.rooms.map { roomLabel(it, choices) }.joinToString(", ")
}

/** "8 grudnia 2026" in Polish, whatever the phone's language. */
fun dayText(date: LocalDate): String = DateTimeFormatter.ofPattern("d MMMM yyyy", PRODUCT_LOCALE).format(date)

/** A short day for a list row: "8 gru". */
fun shortDayText(date: LocalDate): String = DateTimeFormatter.ofPattern("d MMM", PRODUCT_LOCALE).format(date)

/**
 * The colours rooms take in a split, by the order they were picked: distinct hues of the same lightness, legible on
 * the dark sheet and on the plan's light floors. A colour is never the only sign: on the plan every chosen room also
 * carries its share as a badge beside its name, and TalkBack hears the name, the share and the amount.
 */
object RoomColors {
    private val palette = listOf(
        Color(0xFF7FE3C4), // mint
        Color(0xFFF2B66D), // amber
        Color(0xFF79B8F2), // sky
        Color(0xFFEE8FB0), // rose
        Color(0xFFB39DF2), // lilac
        Color(0xFFC5E37F), // lime
        Color(0xFFF29A79), // coral
        Color(0xFF6FD3D8), // teal
    )

    fun of(order: Int): Color = palette[Math.floorMod(order, palette.size)]
}
