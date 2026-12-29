package com.buildplan.preview.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.ui.edit.EditIcons

private class Step(val icon: ImageVector, val title: Int, val text: Int)

private val STEPS by lazy {
    listOf(
        Step(ShellIcons.turn, R.string.steps_look, R.string.steps_look_text),
        Step(CostIcons.plus, R.string.steps_costs, R.string.steps_costs_text),
        Step(EditIcons.pencil, R.string.steps_edit, R.string.steps_edit_text),
        Step(CostIcons.camera, R.string.steps_photos, R.string.steps_photos_text),
        Step(CostIcons.calendar, R.string.steps_after, R.string.steps_after_text),
    )
}

/**
 * Five short cards for whoever opens the app for the first time (APK 1433). They stand over the dock and leave the
 * house free: what a card says can be tried at once, under it.
 */
@Composable
internal fun FirstSteps(onDone: () -> Unit, modifier: Modifier = Modifier) {
    var at by rememberSaveable { mutableIntStateOf(0) }
    val motion = LocalMotionPolicy.current
    GlassSurface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(Radius.sheet)) {
        Column(Modifier.padding(start = Space.l, end = Space.s, top = Space.m, bottom = Space.xs)) {
            AnimatedContent(at.coerceIn(STEPS.indices), transitionSpec = { pageChange(motion, if (targetState > initialState) 1 else -1) }, label = "steps") { i ->
                val step = STEPS[i]
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                    Icon(step.icon, null, Modifier.padding(top = 2.dp).size(Sizes.icon), tint = glassAccent())
                    Column(Modifier.weight(1f).padding(end = Space.s), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(step.title), color = glassInk(), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(step.text), color = glassInk(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in STEPS.indices) Box(Modifier.size(6.dp).background(if (i == at) glassAccent() else glassLine(), CircleShape))
                }
                val last = at >= STEPS.lastIndex
                if (!last) TextButton(onClick = onDone) { Text(stringResource(R.string.steps_skip), color = glassMuted()) }
                TextButton(onClick = { if (last) onDone() else at++ }) { Text(stringResource(if (last) R.string.steps_done else R.string.steps_next), color = glassAccent()) }
            }
        }
    }
}
