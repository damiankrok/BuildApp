package com.buildplan.preview.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostCategory
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostType
import com.buildplan.preview.costs.CurrencyCode
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.Quantity
import com.buildplan.preview.costs.RoomShare
import com.buildplan.preview.costs.Shares
import com.buildplan.preview.progress.ConstructionStageKey
import java.time.LocalDate

/** The four kinds of target the entry card offers. */
enum class TargetKind { HOUSE, STOREY, ROOMS, OUTSIDE }

/**
 * What the entry card holds while the owner types: kept by [CostsViewModel] so a rotation does not lose it. Every
 * field starts empty unless there is a real value to start from (an edited cost, today's date): nothing that looks
 * measured is filled in for the owner.
 */
class CostDraft(val editing: Cost?, today: LocalDate, private val currency: CurrencyCode = CurrencyCode.PLN) {
    var amountText by mutableStateOf(editing?.let { com.buildplan.preview.costs.MoneyText.editable(it.amount) } ?: "")
    var name by mutableStateOf(editing?.name ?: "")
    var date by mutableStateOf(editing?.date ?: today)
    var categoryKey by mutableStateOf(editing?.categoryKey)
    var minor by mutableStateOf(editing?.minor ?: false)
    var targetKind by mutableStateOf(
        when (editing?.target) {
            null, CostTarget.WholeHouse -> TargetKind.HOUSE
            CostTarget.Outside -> TargetKind.OUTSIDE
            is CostTarget.Storey -> TargetKind.STOREY
            is CostTarget.Rooms -> TargetKind.ROOMS
        },
    )
    var storeyKey by mutableStateOf((editing?.target as? CostTarget.Storey)?.storeyKey)
    var shares by mutableStateOf((editing?.target as? CostTarget.Rooms)?.shares ?: emptyList())
    var type by mutableStateOf(editing?.type ?: CostType.MATERIAL)
    var stage by mutableStateOf(editing?.stage)

    /** False until the owner picks a stage: a category change then moves the stage to that category's suggestion. */
    var stageChosen by mutableStateOf(editing != null)
    var quantityText by mutableStateOf(editing?.quantity?.let { Quantity.format(it.thousandths) } ?: "")
    var unit by mutableStateOf(editing?.quantity?.unit)
    var note by mutableStateOf(editing?.note ?: "")
    var moreOpen by mutableStateOf(editing?.let { it.quantity != null || it.note != null || it.type != CostType.MATERIAL } ?: false)

    val amount: Money? get() = Money.parse(amountText, currency)?.takeIf { it.isPositive }

    val amountInvalid: Boolean get() = amountText.isNotBlank() && amount == null

    val quantity: Quantity? get() = Quantity.parseThousandths(quantityText)?.let { q -> unit?.let { Quantity(q, it) } }

    val quantityInvalid: Boolean get() = quantityText.isNotBlank() && quantity == null

    fun chooseCategory(category: CostCategory) {
        categoryKey = category.key
        if (!stageChosen) stage = category.defaultStage
    }

    fun chooseStage(key: ConstructionStageKey?) {
        stage = key
        stageChosen = true
    }

    /** Pick or unpick a room; the split goes back to equal shares in the picking order. */
    fun toggleRoom(key: String) {
        val keys = shares.map { it.roomKey }
        shares = Shares.reset(if (key in keys) keys - key else keys + key)
    }

    fun equalShares() {
        shares = Shares.reset(shares.map { it.roomKey })
    }

    fun setShareBasisPoints(bp: List<Int>) {
        if (bp.size != shares.size || bp.sum() != Shares.FULL) return
        shares = shares.zip(bp).map { (s, p) -> RoomShare(s.roomKey, p) }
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
            TargetKind.ROOMS -> shares.takeIf { it.isNotEmpty() }?.let { CostTarget.Rooms(it) }
        }

    val canSave: Boolean get() = amount != null && categoryKey != null && target != null && !quantityInvalid

    /**
     * The cost this draft records, or null while it cannot be saved. A blank name takes the category's name
     * ([fallbackName]); an edit keeps its id and first-recorded time.
     */
    fun toCost(id: String, nowMs: Long, fallbackName: String): Cost? {
        val money = amount ?: return null
        val key = categoryKey ?: return null
        val t = target ?: return null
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
        )
    }
}
