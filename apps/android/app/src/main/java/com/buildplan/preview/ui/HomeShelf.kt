package com.buildplan.preview.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buildplan.preview.R
import com.buildplan.preview.costs.Money
import com.buildplan.preview.costs.MoneyText

/** Portrait home. The amount still opens the ledger. Only the direct add button owns the cost-card origin. */
@Composable
internal fun HomeShelf(
    total: Money, dark: Boolean, card: CostCardLink, modifier: Modifier, active: DockPanel?,
    onList: () -> Unit, onAdd: () -> Unit, onView: () -> Unit, onStages: () -> Unit, onStats: () -> Unit,
) {
    GlassSurface(modifier, shape = RoundedCornerShape(28.dp), tint = Palette.GlassNight, bright = !dark) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.m, vertical = Space.s)) {
            val ink = glassInk()
            val accent = if (dark) Palette.Accent else Color(0xFF00634F)
            val text = MoneyText.format(total)
            val exact = stringResource(R.string.costs_counter, text)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth / LocalDensity.current.fontScale < 308.dp || text.length > 13
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(Radius.tile))
                        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.costs_counter_open), onClick = onList)
                        .semantics(mergeDescendants = true) { stateDescription = exact }
                        .padding(horizontal = Space.s, vertical = Space.xs)) {
                        Text(stringResource(R.string.home_spent), Modifier.clearAndSetSemantics {}, color = glassMuted(), style = MaterialTheme.typography.labelMedium)
                        Text(animatedSpend(total), Modifier.clearAndSetSemantics {}, color = ink, style = Measure.inline.copy(fontSize = if (text.length > 13) 20.sp else 26.sp,
                            lineHeight = 29.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    val add = stringResource(R.string.costs_menu_add)
                    Row(Modifier.onGloballyPositioned { card.seen(it.boundsInRoot(), 0f) }
                        .heightIn(min = Sizes.touch).widthIn(min = Sizes.touch)
                        .clip(RoundedCornerShape(16.dp)).background(accent)
                        .clickable(role = Role.Button, onClick = onAdd).padding(horizontal = Space.m),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterHorizontally)) {
                        val onAccent = if (dark) Palette.GlassInk else Color.White
                        Icon(CostIcons.plus, if (compact) add else null, tint = onAccent, modifier = Modifier.size(Sizes.icon))
                        if (!compact) Text(add, color = onAccent, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
            Spacer(Modifier.padding(top = Space.s).fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.14f)))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                @Composable fun RowScope.action(icon: ImageVector, id: Int, click: () -> Unit, selected: Boolean = false) {
                    val label = stringResource(id)
                    BoxWithConstraints(Modifier.weight(1f)) {
                        val compact = maxWidth / LocalDensity.current.fontScale < 94.dp
                        Row(Modifier.fillMaxWidth().heightIn(min = Sizes.touch)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable(role = Role.Button, onClick = click),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Space.xs, Alignment.CenterHorizontally)) {
                            Icon(icon, if (compact) label else null, tint = accent, modifier = Modifier.size(Sizes.iconSmall))
                            if (!compact) Text(label, color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
                action(ShellIcons.layers, R.string.dock_view_caption, onView, active == DockPanel.LAYERS)
                action(ShellIcons.stages, R.string.dock_stages, onStages, active == DockPanel.STAGES)
                action(ShellIcons.statistics, R.string.stats_title, onStats)
            }
        }
    }
}
