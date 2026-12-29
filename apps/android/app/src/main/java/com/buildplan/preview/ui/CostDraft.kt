package com.buildplan.preview.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CostCategory
import com.buildplan.preview.costs.CostPlan
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.CurrencyCode
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.Quantity
import com.buildplan.preview.costs.RoomRef
import com.buildplan.preview.costs.RoomShare
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.progress.ConstructionStageKey
import java.time.LocalDate
import kotlin.reflect.KProperty

/** A field's text read and written as a plain string; writing puts the caret at its end. */
private operator fun TextFieldState.getValue(owner: Any?, property: KProperty<*>): String = text.toString()
private operator fun TextFieldState.setValue(owner: Any?, property: KProperty<*>, value: String) = setTextAndPlaceCursorAtEnd(value)

/** Optional context for a new cost. An empty stage key means an explicit "Bez etapu". */
data class CostPreset(
    val target: CostTarget,
    val category: CostCategory? = null,
    val stageKey: String? = null,
    val type: CostType? = null,
)

/** The four kinds of target the entry card offers. */
enum class TargetKind { HOUSE, STOREY, ROOMS, OUTSIDE }

/**
 * What the entry card holds while the owner types: kept by [CostsViewModel] so a rotation does not lose it. Every
 * field starts empty unless there is a real value to start from (an edited cost, today's date): nothing that looks
 * measured is filled in for the owner.
 */
class CostDraft(
    val editing: Cost?,
    today: LocalDate,
    val currency: CurrencyCode = CurrencyCode.PLN,
    preset: CostPreset? = null,
    private val initialTarget: CostTarget? = editing?.target ?: preset?.target,
    private val savedPlan: CostPlan? = null,
    /** 1419: an earlier bill to be recorded once more, as of today; its note and quantity were about that one. */
    repeated: Cost? = null,
) {
    private val source: Cost? = editing ?: repeated
    var amountText by mutableStateOf(source?.let { com.buildplan.preview.costs.MoneyText.editable(it.amount) } ?: "")
    /**
     * The texts typed into the card, with their carets (1415): one state for the field that shows them and for the
     * keyboard that writes them, kept here so a rotation loses neither.
     */
    val nameField = TextFieldState(source?.name ?: "")
    val noteField = TextFieldState(editing?.note ?: "")
    val quantityField = TextFieldState(editing?.quantity?.let { Quantity.format(it.thousandths) } ?: "")
    var name: String by nameField
    var date by mutableStateOf(editing?.date ?: today)
    var categoryKey by mutableStateOf(source?.categoryKey ?: preset?.category?.key)
    var minor by mutableStateOf(source?.minor ?: false)
    var targetKind by mutableStateOf(
        when (initialTarget) {
            null, CostTarget.WholeHouse -> TargetKind.HOUSE
            CostTarget.Outside -> TargetKind.OUTSIDE
            is CostTarget.Storey -> TargetKind.STOREY
            is CostTarget.Rooms -> TargetKind.ROOMS
        },
    )
    var storeyKey by mutableStateOf((initialTarget as? CostTarget.Storey)?.storeyKey)
    var shares by mutableStateOf((initialTarget as? CostTarget.Rooms)?.shares ?: emptyList())
    var equalAmounts by mutableStateOf((initialTarget as? CostTarget.Rooms)?.equalAmounts == true)
        private set

    // A type or stage supplied by a filtered list or an edit survives category changes.
    // New entries can return to suggestions, including after an explicit "Bez etapu".
    private var fixedType by mutableStateOf(source?.type ?: preset?.type)
    val typeChosen: Boolean get() = fixedType != null
    val suggestedType by derivedStateOf { CostCatalog.suggestedType(categoryKey, name) ?: CostType.MATERIAL }
    val type: CostType get() = fixedType ?: suggestedType
    private var fixedStage by mutableStateOf(if (source != null) source.stage else preset?.stageKey?.let { ConstructionStageKey.of(it) })
    var stageChosen by mutableStateOf(source != null || preset?.stageKey != null)
        private set
    private var defaultStage by mutableStateOf(preset?.category?.defaultStage)
    val suggestedStage by derivedStateOf {
        CostCatalog.suggestedStage(categoryKey, name) ?: defaultStage
    }
    val stage: ConstructionStageKey? get() = if (stageChosen) fixedStage else suggestedStage
    var quantityText: String by quantityField
    var unit by mutableStateOf(editing?.quantity?.unit)
    var note: String by noteField
    /** The pages of its receipt, by their files. A repeated bill has its own receipt, and its own warranty. */
    var receipts by mutableStateOf(editing?.receipts ?: emptyList())
    /** A whole number of years from the bill's day follows that day; a warranty to a day of its own does not. */
    var warrantyYears: Int? by mutableStateOf(editing?.warrantyUntil?.let { end -> (1..WARRANTY_MOST).firstOrNull { editing.date.plusYears(it.toLong()) == end } })
        private set
    private var warrantyDay: LocalDate? by mutableStateOf(editing?.warrantyUntil?.takeIf { warrantyYears == null })
    val warrantyUntil: LocalDate? get() = warrantyYears?.let { date.plusYears(it.toLong()) } ?: warrantyDay

    fun warranty(years: Int?) { warrantyYears = years; warrantyDay = null }
    fun warrantyTo(day: LocalDate) { warrantyYears = null; warrantyDay = day }
    var moreOpen by mutableStateOf(editing?.let { it.quantity != null || it.note != null || it.receipts.isNotEmpty() || it.warrantyUntil != null } ?: false)

    // Capture once, including a target preselected by statistics or resolved from a legacy plan.
    // UI expansion, focus and explicit reselection of the same stage do not change the stored bill.
    private fun fields() = listOf(amountText, name, date, categoryKey, minor, targetKind, storeyKey,
        shares, equalAmounts, type, stage, quantityText, unit, note, receipts, warrantyUntil)
    private val initial = fields()
    val hasChanges: Boolean get() = fields() != initial

    var discardRequested by mutableStateOf(false)
    var deleteRequested by mutableStateOf(false)

    val amount by derivedStateOf { Money.parse(amountText, currency)?.takeIf { it.isPositive } }

    // The accessible slider and the visible room amounts share the same exact allocation.
    val splitAmounts by derivedStateOf {
        val total = amount ?: Money.zero(currency)
        val original = editing?.target as? CostTarget.Rooms
        when {
            shares.isEmpty() -> emptyList()
            original != null && savedPlan != null && target == initialTarget -> savedPlan.resolveAmounts(original, total)
            else -> Shares.allocate(total, shares.map { it.basisPoints }, equalAmounts)
        }
    }

    val amountInvalid: Boolean get() = amountText.isNotBlank() && amount == null

    val quantity: Quantity? get() = Quantity.parseThousandths(quantityText)?.let { q -> unit?.let { Quantity(q, it) } }

    val quantityInvalid: Boolean get() = quantityText.isNotBlank() && quantity == null

    fun chooseCategory(category: CostCategory) {
        categoryKey = category.key
        defaultStage = category.defaultStage
    }

    fun suggestStage(category: CostCategory?) {
        defaultStage = category?.defaultStage
        stageChosen = false
    }

    fun chooseType(value: CostType?) {
        fixedType = value
    }

    fun chooseStage(key: ConstructionStageKey?) {
        fixedStage = key
        stageChosen = true
    }

    /**
     * Pick or unpick a room (a plan region, or a K1 table row); the split goes back to equal shares in the picking
     * order. Picking a room makes the cost a rooms cost, also when a storey or the whole house was chosen before;
     * unpicking the last leaves nothing chosen (the card asks), never quietly the whole house.
     */
    fun toggleRoom(room: RoomRef) {
        val rooms = if (targetKind == TargetKind.ROOMS) shares.map { it.room } else emptyList()
        val next = if (rooms.any { it.identity == room.identity }) rooms.filterNot { it.identity == room.identity } else rooms + room
        targetKind = TargetKind.ROOMS
        storeyKey = null
        resetShares(next)
    }

    /** The plan's exterior walls were tapped: the whole storey, or — tapped again — nothing. */
    fun toggleStorey(key: String) {
        if (targetKind == TargetKind.STOREY && storeyKey == key) {
            targetKind = TargetKind.ROOMS
            storeyKey = null
        } else {
            targetKind = TargetKind.STOREY
            storeyKey = key
        }
        resetShares(emptyList())
    }

    /** A place money went to before, taken again with one touch. */
    fun chooseTarget(again: CostTarget) {
        when (again) {
            CostTarget.WholeHouse -> chooseKind(TargetKind.HOUSE)
            CostTarget.Outside -> chooseKind(TargetKind.OUTSIDE)
            is CostTarget.Storey -> { chooseKind(TargetKind.STOREY); storeyKey = again.storeyKey }
            is CostTarget.Rooms -> { chooseKind(TargetKind.ROOMS); shares = again.shares; equalAmounts = again.equalAmounts }
        }
    }

    /** "Cały dom" or "Na zewnątrz": the plan's selection is let go. */
    fun chooseKind(kind: TargetKind) {
        targetKind = kind
        if (kind != TargetKind.STOREY) storeyKey = null
        if (kind != TargetKind.ROOMS) resetShares(emptyList())
    }

    private fun resetShares(rooms: List<RoomRef>) {
        shares = Shares.reset(rooms)
        equalAmounts = rooms.size >= 3 && Shares.FULL % rooms.size != 0
    }

    fun equalShares() {
        resetShares(shares.map { it.room })
    }

    val equalRoomCount: Int get() = if (equalAmounts) shares.size else 0

    val splitIsEqual: Boolean get() = shares.isNotEmpty() &&
        (equalAmounts || (Shares.FULL % shares.size == 0 && shares.all { it.basisPoints == Shares.FULL / shares.size }))

    fun setShareBasisPoints(bp: List<Int>) {
        if (bp.size != shares.size || bp.any { it !in 0..Shares.FULL } || bp.sum() != Shares.FULL) return
        if (shares.indices.all { bp[it] == shares[it].basisPoints }) return
        equalAmounts = false
        shares = shares.zip(bp).map { (s, p) -> RoomShare(s.room, p) }
    }

    /** The room [index]'s share moved by [deltaBp], taken from or given to its neighbour (accessibility actions). */
    fun nudgeShare(index: Int, deltaBp: Int) {
        if (shares.size < 2 || index !in shares.indices) return
        val bp = shares.map { it.basisPoints }
        val moved = if (index < bp.size - 1) {
            Shares.moveDivider(bp, index, bp.take(index + 1).sum() + deltaBp, step = 1)
        } else {
            Shares.moveDivider(bp, index - 1, bp.take(index).sum() - deltaBp, step = 1)
        }
        setShareBasisPoints(moved)
    }

    val target: CostTarget?
        get() = when (targetKind) {
            TargetKind.HOUSE -> CostTarget.WholeHouse
            TargetKind.OUTSIDE -> CostTarget.Outside
            TargetKind.STOREY -> storeyKey?.let { CostTarget.Storey(it) }
            TargetKind.ROOMS -> shares.takeIf { it.isNotEmpty() }?.let { CostTarget.Rooms(it, equalAmounts) }
        }

    val canSave: Boolean get() = amount != null && categoryKey != null && target != null && !quantityInvalid

    /**
     * The cost this draft records, or null while it cannot be saved. A blank name takes the category's name
     * ([fallbackName]); an edit keeps its id and first-recorded time.
     */
    fun toCost(id: String, nowMs: Long, fallbackName: String): Cost? {
        val money = amount ?: return null
        val key = categoryKey ?: return null
        // A plan may consolidate several old table rooms into one polygon. Editing the
        // note or date must not consolidate their historical assignments on disk.
        val selected = target ?: return null
        val t = if (editing != null && selected == initialTarget) editing.target else selected
        if (quantityInvalid) return null
        val n = name.trim().ifEmpty { fallbackName.trim() }.take(Cost.MAX_NAME).trim()
        if (n.isEmpty()) return null
        return Cost(
            id = editing?.id ?: id,
            name = n,
            amount = money,
            date = date,
            categoryKey = key,
            minor = minor,
            target = t,
            type = type,
            stage = stage,
            quantity = quantity,
            note = note.trim().take(Cost.MAX_NOTE).trim().ifEmpty { null },
            createdAtEpochMs = editing?.createdAtEpochMs ?: nowMs,
            updatedAtEpochMs = maxOf(nowMs, editing?.createdAtEpochMs ?: nowMs),
            receipts = receipts,
            warrantyUntil = warrantyUntil,
        )
    }

    private companion object { const val WARRANTY_MOST = 30 }
}
