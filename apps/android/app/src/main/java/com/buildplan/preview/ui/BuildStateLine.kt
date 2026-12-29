package com.buildplan.preview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.progress.BuildPhase
import com.buildplan.preview.progress.BuildSource
import com.buildplan.preview.progress.BuildState
import com.buildplan.preview.progress.ConstructionTimeline
import com.buildplan.preview.progress.FacadeFinish
import com.buildplan.preview.progress.RoomFinish

/**
 * Why the house is not whole, in one line — "Stan wg kosztów: ławy", "Oglądasz etap: Ściany" — and the way to the whole
 * one and back. A stage chosen on the axis stays (1419 took it back as soon as the panel was left), so this line is what
 * says so. Nothing while the finished design is what the owner sees anyway.
 */
@Composable
internal fun BuildStateLine(progress: ProgressViewModel, modifier: Modifier = Modifier) {
    val view = progress.view ?: return
    val state = view.nowBuild
    val last = ConstructionTimeline.STOPS.lastIndex
    val whole = view.previewStop == last
    val stage = view.previewStop?.takeIf { it != last }
    if (stage == null && state == null) return
    Row(modifier.fillMaxWidth().heightIn(min = Sizes.touch), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(
            when {
                stage != null -> stringResource(R.string.build_stage_shown, stopNames(view.stages).getOrElse(stage) { "" })
                whole -> stringResource(R.string.build_whole_shown)
                else -> state?.let { buildLine(it) }.orEmpty()
            },
            Modifier.weight(1f).padding(start = Space.s), color = glassMuted(), style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (stage != null && state != null) StateWay(stringResource(R.string.build_show_now), null) { progress.returnToNow() }
        // Without a state of its own "now" is the finished house already.
        if (whole) StateWay(stringResource(R.string.build_show_now), ShellIcons.back) { progress.returnToNow() }
        else StateWay(stringResource(R.string.build_show_whole), ShellIcons.house) { if (state == null) progress.returnToNow() else progress.previewStop(last) }
    }
}

/** One way from the state shown to another; with a picture it is the first of them and looks like a button. */
@Composable
private fun StateWay(label: String, icon: ImageVector?, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = Sizes.touch).clearClick(label = label, action = onClick).padding(vertical = 5.dp)
            .then(if (icon == null) Modifier else Modifier.background(glassFill(), CircleShape).border(1.dp, glassLine(), CircleShape))
            .heightIn(min = 38.dp).padding(horizontal = if (icon == null) Space.s else Space.m),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        if (icon != null) Icon(icon, null, tint = glassAccent(), modifier = Modifier.size(Sizes.iconSmall))
        Text(label, color = glassAccent(), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "Stan wg kosztów: okna i drzwi, tynki". */
@Composable
internal fun buildLine(state: BuildState): String = stringResource(when (state.source) {
    BuildSource.COSTS -> R.string.build_by_costs
    BuildSource.PROGRESS -> R.string.build_by_progress
    BuildSource.BOTH -> R.string.build_by_both
}, buildWords(state))

/** The furthest link of the house, then what is on its walls inside and out. */
@Composable
internal fun buildWords(state: BuildState): String {
    val finishes = listOfNotNull(
        when (state.inside) {
            RoomFinish.BLOCKS -> null
            RoomFinish.PLASTER -> R.string.build_plaster
            RoomFinish.BOARDS -> R.string.build_boards
            RoomFinish.SMOOTH -> R.string.build_smooth
            RoomFinish.PAINT -> R.string.build_paint
        },
        when (state.facade) {
            FacadeFinish.BLOCKS -> null
            FacadeFinish.INSULATION -> R.string.build_insulation
            FacadeFinish.DONE -> R.string.build_facade
        },
    )
    // Plaster says there are windows; without it the last thing raised is the news.
    val words = finishes.ifEmpty {
        listOf(when (state.structure) {
            BuildPhase.SITE -> if (state.levelled) R.string.build_site else R.string.build_site_rough
            BuildPhase.EXCAVATION -> R.string.build_excavation
            BuildPhase.FOOTINGS -> R.string.build_footings
            BuildPhase.FOUNDATION_WALLS -> R.string.build_foundation_walls
            BuildPhase.BASE_SLAB -> R.string.build_slab
            BuildPhase.WALLS -> R.string.build_walls
            BuildPhase.FLOOR_SLAB -> R.string.build_floor
            BuildPhase.UPPER_WALLS -> R.string.build_upper_walls
            BuildPhase.ROOF_SLAB -> R.string.build_roof_slab
            BuildPhase.ROOF -> R.string.build_roof
            BuildPhase.JOINERY -> R.string.build_joinery
        })
    }
    return words.map { stringResource(it) }.joinToString(", ")
}
