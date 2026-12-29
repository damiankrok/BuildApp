package com.buildplan.preview.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.analyzer.AnalysisStages
import com.buildplan.preview.analyzer.AnalysisState
import com.buildplan.preview.analyzer.AnalyzerFailure
import com.buildplan.preview.analyzer.AnalyzerMessages
import com.buildplan.preview.analyzer.RetryAction
import com.buildplan.preview.ui.edit.EditIcons

/** The ways to a new house. */
internal class AddHouseActions(val onSketch: () -> Unit, val onPlan: () -> Unit, val onOpen: (key: String) -> Unit)

/**
 * "Dodaj dom" (1432): the three ways to a house in the one glass that hangs from the logo — draw it, read a picture of
 * a plan, or paste a page. A link's analysis is started, watched, stopped, tried again and opened right here: there is
 * no other page to go to. The house stays in view behind the glass.
 */
@Composable
internal fun AddHousePage(analyzer: AnalyzerViewModel, actions: AddHouseActions, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = Space.xs)) {
        // A drawing of one's own comes first; a page is the third way in (1431).
        AddWay(EditIcons.pencil, R.string.add_house_sketch, R.string.add_house_sketch_body, actions.onSketch)
        AddWay(ShellIcons.page, R.string.add_house_plan, R.string.add_house_plan_body, actions.onPlan)
        Box(Modifier.padding(vertical = Space.xs).fillMaxWidth().height(1.dp).background(glassLine()))
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.s), verticalArrangement = Arrangement.spacedBy(Space.m)) {
            LinkWay(analyzer)
            LinkState(analyzer, actions.onOpen)
            Text(stringResource(R.string.add_house_own_use), style = MaterialTheme.typography.bodySmall, color = glassMuted())
        }
    }
}

@Composable
private fun AddWay(icon: ImageVector, @StringRes title: Int, @StringRes body: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(horizontal = Space.l, vertical = Space.m),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Icon(icon, null, tint = glassAccent(), modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xxs)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = glassInk())
            Text(stringResource(body), style = MaterialTheme.typography.bodySmall, color = glassMuted())
        }
        Icon(ShellIcons.chevronRight, null, tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
    }
}

/** The page's address: the same link, paste, check and start wherever a house is added ([AnalyzerViewModel.analyze]). */
@Composable
private fun LinkWay(analyzer: AnalyzerViewModel) {
    val clipboard = LocalClipboardManager.current
    // Starting the analysis puts the keyboard away: what follows is progress to watch, not text to type.
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val busy = analyzer.runtimeBusy
    val ready = !busy && analyzer.isConfigured && analyzer.link.isNotBlank()
    val start = {
        if (ready) {
            focus.clearFocus()
            keyboard?.hide()
            analyzer.analyze()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            Icon(ShellIcons.link, null, tint = glassAccent(), modifier = Modifier.size(26.dp))
            Text(stringResource(R.string.add_house_link), style = MaterialTheme.typography.titleMedium, color = glassInk())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            GlassField(
                analyzer.link, { if (!busy) analyzer.onLinkChange(it) }, stringResource(R.string.analyzer_link), Modifier.weight(1f).alignByBaseline(),
                placeholder = stringResource(R.string.switcher_link_placeholder),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { start() }),
                problem = analyzer.linkProblem,
                captionShown = false,
            )
            TextButton(onClick = { analyzer.pasteLink(clipboard.getText()?.text) }, enabled = !busy, modifier = Modifier.heightIn(min = Sizes.touch).alignByBaseline()) {
                Text(stringResource(R.string.analyzer_paste), color = if (busy) glassMuted() else glassAccent(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!analyzer.isConfigured) Text(stringResource(R.string.add_house_link_unavailable), style = MaterialTheme.typography.bodySmall, color = glassMuted())
    }
    if (!analyzer.isRunning && analyzer.state !is AnalysisState.Completed) InkButton(
        stringResource(R.string.add_house_link_start), onClick = start, enabled = ready, icon = ShellIcons.link,
        disabledContainer = Color.Transparent, disabledBorder = glassLine(), modifier = Modifier.fillMaxWidth(),
    )
}

/** Where the link's analysis is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkState(analyzer: AnalyzerViewModel, onOpen: (String) -> Unit) {
    val state = analyzer.state
    when {
        analyzer.isRunning -> {
            val percent = analysisPercent(analyzer)
            val percentWords = stringResource(R.string.percent_state, percent)
            val stage = (state as? AnalysisState.Polling)?.status?.stage
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                Text(stage?.let { AnalysisStages.DEFAULT_LABELS[it.id] } ?: stringResource(R.string.house_analysis_running_detail, percent),
                    style = MaterialTheme.typography.titleSmall, color = glassInk(), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                LinearProgressIndicator(progress = { percent / 100f }, color = glassAccent(), trackColor = glassLine(),
                    modifier = Modifier.fillMaxWidth().semantics { stateDescription = percentWords })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.add_house_running, percent), style = MaterialTheme.typography.bodySmall, color = glassMuted(), modifier = Modifier.weight(1f))
                    if (state is AnalysisState.Polling) TextButton(onClick = { analyzer.cancel() }, enabled = !analyzer.cancelling, modifier = Modifier.heightIn(min = Sizes.touch)) {
                        Text(stringResource(if (analyzer.cancelling) R.string.analyzer_cancelling else R.string.analyzer_cancel), color = glassAccent())
                    }
                }
            }
        }
        state is AnalysisState.Completed -> InkButton(stringResource(R.string.add_house_open), onClick = { onOpen(state.entry.key) }, icon = ShellIcons.check, modifier = Modifier.fillMaxWidth())
        state is AnalysisState.Failed -> {
            val clipboard = LocalClipboardManager.current
            val failure = state.failure
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Icon(ShellIcons.caution, null, tint = glassError(), modifier = Modifier.size(Sizes.iconSmall))
                    Text(AnalyzerMessages.title(failure), style = MaterialTheme.typography.titleSmall, color = glassInk())
                }
                Text(AnalyzerMessages.describe(failure), style = MaterialTheme.typography.bodySmall, color = glassInk())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                    if (state.retry != RetryAction.NONE) GlassAction(if (state.retry == RetryAction.REFINISH) R.string.analyzer_download_again else R.string.analyzer_retry) { analyzer.retry() }
                    if (failure is AnalyzerFailure.JobFailed) GlassAction(R.string.engine_copy_problem) { clipboard.setText(AnnotatedString("${failure.diagnosticCode}\n${failure.message}")) }
                    GlassAction(R.string.analyzer_dismiss) { analyzer.dismiss() }
                }
            }
        }
        else -> Unit
    }
}

@Composable
private fun GlassAction(@StringRes text: Int, onClick: () -> Unit) = TextButton(onClick = onClick, modifier = Modifier.heightIn(min = Sizes.touch)) { Text(stringResource(text), color = glassAccent()) }
