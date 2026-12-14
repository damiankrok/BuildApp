package com.buildplan.preview.costs

import com.buildplan.preview.progress.ConstructionStageKey
import com.buildplan.preview.progress.HouseId
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** What reading one house's saved costs found. */
sealed interface CostLoad {
    data object Missing : CostLoad

    /**
     * The book as saved. [dropped] entries broke a rule and were left out; the file as it was is then kept beside it
     * as [keptAs] before anything overwrites it, so nothing the owner typed is lost.
     */
    data class Loaded(val book: CostBook, val dropped: Int = 0, val keptAs: File? = null) : CostLoad

    /** The file is not a costs record at all. It was moved aside (not deleted); the owner's bytes stay on the phone. */
    data class Corrupt(val reason: String, val keptAs: File?) : CostLoad

    /** Written by a newer app: left exactly as it is, and never overwritten by this build. */
    data class Unsupported(val schemaVersion: Int) : CostLoad
}

sealed interface CostSave {
    data object Saved : CostSave

    data class Failed(val reason: String) : CostSave
}

/**
 * Recorded costs, one small JSON file per house under the app's private `files/costs`, offline (the
 * [com.buildplan.preview.progress.ProgressStore] pattern).
 *
 * - The file name is a readable part of the house id plus a hash of the whole id; the id is stored and checked.
 * - Writes are atomic: a synced temporary file replaces the old by a rename.
 * - Deterministic bytes: fixed field order, costs in the book's order.
 * - Tolerant: a file that is not a costs record is moved aside; a single entry that breaks a rule is left out, and
 *   the original file is copied aside first; a newer schema is left alone and never overwritten.
 */
class CostStore(private val dir: File) {
    private val lock = Any()

    fun load(houseId: HouseId): CostLoad = synchronized(lock) {
        val file = fileFor(houseId)
        if (!file.exists()) return CostLoad.Missing
        if (!file.isFile) return CostLoad.Corrupt("the record is not a regular file", null)
        val text = try {
            file.readText()
        } catch (e: IOException) {
            return CostLoad.Corrupt("the file could not be read: ${e.message}", null)
        }
        val version = schemaVersionOf(text) ?: return CostLoad.Corrupt("not a costs record", moveAside(file))
        if (version > CostBook.SCHEMA_VERSION) return CostLoad.Unsupported(version)
        val stored = try {
            JSON.decodeFromString(StoredBook.serializer(), text)
        } catch (e: IllegalArgumentException) {
            return CostLoad.Corrupt("not a costs record: ${e.message?.take(200)}", moveAside(file))
        }
        if (stored.houseId != houseId.value) return CostLoad.Corrupt("the record belongs to another house", moveAside(file))
        val currency = CurrencyCode.entries.firstOrNull { it.name == stored.currency }
            ?: return CostLoad.Corrupt("unknown currency '${stored.currency}'", moveAside(file))
        val categories = stored.customCategories.mapNotNull { runCatching { it.toCategory() }.getOrNull() }.distinctBy { it.key }
        val costs = stored.costs.mapNotNull { s -> try { s.toCost() } catch (e: IllegalArgumentException) { null } }
            .filter { it.amount.currency == currency }
            .distinctBy { it.id }
        // All rows may be valid individually while their sum exceeds the currency range.
        var remaining = Long.MAX_VALUE
        for (cost in costs) {
            if (cost.amount.minorUnits > remaining) return CostLoad.Corrupt("total out of range", moveAside(file))
            remaining -= cost.amount.minorUnits
        }
        val dropped = stored.costs.size - costs.size + stored.customCategories.size - categories.size
        val kept = if (dropped > 0) copyAside(file) else null
        return CostLoad.Loaded(CostBook(houseId, costs, categories, currency), dropped, kept)
    }

    fun save(book: CostBook): CostSave = synchronized(lock) {
        val file = fileFor(book.houseId)
        // A failed read or a file from a different house is not an empty slot.
        val existing = if (file.exists()) {
            if (!file.isFile) return CostSave.Failed("the record is not a regular file")
            try {
                schemaVersionOf(file.readText(), book.houseId)
                    ?: return CostSave.Failed("the existing record could not be verified")
            } catch (e: IOException) {
                return CostSave.Failed("could not read the previous record: ${e.message}")
            }
        } else null
        if (existing != null && existing > CostBook.SCHEMA_VERSION) {
            return CostSave.Failed("a newer app wrote this house's costs (schema $existing); it is not overwritten")
        }
        return try {
            dir.mkdirs()
            // The first write over an older schema keeps that file beside it, once: the app that wrote it can no
            // longer read the new one, and the owner's record in its old form stays on the phone.
            if (existing != null && existing < CostBook.SCHEMA_VERSION) {
                val old = File(dir, "${file.nameWithoutExtension}.schema-$existing.json")
                if (!old.exists()) file.copyTo(old)
            }
            val tmp = File(dir, "${file.name}.tmp")
            FileOutputStream(tmp).use { out ->
                out.write(encode(book).toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            if (!tmp.renameTo(file)) {
                tmp.delete()
                CostSave.Failed("could not replace ${file.name}")
            } else {
                CostSave.Saved
            }
        } catch (e: IOException) {
            CostSave.Failed("could not write the costs: ${e.message}")
        }
    }

    fun fileFor(houseId: HouseId): File {
        val readable = houseId.value.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40).ifEmpty { "house" }
        val digest = MessageDigest.getInstance("SHA-256").digest(houseId.value.toByteArray(Charsets.UTF_8))
        val hash = digest.take(6).joinToString("") { "%02x".format(it) }
        return File(dir, "$readable-$hash.json")
    }

    private fun asideName(file: File): File {
        var n = 1
        var target: File
        do {
            target = File(dir, "${file.nameWithoutExtension}.corrupt-$n.json")
            n++
        } while (target.exists())
        return target
    }

    private fun moveAside(file: File): File? {
        val target = asideName(file)
        return if (file.renameTo(target)) target else null
    }

    private fun copyAside(file: File): File? = try {
        asideName(file).also { file.copyTo(it) }
    } catch (e: IOException) {
        null
    }

    private fun schemaVersionOf(text: String, expected: HouseId? = null): Int? = try {
        val root = JSON.parseToJsonElement(text) as? JsonObject
        val schema = (root?.get("schema") as? JsonPrimitive)?.takeIf { it.isString }?.content
        val owner = (root?.get("houseId") as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (schema != SCHEMA || (expected != null && owner != expected.value)) null
        else (root["schemaVersion"] as? JsonPrimitive)?.intOrNull
    } catch (e: IllegalArgumentException) {
        null
    }

    companion object {
        const val SCHEMA = "buildplan.costs"

        private val JSON = Json {
            prettyPrint = true
            encodeDefaults = true
            explicitNulls = true
            // A field added by a later version of the same schema is not a reason to lose the owner's costs.
            ignoreUnknownKeys = true
        }

        /** The exact bytes a book is saved as. Same book, same text. */
        fun encode(book: CostBook): String = JSON.encodeToString(StoredBook.serializer(), StoredBook.of(book)) + "\n"
    }
}

/** The file format; property names are the JSON keys, in this order. Renaming or retyping one needs a version bump. */
@Serializable
private data class StoredBook(
    val schema: String,
    val schemaVersion: Int,
    val houseId: String,
    val currency: String,
    val customCategories: List<StoredCategory> = emptyList(),
    val costs: List<StoredCost> = emptyList(),
) {
    companion object {
        fun of(book: CostBook) = StoredBook(
            schema = CostStore.SCHEMA,
            schemaVersion = book.schemaVersion,
            houseId = book.houseId.value,
            currency = book.currency.name,
            customCategories = book.customCategories.map { StoredCategory(it.key, it.label, it.defaultStage?.key) },
            costs = book.costs.map { StoredCost.of(it) },
        )
    }
}

@Serializable
private data class StoredCategory(val key: String, val label: String, val defaultStage: String? = null) {
    fun toCategory() = CostCategory.Custom(key, label, defaultStage?.let { ConstructionStageKey.of(it) })
}

/**
 * A room share. Schema 2 (K1.5): the plan region's id and, when the match was without doubt, the room table's keys.
 * Schema 1 (K1) wrote one table key as `roomKey`; it is read as that key alone and never written again.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
private data class StoredShare(
    val regionId: String? = null,
    val tableKeys: List<String> = emptyList(),
    val basisPoints: Int,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val roomKey: String? = null,
) {
    fun toShare(): RoomShare {
        val keys = (tableKeys + listOfNotNull(roomKey)).distinct()
        return RoomShare(RoomRef(regionId, keys), basisPoints)
    }

    companion object {
        fun of(s: RoomShare) = StoredShare(regionId = s.room.regionId, tableKeys = s.room.tableKeys, basisPoints = s.basisPoints)
    }
}

@Serializable
private data class StoredTarget(val kind: String, val storeyKey: String? = null, val rooms: List<StoredShare>? = null) {
    fun toTarget(): CostTarget = when (kind) {
        "WHOLE_HOUSE" -> CostTarget.WholeHouse
        "OUTSIDE" -> CostTarget.Outside
        "STOREY" -> CostTarget.Storey(requireNotNull(storeyKey) { "a storey target without its storey" })
        "ROOMS" -> CostTarget.Rooms(requireNotNull(rooms) { "a rooms target without rooms" }.map { it.toShare() })
        else -> throw IllegalArgumentException("unknown target '$kind'")
    }

    companion object {
        fun of(t: CostTarget) = when (t) {
            CostTarget.WholeHouse -> StoredTarget("WHOLE_HOUSE")
            CostTarget.Outside -> StoredTarget("OUTSIDE")
            is CostTarget.Storey -> StoredTarget("STOREY", storeyKey = t.storeyKey)
            is CostTarget.Rooms -> StoredTarget("ROOMS", rooms = t.shares.map { StoredShare.of(it) })
        }
    }
}

@Serializable
private data class StoredCost(
    val id: String,
    val name: String,
    val amountMinor: Long,
    val currency: String,
    val date: String,
    val categoryKey: String,
    val minor: Boolean = false,
    val target: StoredTarget,
    val type: String,
    val stage: String? = null,
    val quantityThousandths: Long? = null,
    val quantityUnit: String? = null,
    val note: String? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
) {
    fun toCost(): Cost {
        val currencyCode = CurrencyCode.entries.firstOrNull { it.name == currency } ?: throw IllegalArgumentException("unknown currency '$currency'")
        val day = try {
            LocalDate.parse(date)
        } catch (e: DateTimeParseException) {
            throw IllegalArgumentException("not a day: '$date'")
        }
        val quantity = when {
            quantityThousandths == null && quantityUnit == null -> null
            quantityThousandths != null && quantityUnit != null ->
                Quantity(quantityThousandths, QuantityUnit.of(quantityUnit) ?: throw IllegalArgumentException("unknown unit '$quantityUnit'"))
            else -> throw IllegalArgumentException("a quantity needs both its number and its unit")
        }
        return Cost(
            id = id,
            name = name,
            amount = Money(amountMinor, currencyCode),
            date = day,
            categoryKey = categoryKey,
            minor = minor,
            target = target.toTarget(),
            type = CostType.entries.firstOrNull { it.name == type } ?: throw IllegalArgumentException("unknown type '$type'"),
            // A stage this build does not know is dropped to "none", not a reason to lose the cost.
            stage = stage?.let { ConstructionStageKey.of(it) },
            quantity = quantity,
            note = note,
            createdAtEpochMs = createdAtEpochMs,
            updatedAtEpochMs = updatedAtEpochMs,
        )
    }

    companion object {
        fun of(c: Cost) = StoredCost(
            id = c.id,
            name = c.name,
            amountMinor = c.amount.minorUnits,
            currency = c.amount.currency.name,
            date = c.date.toString(),
            categoryKey = c.categoryKey,
            minor = c.minor,
            target = StoredTarget.of(c.target),
            type = c.type.name,
            stage = c.stage?.key,
            quantityThousandths = c.quantity?.thousandths,
            quantityUnit = c.quantity?.unit?.key,
            note = c.note,
            createdAtEpochMs = c.createdAtEpochMs,
            updatedAtEpochMs = c.updatedAtEpochMs,
        )
    }
}
