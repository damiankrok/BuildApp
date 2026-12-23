package com.buildplan.preview.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.res.stringResource
import com.buildplan.preview.R
import com.buildplan.preview.scene.ModelScene
import com.buildplan.preview.scene.SceneObject
import java.util.Locale
import kotlin.math.abs

/** The model's evidence status in plain words; the code itself stays under "Dane techniczne". */
@StringRes
fun evidenceStatusRes(status: String): Int = when (status) {
    "SOURCE_EXACT" -> R.string.evidence_source_exact
    "SOURCE_CORROBORATED" -> R.string.evidence_source_corroborated
    "SOURCE_DERIVED" -> R.string.evidence_source_derived
    "GEOMETRIC_INFERRED" -> R.string.evidence_geometric_inferred
    "VISUAL_INFERRED" -> R.string.evidence_visual_inferred
    "ASSUMED" -> R.string.evidence_assumed
    "UNRESOLVED" -> R.string.evidence_unresolved
    "USER_CONFIRMED" -> R.string.evidence_user_confirmed
    else -> R.string.evidence_unknown
}

/**
 * The analyzer's confidence in words, so the only percentage in the owner's
 * way is the progress. The bands are presentation, stated here: from 0.85
 * "high", from 0.6 "medium", below "low". The figure itself is under
 * "Dane techniczne".
 */
@StringRes
fun confidenceWordRes(confidence: Double): Int = when {
    confidence >= 0.85 -> R.string.confidence_high
    confidence >= 0.6 -> R.string.confidence_medium
    else -> R.string.confidence_low
}

/** Dimensions read off the converted geometry, to the centimetre: "4,25 m". */
fun metres(v: Double): String = "${metresValue(v)} m"

/** The number of [metres] without its unit, for "4,25 × 7,5 m". */
fun metresValue(v: Double): String =
    String.format(Locale.ROOT, "%.2f", abs(v)).trimEnd('0').trimEnd('.').replace('.', ',')

/**
 * v3.56.0: the owner's own names for elements of the open house (today: its rooms), by object id. A name the owner
 * gave is the element's headline everywhere it is named; the model's own label stays under "Dane techniczne".
 */
val LocalOwnerNames = compositionLocalOf<Map<String, String>> { emptyMap() }

/** The element's headline in the owner's words. */
@Composable
fun elementTitle(obj: SceneObject): String = LocalOwnerNames.current[obj.id] ?: when (val t = ElementWords.title(obj)) {
    is ElementWords.Title.SourceName -> t.name
    is ElementWords.Title.Words -> stringResource(t.res)
}

@Composable
fun storeyText(storey: ElementWords.Storey): String = when (storey) {
    is ElementWords.Storey.SourceName -> storey.name
    ElementWords.Storey.Ground -> stringResource(R.string.storey_ground)
    is ElementWords.Storey.Numbered -> stringResource(R.string.storey_numbered, storey.number + 1)
}

/** The storey an element stands on, in the owner's words: the export's label, or the level's position. */
internal fun storeyOf(scene: ModelScene, obj: SceneObject): ElementWords.Storey? =
    ElementWords.storey(obj.metadata?.levelLabel ?: scene.levelLabel(obj.levelId), scene.levels.firstOrNull { it.id == obj.levelId }?.index)
