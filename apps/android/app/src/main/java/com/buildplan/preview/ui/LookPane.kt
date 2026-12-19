package com.buildplan.preview.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.buildplan.preview.R
import com.buildplan.preview.presentation.EffectsQuality
import com.buildplan.preview.presentation.LookFamily
import com.buildplan.preview.presentation.PresentationMode
import com.buildplan.preview.render.RenderStyle
import com.buildplan.preview.scene.ViewerState

@Composable
internal fun LookPane(
    state: ViewerState,
    family: LookFamily,
    onPresentation: (PresentationMode) -> Unit,
    onStyle: (RenderStyle) -> Unit,
    onEffects: (EffectsQuality) -> Unit = {},
) {
    for (mode in PresentationMode.entries.filter { it.family == family }) {
        PanelOption(
            label = stringResource(mode.labelRes()),
            supporting = stringResource(mode.descriptionRes()),
            selected = mode == state.presentation,
            onClick = { onPresentation(mode) },
        )
    }
    if (state.presentation.family != family) return
    if (state.presentation.usesStyle) {
        PanelRule()
        PanelGroupLabel(stringResource(R.string.tool_look_light))
        for (style in RenderStyle.entries) {
            PanelOption(stringResource(style.labelRes()), selected = style == state.style, onClick = { onStyle(style) })
        }
    }
    // The HDR look's cost, chosen where the look is: the full volume, or the lighter one for a weaker phone.
    if (state.presentation == PresentationMode.CINEMATIC) {
        PanelRule()
        PanelGroupLabel(stringResource(R.string.look_effects_heading))
        PanelOption(
            label = stringResource(R.string.look_effects_full),
            supporting = stringResource(R.string.look_effects_full_description),
            selected = state.effects == EffectsQuality.FULL,
            onClick = { onEffects(EffectsQuality.FULL) },
        )
        PanelOption(
            label = stringResource(R.string.look_effects_light),
            supporting = stringResource(R.string.look_effects_light_description),
            selected = state.effects == EffectsQuality.LIGHT,
            onClick = { onEffects(EffectsQuality.LIGHT) },
        )
    }
}
