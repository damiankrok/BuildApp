package com.buildplan.preview.scene

import android.content.res.AssetManager
import com.buildplan.preview.edit.Delivered
import com.buildplan.preview.edit.EditFiles
import com.buildplan.preview.edit.Standing
import java.io.IOException

/** Where a scene came from. */
enum class SceneSourceKind {
    /** Shipped inside the APK; works offline, can never be changed by the app. */
    BUNDLED,

    /** Downloaded from the analyzer service and verified; kept in the app's private storage. */
    DOWNLOADED,
}

/**
 * One scene the viewer can open, and which source holds it.
 *
 * [title] and [subtitle] are what the owner reads. For the showcase (MARCOWKI-UI) they are its showcase name and
 * note, and [recordTitle] / [recordSubtitle] keep the exporter's technical record — versions, outcomes, failures —
 * for the developer gallery and the house's details; for every other scene the two pairs are the same.
 */
data class SceneEntry(
    val key: String,
    val title: String,
    val subtitle: String,
    val source: SceneSourceKind,
    val showcase: Boolean = false,
    val recordTitle: String = title,
    val recordSubtitle: String = subtitle,
    /** The name the small house pill over the 3D shows (variant C): the showcase's short name, else the title. */
    val shortTitle: String = title,
    /** Where a house of the owner's came from: [AnalysisOrigin]. */
    val origin: String = "",
) {
    /** A scene shipped for development and review — the history of the analyzer's stages — not a house of the owner's. */
    val isDevelopment: Boolean get() = source == SceneSourceKind.BUNDLED && !showcase
}

/** A place scenes come from. */
interface SceneSource {
    val kind: SceneSourceKind

    /** What this source offers, in the order it should be listed. */
    fun catalog(): List<SceneEntry>

    fun load(key: String): SceneLoadResult

    /** The hash the scene [key] is listed with, without opening it; null when it is not listed. */
    fun contentHash(key: String): String?

    /** Note that a scene was opened. Only a source that orders by use cares. */
    fun touch(key: String) {}
}

/**
 * The scene bundles that ship inside the APK.
 *
 * `read` returns the text of a file under `assets/scenes/` — the asset
 * manager in the app, the source tree in tests. The bundled scenes are listed
 * exactly as the exporter wrote `index.json`, in its order.
 */
class BundledScenes(private val read: (name: String) -> String) : SceneSource {

    override val kind: SceneSourceKind get() = SceneSourceKind.BUNDLED

    /** The scenes this build carries, in the order the exporter listed them. */
    fun index(): List<SceneIndexEntry> = parsedIndex

    /** The APK's assets never change while it runs: the index is read and parsed once, not at every list refresh. */
    private val parsedIndex: List<SceneIndexEntry> by lazy {
        try {
            BundleParser.parseIndex(read("index.json"))
        } catch (e: IOException) {
            emptyList()
        }
    }

    override fun catalog(): List<SceneEntry> = index().map { it.toEntry() }

    override fun contentHash(key: String): String? = index().firstOrNull { it.key == key }?.contentHash

    /** The showcase is called by its showcase name; a blank one (a malformed index) falls back to the record. */
    private fun SceneIndexEntry.toEntry(): SceneEntry {
        val show = showcase?.takeIf { it.title.isNotBlank() }
        return SceneEntry(
            key = key,
            title = show?.title ?: title,
            subtitle = show?.subtitle?.takeIf { it.isNotBlank() } ?: subtitle,
            source = SceneSourceKind.BUNDLED,
            showcase = show != null,
            recordTitle = title,
            recordSubtitle = subtitle,
            shortTitle = show?.short?.takeIf { it.isNotBlank() } ?: show?.title ?: title,
        )
    }

    override fun load(key: String): SceneLoadResult {
        val entry = index().firstOrNull { it.key == key }
            ?: return SceneLoadResult.Failed("Scene $key is not part of this build.", SceneLoadProblem.MISSING)
        return load(entry)
    }

    fun load(entry: SceneIndexEntry): SceneLoadResult {
        val text = try {
            read(entry.asset)
        } catch (e: IOException) {
            return SceneLoadResult.Failed("Scene asset ${entry.asset} is missing from this build.", SceneLoadProblem.MISSING)
        }
        return when (val parsed = BundleParser.parse(text)) {
            is BundleResult.Failure -> SceneLoadResult.Failed(parsed.message)
            is BundleResult.Ok -> {
                val bundle = parsed.bundle
                // The index is a convenience copy; the bundle is the asset. If
                // they disagree the build is inconsistent and saying so beats
                // rendering something that is not what the index promised.
                if (bundle.contentHash != entry.contentHash) {
                    SceneLoadResult.Failed("Scene ${entry.key} does not match the index: the build is inconsistent.", SceneLoadProblem.DAMAGED)
                } else {
                    val shown = entry.toEntry()
                    SceneLoadResult.Ok(com.buildplan.preview.presentation.AtticStory.of(ModelScene.from(bundle, shown.key, shown.title, shown.subtitle)))
                }
            }
        }
    }

    companion object {
        private const val DIR = "scenes"

        fun fromAssets(assets: AssetManager): BundledScenes =
            BundledScenes { name -> assets.open("$DIR/$name").use { it.readBytes().decodeToString() } }
    }
}

/**
 * Every scene the viewer can open: the bundles that ship inside the APK, in
 * their exported order, then the analyses downloaded from the analyzer
 * service, most recently used first.
 *
 * Bundled scenes need nothing but the APK, so they still open in flight mode.
 * A downloaded scene was verified against the analyzer's hashes before it was
 * kept and is verified again every time it is opened. A downloaded entry can
 * never shadow a bundled one: downloaded keys live in their own namespace,
 * and one that somehow collided would be dropped here.
 */
class SceneRepository(
    private val bundled: BundledScenes,
    private val downloaded: DownloadedScenes? = null,
    /** What the owner has edited; a house with edits opens as they left it. */
    private val edits: EditFiles? = null,
) {
    constructor(assets: AssetManager, downloaded: DownloadedScenes? = null, edits: EditFiles? = null) : this(BundledScenes.fromAssets(assets), downloaded, edits)

    /** K1: the published room table shipped beside a bundled scene; a downloaded analysis carries none (yet). */
    fun roomTable(key: String): com.buildplan.preview.costs.RoomTable? =
        com.buildplan.preview.costs.RoomTable.of(bundled.index().firstOrNull { it.key == key }?.roomTable)

    fun entries(): List<SceneEntry> {
        val shipped = bundled.catalog()
        val shippedKeys = shipped.mapTo(HashSet()) { it.key }
        val analyses = downloaded?.catalog().orEmpty().filter { it.key !in shippedKeys && DownloadedScenes.isDownloadedKey(it.key) }
        return shipped + analyses
    }

    /** The house as it stands: edited, when it was, and nothing about the edits is in doubt; else as it was delivered. */
    fun open(entry: SceneEntry): SceneLoadResult {
        val source: SceneSource? = if (entry.source == SceneSourceKind.BUNDLED) bundled else downloaded
        val standing = try {
            source?.contentHash(entry.key)?.let { edits?.standing(entry.key, it) }
        } catch (e: IOException) {
            Standing.Stale
        }
        if (standing is Standing.Edited) {
            val house = edited(entry, standing.scene, standing.delivered)
            if (house != null) {
                source?.touch(entry.key)
                return SceneLoadResult.Ok(house, standing.delivered)
            }
        }
        return when (val r = load(entry)) {
            is SceneLoadResult.Ok -> r.copy(replay = standing is Standing.Edited || standing is Standing.Stale)
            is SceneLoadResult.Failed -> r
        }
    }

    /**
     * What the engine made of house [entry], read from [file]; null when it cannot be read or is not that house: the
     * costs, the progress and the plot are kept under the model's id, so an edited house carries it on.
     */
    fun edited(entry: SceneEntry, file: java.io.File, delivered: Delivered): ModelScene? {
        val text = try { file.readText() } catch (e: IOException) { return null }
        val bundle = (BundleParser.parse(text) as? BundleResult.Ok)?.bundle ?: return null
        if (Delivered.modelIdOf(bundle) != delivered.modelId) return null
        return com.buildplan.preview.presentation.AtticStory.of(ModelScene.from(bundle, entry.key, entry.title, entry.subtitle, delivered.site))
    }

    /** The house as it was delivered, whatever was edited since. */
    fun load(entry: SceneEntry): SceneLoadResult = when (entry.source) {
        SceneSourceKind.BUNDLED -> bundled.load(entry.key)
        SceneSourceKind.DOWNLOADED -> {
            val store = downloaded
            if (store == null || !DownloadedScenes.isDownloadedKey(entry.key)) {
                SceneLoadResult.Failed("Downloaded analyses are not available.", SceneLoadProblem.MISSING)
            } else {
                store.load(entry.key).also { if (it is SceneLoadResult.Ok) store.touch(entry.key) }
            }
        }
    }
}

sealed interface SceneLoadResult {
    data class Ok(
        val scene: ModelScene,
        /** The house [scene] was edited from; null: it is as it was delivered. */
        val edited: Delivered? = null,
        /** It has edits that are not on it, for the engine to put back. */
        val replay: Boolean = false,
    ) : SceneLoadResult

    /**
     * [message] is the technical account (English, for diagnostics); [problem]
     * is what the owner is told, in Polish, by the screens.
     */
    data class Failed(val message: String, val problem: SceneLoadProblem = SceneLoadProblem.UNREADABLE) : SceneLoadResult
}

/** Why a model could not be opened, as the owner needs to know it. */
enum class SceneLoadProblem {
    /** It is not on this phone (any more) or not part of this build. */
    MISSING,

    /** Its file no longer matches what was verified. */
    DAMAGED,

    /** It could not be read or parsed. */
    UNREADABLE,
}
