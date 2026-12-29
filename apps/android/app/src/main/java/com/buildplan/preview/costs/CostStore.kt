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
import kotlinx.serialization.json.JsonArray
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

    /** Avoid parsing the entire ledger again on every edit. Only a file we loaded
     * successfully (including any necessary backup), or wrote ourselves, is trusted. */
    private class Verified(val digest: ByteArray, val version: Int)
    private val verified = mutableMapOf<HouseId, Verified>()
    private fun fingerprint(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)

    fun load(houseId: HouseId): CostLoad = synchronized(lock) {
        val file = fileFor(houseId)
        verified.remove(houseId)
        if (!file.exists()) return CostLoad.Missing
        if (!file.isFile) return CostLoad.Corrupt("the record is not a regular file", null)
        val bytes = try {
            file.readBytes()
        } catch (e: IOException) {
            return CostLoad.Corrupt("the file could not be read: ${e.message}", null)
        }
        val root = document(bytes) ?: return CostLoad.Corrupt("not a costs record", moveAside(file))
        val version = versionOf(root) ?: return CostLoad.Corrupt("not a costs record", moveAside(file))
        if (version > CostBook.SCHEMA_VERSION) return CostLoad.Unsupported(version)
        val result = decode(root, houseId)
        if (result is CostLoad.Corrupt) return result.copy(keptAs = moveAside(file))
        check(result is CostLoad.Loaded)
        val kept = if (result.dropped > 0) copyAside(file) else null
        if (result.dropped == 0 || kept != null) verified[houseId] = Verified(fingerprint(bytes), version)
        return result.copy(keptAs = kept)
    }

    /** The envelope must be valid. A missing field or wrong type within one row
     * should only exclude that row, just like an invalid date or room allocation. */
    private fun decode(root: JsonObject, houseId: HouseId): CostLoad {
        if (root["houseId"] != JsonPrimitive(houseId.value)) return CostLoad.Corrupt("the record belongs to another house", null)
        val currency = CurrencyCode.entries.firstOrNull { JsonPrimitive(it.name) == root["currency"] }
            ?: return CostLoad.Corrupt("unknown currency", null)
        val rawCosts = root["costs"] as? JsonArray ?: return CostLoad.Corrupt("missing costs list", null)
        val rawCategories = (root["customCategories"] ?: JsonArray(emptyList())) as? JsonArray
            ?: return CostLoad.Corrupt("invalid categories list", null)
        val categories = rawCategories.mapNotNull {
            try {
                JSON.decodeFromJsonElement(StoredCategory.serializer(), it).toCategory()
            } catch (_: IllegalArgumentException) {
                null
            }
        }.distinctBy { it.key }
        val costs = rawCosts.mapNotNull {
            try {
                JSON.decodeFromJsonElement(StoredCost.serializer(), it).toCost().takeIf { cost -> cost.amount.currency == currency }
            } catch (_: IllegalArgumentException) {
                null
            }
        }.distinctBy { it.id }
        var remaining = Long.MAX_VALUE
        for (cost in costs) {
            if (cost.amount.minorUnits > remaining) return CostLoad.Corrupt("total out of range", null)
            remaining -= cost.amount.minorUnits
        }
        val dropped = rawCosts.size - costs.size + rawCategories.size - categories.size
        return CostLoad.Loaded(CostBook(houseId, costs, categories, currency), dropped)
    }

    fun save(book: CostBook): CostSave = synchronized(lock) {
        val file = fileFor(book.houseId)
        try {
            book.total
        } catch (_: ArithmeticException) {
            return CostSave.Failed("total out of range")
        }
        val existing = if (file.exists()) {
            if (!file.isFile) return CostSave.Failed("the record is not a regular file")
            val bytes = try {
                file.readBytes()
            } catch (e: IOException) {
                return CostSave.Failed("could not read the previous record: ${e.message}")
            }
            val previous = verified[book.houseId]
            if (previous != null) {
                if (!previous.digest.contentEquals(fingerprint(bytes))) return CostSave.Failed("the record changed since it was opened")
                previous.version
            } else {
                val root = document(bytes) ?: return CostSave.Failed("the existing record could not be verified")
                val v = versionOf(root) ?: return CostSave.Failed("unknown record type")
                if (v > CostBook.SCHEMA_VERSION) return CostSave.Failed("a newer app wrote this house's costs")
                val prior = decode(root, book.houseId)
                if (prior !is CostLoad.Loaded || prior.dropped > 0) return CostSave.Failed("the existing record needs recovery")
                v
            }
        } else null
        return try {
            dir.mkdirs()
            // The first write over an older schema keeps that file beside it, once: the app that wrote it can no
            // longer read the new one, and the owner's record in its old form stays on the phone.
            if (existing != null && existing < CostBook.SCHEMA_VERSION) {
                val old = File(dir, "${file.nameWithoutExtension}.schema-$existing.json")
                if (!old.exists()) file.copyTo(old)
            }
            val tmp = File(dir, "${file.name}.tmp")
            val bytes = encode(book).toByteArray(Charsets.UTF_8)
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            if (!tmp.renameTo(file)) {
                tmp.delete()
                CostSave.Failed("could not replace ${file.name}")
            } else {
                verified[book.houseId] = Verified(fingerprint(bytes), book.schemaVersion)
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

    private fun document(bytes: ByteArray): JsonObject? = try {
        JSON.parseToJsonElement(bytes.toString(Charsets.UTF_8)) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun versionOf(root: JsonObject): Int? {
        if (root["schema"] != JsonPrimitive(SCHEMA)) return null
        return (root["schemaVersion"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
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

@OptIn(ExperimentalSerializationApi::class)
@Serializable
private data class StoredTarget(
    val kind: String,
    val storeyKey: String? = null,
    val rooms: List<StoredShare>? = null,
    // Optional since schema 2. Old records always use their exact stored basis points.
    @EncodeDefault(EncodeDefault.Mode.NEVER) val equalAmounts: Boolean = false,
) {
    fun toTarget(): CostTarget = when (kind) {
        "WHOLE_HOUSE" -> CostTarget.WholeHouse
        "OUTSIDE" -> CostTarget.Outside
        "STOREY" -> CostTarget.Storey(requireNotNull(storeyKey) { "a storey target without its storey" })
        "ROOMS" -> CostTarget.Rooms(requireNotNull(rooms) { "a rooms target without rooms" }.map { it.toShare() }, equalAmounts)
        else -> throw IllegalArgumentException("unknown target '$kind'")
    }

    companion object {
        fun of(t: CostTarget) = when (t) {
            CostTarget.WholeHouse -> StoredTarget("WHOLE_HOUSE")
            CostTarget.Outside -> StoredTarget("OUTSIDE")
            is CostTarget.Storey -> StoredTarget("STOREY", storeyKey = t.storeyKey)
            is CostTarget.Rooms -> StoredTarget("ROOMS", rooms = t.shares.map { StoredShare.of(it) }, equalAmounts = t.equalAmounts)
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
    val receipts: List<String> = emptyList(),
    val warrantyUntil: String? = null,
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
            // Neither is a reason to lose the money: what cannot be read of them is left out.
            receipts = receipts.filter { ReceiptStore.NAME.matches(it) }.distinct().take(Cost.MAX_RECEIPTS),
            warrantyUntil = warrantyUntil?.let { try { LocalDate.parse(it) } catch (_: DateTimeParseException) { null } },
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
            receipts = c.receipts,
            warrantyUntil = c.warrantyUntil?.toString(),
        )
    }
}
