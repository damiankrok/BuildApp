package com.buildplan.preview

import com.buildplan.preview.scene.BundleParser
import com.buildplan.preview.scene.BundleResult
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneBundle
import com.buildplan.preview.scene.SceneIndexEntry
import java.io.File

/**
 * The real shipped scene bundles, read straight from the app's assets.
 *
 * Tests run against the same asset the APK carries — not a fixture written by
 * hand. That is deliberate: a Kotlin file holding expected Marcówki
 * coordinates would be a second source of truth, which is the failure this
 * whole architecture exists to prevent. Every expectation in these tests is
 * either a generic invariant or something derived from the bundle itself.
 */
object TestScenes {
    /** Six different houses to try things on: the one the app ships, and five kept for the tests alone (1431). */
    val houses = listOf("marcowki-c-v35501", "bakopy-g2e-v3620", "lucernie-v3630", "rukoli-v3630", "werbenach-v3630", "jablonkach-v3630")

    private val assetRoot: File = sequenceOf(
        File("scenes"),
        File("app/scenes"),
        File("apps/android/app/scenes"),
    ).firstOrNull { it.isDirectory } ?: error("scene assets not found from ${File(".").absolutePath}")

    fun text(name: String): String = File(assetRoot, name).readText()

    val index: List<SceneIndexEntry> by lazy { BundleParser.parseIndex(text("index.json")) }

    fun bundle(key: String): SceneBundle {
        val entry = index.first { it.key == key }
        return when (val r = BundleParser.parse(text(entry.asset))) {
            is BundleResult.Ok -> r.bundle
            is BundleResult.Failure -> error("${entry.asset} did not parse: ${r.message}")
        }
    }

    fun scene(key: String): ModelScene {
        val entry = index.first { it.key == key }
        return ModelScene.from(bundle(key), entry.key, entry.title, entry.subtitle)
    }

    val marcowki: ModelScene by lazy { scene("marcowki") }
    val demo: ModelScene by lazy { scene("demo") }

    /**
     * The reconstructed candidate: a SECOND building in the same build.
     *
     * It matters that it is a different building rather than a variant of the
     * reference — it names its own storeys and its own objects, so any code
     * that reads one scene's ids against another resolves almost nothing.
     */
    val autoCandidate: ModelScene by lazy { scene("marcowki-auto") }

    /** The analyzer-v2 candidate: the same drawings through the second pipeline, and a THIRD building. */
    val autoCandidateV2: ModelScene by lazy { scene("marcowki-auto-v2") }

    /** The exterior-closure candidate (BUILDAPP-03Y): analyzer v2 again, with the assemblies closed. */
    val autoCandidateV3: ModelScene by lazy { scene("marcowki-auto-v3") }

    /** Every reconstructed candidate the build ships, by scene key, for tests that hold each one to the same bar. */
    val candidateKeys: List<String> = listOf("marcowki-auto", "marcowki-auto-v2", "marcowki-auto-v3")

    private val candidates: Map<String, ModelScene> by lazy {
        mapOf("marcowki-auto" to autoCandidate, "marcowki-auto-v2" to autoCandidateV2, "marcowki-auto-v3" to autoCandidateV3)
    }

    /**
     * Candidates written by one analyzer: successive runs of the same pipeline
     * name their members from the same features on purpose, so their ids
     * coincide where their members do. Resolving one's viewer state against
     * the other would LOOK right by coincidence — which is why the renderer
     * resolves against the scene it draws (ViewerState), not why ids may be
     * shared across different producers.
     */
    private val analyzerLineages: List<Set<String>> = listOf(
        // the LOCAL analyzer's runs of one page: the two auto candidates and the LOCAL models the host delivered
        // (v3.54.8, v3.54.10); the H candidate of v3.54.10 carries LOCAL's interior partitions under their LOCAL ids
        // (kept on purpose when the interior is placed, D51) — so it shares that vocabulary too
        // and the two 005T development houses the same analyzer built (other pages: the same naming, other sets)
        // and the house in the app, which is one of those under a name of its own (1432)
        setOf("dom-w-mystkowie", "marcowki-auto-v2", "marcowki-auto-v3", "marcowki-local-v3548", "marcowki-local-v35410", "marcowki-h-v35410", "marcowki-h-v35411", "marcowki-h-v35412", "marcowki-local-szkice-v35412", "marcowki-c-v35413", "marcowki-c-live-v35413", "marcowki-c-v35414", "jarzmianki-005t-visual", "gozdzikowce-005t-visual", "bakopy-v35414", "ballina-v35414", "ballina-v35415", "murcja-v35415", "ballina-v35416", "murcja-v35416", "ballina-test-after-v35416", "ballina-test-before-v35416", "alaska-trial-v35416", "alaska-dev-v35417", "alaska-host-v35417", "aurora-maxi-trial-v35417"),
    )

    /**
     * v3.54.21: from v3.54.18 every owner stage ships the analysis service's own models under `<house>-v354NN`: a LOCAL
     * body, or a body built from the sources with LOCAL's plan-skeleton interior — the same naming, so they belong to the
     * LOCAL analyzer's lineage like the earlier owner scenes listed above (v3.54.20's basiaiadam shared 15 wall ids with
     * the auto candidates; the list had not been extended since v3.54.17).
     */
    // v3.60.2: … and so does every house delivered through the link from v3.60 on (`<house>-v36NN`)
    private val ownerStage = Regex("-v3(5(4(1[8-9]|[2-9][0-9])|5[0-9]{2})|6[0-9]{2,3})$")
    private fun lineageOf(key: String): Int? = analyzerLineages.indexOfFirst { key in it }.takeIf { it >= 0 } ?: if (ownerStage.containsMatchIn(key)) 0 else null

    fun sameAnalyzer(a: String, b: String): Boolean { val la = lineageOf(a); return la != null && la == lineageOf(b) }

    fun candidate(key: String): ModelScene = candidates.getValue(key)

    /** Every scene the build ships, which is what a viewer can switch between. */
    val all: List<ModelScene> by lazy { index.map { scene(it.key) } }

    /** The unit-test resources folder (synthetic fixture bundles; the APK ships none of them). */
    fun testResourceRoot(): File = sequenceOf(
        File("src/test/resources"),
        File("app/src/test/resources"),
        File("apps/android/app/src/test/resources"),
    ).firstOrNull { it.isDirectory } ?: error("test resources not found from ${File(".").absolutePath}")

    /** A synthetic 03G diversity fixture bundle from the test resources, by name. */
    fun fixture(name: String): ModelScene {
        val text = File(testResourceRoot(), "architecture/$name.scene.json").readText()
        val bundle = when (val r = BundleParser.parse(text)) {
            is BundleResult.Ok -> r.bundle
            is BundleResult.Failure -> error("$name did not parse: ${r.message}")
        }
        return ModelScene.from(bundle, "fixture-$name", name, "synthetic fixture")
    }
}
