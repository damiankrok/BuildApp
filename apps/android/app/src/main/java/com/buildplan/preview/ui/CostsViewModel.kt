package com.buildplan.preview.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.buildplan.preview.costs.Cost
import com.buildplan.preview.costs.CostBook
import com.buildplan.preview.costs.CostCatalog
import com.buildplan.preview.costs.CostCategory
import com.buildplan.preview.costs.SampleBuild
import com.buildplan.preview.costs.CostLoad
import com.buildplan.preview.costs.CostPlan
import com.buildplan.preview.costs.FloorPlans
import com.buildplan.preview.costs.CostSave
import com.buildplan.preview.costs.CostStatistics
import com.buildplan.preview.costs.CostStore
import com.buildplan.preview.costs.CostTarget
import com.buildplan.preview.costs.CostTargetChoices
import com.buildplan.preview.costs.RoomTable
import com.buildplan.preview.costs.SceneLevelRef
import com.buildplan.preview.progress.HouseId
import com.buildplan.preview.scene.ModelScene
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What became of the last change. OWNER (1426): a saved, edited or deleted cost is seen in the amount and says nothing over
 * the house; only a change that could not be kept does.
 */
enum class CostNotice { SAVED, SAVE_FAILED }

/** Why the open house's costs are not plain and editable. */
enum class CostProblem { UNSUPPORTED, CORRUPT, DROPPED, UNREADABLE, NO_BACKUP }

/**
 * The open house's recorded costs for the screens: a [CostBook] bound to the house's [HouseId], read from and written
 * to [CostStore] off the main thread, one write at a time. A house without a canonical id, or a scene from the
 * developer gallery (several share the showcase's id), records nothing: [enabled] is false and the costs UI hides.
 */
class CostsViewModel(application: Application) : AndroidViewModel(application) {
    private val store = CostStore(File(application.filesDir, "costs"))
    private val receipts = com.buildplan.preview.costs.ReceiptStore(File(application.filesDir, com.buildplan.preview.costs.ReceiptStore.DIR))

    @OptIn(ExperimentalCoroutinesApi::class)
    private val io = Dispatchers.IO.limitedParallelism(1)

    /** The house's own bills, as they are on the disk. */
    private var own: CostBook? by mutableStateOf(null)

    /** The example (1425), while it is shown in place of the owner's bills: every change of it stays in memory. */
    private var sample: CostBook? by mutableStateOf(null)

    val sampled: Boolean get() = sample != null

    /** What every screen reads. */
    val book: CostBook? get() = sample ?: own

    /** Show a whole example build on this house; the owner's bills are not touched and come back with [endSample]. */
    fun startSample() {
        val b = own ?: return
        if (draft != null) return
        notice = null
        sample = SampleBuild.book(b.houseId, b.currency, choices, java.time.LocalDate.now())
    }

    fun endSample() {
        draft = null
        notice = null
        sample = null
    }

    var choices: CostTargetChoices by mutableStateOf(CostTargetChoices(emptyList(), emptyList()))
        private set

    /**
     * The sums of the last complete book, made ahead of the tap that shows them: the statistics open with their
     * numbers in the first frame. A change is summed off the main thread and replaces them whole.
     */
    internal var statistics: CostStatistics? by mutableStateOf(null)
        private set

    init {
        viewModelScope.launch {
            snapshotFlow { book?.let { it to choices } }.collectLatest { now ->
                statistics = now?.let { (b, c) -> withContext(Dispatchers.Default) { CostStatistics(b, c) } }
            }
        }
    }

    var problem: CostProblem? by mutableStateOf(null)
        private set

    var notice: CostNotice? by mutableStateOf(null)
        private set

    /** Locked when the record is newer, unreadable, or could not be backed up. */
    val readOnly: Boolean get() = locked && sample == null
    private var locked: Boolean by mutableStateOf(false)

    val enabled: Boolean get() = book != null

    /** The open house's bills have been read, or it keeps none: its picture may be drawn from them. */
    var settled: Boolean by mutableStateOf(true)
        private set

    private var binding = 0L
    private var boundScene: ModelScene? = null
    private var boundDevelopment = false
    private var readingFrom: suspend () -> ModelScene? = { null }

    /** The plan of the open house as it was delivered: what the published room table is about. */
    private var deliveredPlan: CostPlan? = null

    /** [delivered]: the house [scene] was edited from, or null when it stands as delivered. Read off the main thread. */
    fun bind(scene: ModelScene?, development: Boolean, table: RoomTable?, delivered: suspend () -> ModelScene? = { null }) {
        if (scene === boundScene && development == boundDevelopment) return
        val ticket = ++binding
        boundScene = scene
        boundDevelopment = development
        readingFrom = delivered
        own = null
        sample = null
        statistics = null
        notice = null
        draft = null
        problem = null
        locked = false
        val house = scene?.let { HouseId.of(it) }
        val levels = scene?.levels.orEmpty().map { SceneLevelRef(it.index, it.label.ifBlank { null }) }
        choices = CostTargetChoices.of(table, levels)
        settled = scene == null || house == null || development
        deliveredPlan = null
        if (scene == null || house == null || development) return
        viewModelScope.launch {
            // K1.5: the plan is drawn from this scene's own triangles, off the main thread, before the book opens
            val before = delivered()
            val (first, plan) = withContext(Dispatchers.Default) {
                val was = before?.let { CostPlan.of(FloorPlans.of(it), table) }
                was to CostPlan.of(FloorPlans.of(scene), table, was)
            }
            if (ticket != binding) return@launch
            deliveredPlan = first ?: plan
            choices = CostTargetChoices.of(table, levels, plan)
            val loaded = withContext(io) {
                store.load(house).also {
                    // Resolve the lazy sum and chronological sort before presenting a long ledger.
                    if (it is CostLoad.Loaded) {
                        it.book.total
                        it.book.newestFirst
                    }
                }
            }
            if (ticket != binding) return@launch
            own = when (loaded) {
                CostLoad.Missing -> CostBook(house)
                is CostLoad.Loaded -> {
                    if (loaded.dropped > 0) {
                        locked = loaded.keptAs == null
                        problem = if (locked) CostProblem.NO_BACKUP else CostProblem.DROPPED
                    }
                    loaded.book
                }
                is CostLoad.Corrupt -> {
                    locked = loaded.keptAs == null
                    problem = if (locked) CostProblem.UNREADABLE else CostProblem.CORRUPT
                    CostBook(house)
                }
                is CostLoad.Unsupported -> {
                    problem = CostProblem.UNSUPPORTED
                    locked = true
                    CostBook(house)
                }
            }
            settled = true
            // A bill that was deleted or never saved leaves its pictures behind. Never while some bills could not be read: theirs would go too.
            if (loaded is CostLoad.Loaded && loaded.dropped == 0) withContext(io) { receipts.sweep(loaded.book, System.currentTimeMillis()) }
        }
    }

    /** The picture of a receipt of the open house. */
    fun receiptFile(name: String): File? = own?.let { receipts.file(it.houseId, name) }

    /** Receipts are being brought in: the bill waits for them before it is saved. */
    var receiptBusy: Boolean by mutableStateOf(false)
        private set
    /** Why the last picture did not come, in words; null when it did. */
    var receiptProblem: Int? by mutableStateOf(null)
        private set

    fun receiptFailed() { receiptProblem = com.buildplan.preview.R.string.receipt_failed }

    /** The pictures of a receipt into the open bill; [after] runs once they have been read, however it went. */
    fun addReceipts(pages: List<() -> java.io.InputStream?>, after: () -> Unit = {}) {
        val bill = draft
        val house = own?.houseId
        if (bill == null || house == null || receiptBusy) return after()
        receiptBusy = true
        receiptProblem = null
        viewModelScope.launch {
            var why: Int? = null
            try {
                for (open in pages.take(Cost.MAX_RECEIPTS - bill.receipts.size)) when (val r = withContext(io) { receipts.add(house, open) }) {
                    is com.buildplan.preview.photos.ImportResult.Done -> bill.receipts = bill.receipts + r.picture.file.name
                    com.buildplan.preview.photos.ImportResult.Failed.FULL -> why = com.buildplan.preview.R.string.receipt_full
                    is com.buildplan.preview.photos.ImportResult.Failed -> why = com.buildplan.preview.R.string.receipt_failed
                }
            } finally {
                receiptBusy = false
                receiptProblem = why
                after()
            }
        }
    }

    /**
     * The open house is about to stand in another version: its plan is drawn beforehand and the answer puts it in place,
     * in the frame the house changes. The book is not touched: a cost of a room that is gone keeps its words and its
     * place in the sums, and finds the room again when the edit is taken back.
     */
    internal suspend fun follow(next: ModelScene, table: RoomTable?): () -> Unit {
        val levels = next.levels.map { SceneLevelRef(it.index, it.label.ifBlank { null }) }
        val plan = if (HouseId.of(next) == null || boundDevelopment) null else withContext(Dispatchers.Default) { CostPlan.of(FloorPlans.of(next), table, deliveredPlan) }
        return {
            val was = boundScene
            if (was != null && was.key == next.key) {
                boundScene = next
                if (settled) choices = if (plan == null) CostTargetChoices.of(table, levels) else CostTargetChoices.of(table, levels, plan)
                // The first version was still being read: from the start, for this one.
                else { boundScene = null; bind(next, boundDevelopment, table, readingFrom) }
            }
        }
    }

    /** The entry card's contents while it is open (kept here, so a rotation does not lose what was typed). */
    var draft: CostDraft? by mutableStateOf(null)
        private set

    fun startNew(preset: CostPreset? = null) {
        // A bill is never written into the example, where it would be lost: the owner's own book opens for it.
        if (sampled) endSample()
        val b = book ?: return
        if (readOnly || draft != null) return
        draft = CostDraft(null, java.time.LocalDate.now(), b.currency, preset)
    }

    fun startEdit(id: String) {
        val b = book ?: return
        val cost = b.cost(id) ?: return
        if (readOnly || sampled || draft != null) return
        val target = when (val t = cost.target) {
            is CostTarget.Rooms -> choices.plan.resolveTarget(t)
            else -> t
        }
        draft = CostDraft(cost, java.time.LocalDate.now(), b.currency, initialTarget = target, savedPlan = choices.plan)
    }

    /** The bill [id] once more, paid today: everything as it was but the day, the note and the quantity. */
    fun startRepeat(id: String) {
        val b = book ?: return
        val cost = b.cost(id) ?: return
        if (readOnly || sampled || draft != null) return
        val target = when (val t = cost.target) {
            is CostTarget.Rooms -> choices.plan.resolveTarget(t)
            else -> t
        }
        draft = CostDraft(null, java.time.LocalDate.now(), b.currency, initialTarget = target, repeated = cost)
    }

    fun requestClose() {
        val current = draft ?: return
        if (current.hasChanges) current.discardRequested = true else closeDraft()
    }

    fun closeDraft() {
        receiptProblem = null
        draft = null
    }

    /** Save the open draft; false while it cannot be saved. [fallbackName] names a cost left without a name. */
    fun saveDraft(fallbackName: String, next: Boolean = false): Boolean {
        val d = draft ?: return false
        if (receiptBusy) return false
        val cost = d.toCost(UUID.randomUUID().toString(), System.currentTimeMillis(), fallbackName) ?: return false
        val saved = if (d.editing != null) update(cost) else add(cost)
        if (!saved) return false
        // The next line of the same invoice: its day, its place and its category stay.
        draft = if (next && d.editing == null) CostDraft(null, d.date, d.currency, CostPreset(cost.target,
            category = book?.let { CostCatalog.resolve(cost.categoryKey, it.customCategories) },
            stageKey = cost.stage?.key.takeIf { d.stageChosen }, type = cost.type.takeIf { d.typeChosen })) else null
        return true
    }

    fun deleteDraft() {
        val editing = draft?.editing ?: return
        draft = null
        delete(editing.id)
    }

    fun add(cost: Cost) = change { it.add(cost) }

    fun update(cost: Cost): Boolean {
        if (book?.cost(cost.id) == null) return false
        return change { it.update(cost) }
    }

    fun delete(id: String) {
        if (book?.cost(id) != null) change { it.delete(id).first }
    }

    fun addCategory(label: String): CostCategory.Custom? {
        val b = book ?: return null
        if (readOnly) return null
        val trimmed = label.trim().take(CostCategory.Custom.MAX_LABEL)
        if (trimmed.isEmpty()) return null
        b.customCategories.firstOrNull { CostCatalog.fold(it.label) == CostCatalog.fold(trimmed) }?.let { return it }
        val category = CostCategory.Custom(CostCategory.Custom.PREFIX + UUID.randomUUID().toString().take(12), trimmed)
        commit(b.addCustomCategory(category), null)
        return category
    }

    fun consumeNotice(n: CostNotice) {
        if (notice == n) notice = null
    }

    private fun change(edit: (CostBook) -> CostBook): Boolean {
        val b = book ?: return false
        if (readOnly) return false
        val next = try {
            edit(b)
        } catch (e: IllegalArgumentException) {
            return false
        }
        commit(next, CostNotice.SAVED)
        return true
    }

    fun retrySave() {
        if (notice == CostNotice.SAVE_FAILED && !readOnly) book?.let { commit(it, null) }
    }

    private fun commit(next: CostBook, n: CostNotice?) {
        if (sample != null) { sample = next; return }
        own = next
        notice = null
        viewModelScope.launch {
            val saved = withContext(io) { store.save(next) }
            if (own === next && sample == null) notice = if (saved is CostSave.Failed) CostNotice.SAVE_FAILED else n
        }
    }
}
