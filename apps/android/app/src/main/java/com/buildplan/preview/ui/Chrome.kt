package com.buildplan.preview.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.scene.SceneLoadProblem

/*
 * The small pieces every screen shares, in the Folding Rule's grammar: ink
 * buttons (never colour), sentence-case group labels (never eyebrows), choices
 * whose state is a mark as well as a word, and hairline rules only where a
 * measure is drawn.
 */

/** A quiet status line. */
@Composable
fun StatusText(text: String, modifier: Modifier = Modifier, color: Color = Palette.InkMuted, maxLines: Int = Int.MAX_VALUE) {
    Text(text = text, style = MaterialTheme.typography.labelMedium, color = color, modifier = modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** The one primary action of a screen: filled ink, graphite text. */
@Composable
fun InkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    /** K1.7: on glass a disabled action is an outline, not a dark slab (the cost card passes transparent + a rim). */
    disabledContainer: Color = Palette.Raised,
    disabledBorder: Color? = null,
) {
    val pane = modifier.panelLens().heightIn(min = Sizes.touch)
    LensControls {
        Button(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(Radius.control),
            border = if (!enabled && disabledBorder != null) androidx.compose.foundation.BorderStroke(1.dp, disabledBorder) else null,
            // Disabled keeps a readable label (InkFaint on Raised, above 4.5:1), never Material's faded default.
            colors = ButtonDefaults.buttonColors(
                containerColor = if (LocalBrightGlass.current) Palette.GlassAction else Palette.Ink,
                contentColor = if (LocalBrightGlass.current) Color.White else Palette.Ground,
                disabledContainerColor = disabledContainer,
                disabledContentColor = if (disabledBorder != null) glassMuted() else Palette.InkFaint,
            ),
            contentPadding = PaddingValues(horizontal = Space.l, vertical = Space.s),
            modifier = pane,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(Sizes.iconSmall))
                Box(Modifier.size(Space.s))
            }
            // Two lines before an ellipsis, like LineButton: "Zakończ i zacznij: Instalacja elektryczna" at large text
            // must not lose the name it is about (round D).
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/**
 * A quiet action at the text margin — no outline, no indent: the
 * second-order ways on from a screen ("Co to znaczy?", "Dodaj dom z linku",
 * "Dane techniczne"). The whole row is a 48 dp target.
 */
@Composable
fun QuietAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, color: Color = Palette.InkMuted) {
    Row(
        modifier = modifier
            .heightIn(min = Sizes.touch)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(Sizes.iconSmall))
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/**
 * Why a model could not be opened, in the owner's words, with the technical
 * account (English, for whoever diagnoses it) folded underneath. A null
 * [problem] means the build carries no model at all.
 */
@Composable
fun LoadProblem(problem: SceneLoadProblem?, message: String, modifier: Modifier = Modifier) {
    var details by rememberSaveable { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.xs)) {
        Text(
            stringResource(
                when (problem) {
                    null -> R.string.house_no_bundles
                    SceneLoadProblem.MISSING -> R.string.load_problem_missing
                    SceneLoadProblem.DAMAGED -> R.string.load_problem_damaged
                    SceneLoadProblem.UNREADABLE -> R.string.load_problem_unreadable
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.InkMuted,
        )
        if (problem != null) {
            QuietAction(stringResource(if (details) R.string.load_problem_details_hide else R.string.load_problem_details_show), onClick = { details = !details })
            if (details) StatusText(message)
        }
    }
}

/** A secondary action: an outline in hairline, ink text. */
@Composable
fun LineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    borderColor: Color = if (LocalBrightGlass.current) glassMuted() else Palette.RuleEmpty,
) {
    val pane = modifier.panelLens().heightIn(min = Sizes.touch)
    LensControls {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(Radius.control),
            border = androidx.compose.foundation.BorderStroke(1.dp, if (enabled) borderColor else Palette.Hairline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = glassInk(), disabledContentColor = glassMuted()),
            contentPadding = PaddingValues(horizontal = Space.l, vertical = Space.s),
            modifier = pane,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(Sizes.iconSmall))
                Box(Modifier.size(Space.s))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A heading inside a screen: more room above than below, and a heading for TalkBack. */
@Composable
fun SectionHeading(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = Space.xl, bottom = Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            color = Palette.Ink,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        trailing()
    }
}

/** The first row of a pane or sheet: what it is, and the one way to close it. */
@Composable
fun PanelHeader(title: String, closeLabel: String, onClose: () -> Unit, modifier: Modifier = Modifier, supporting: String? = null) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = Space.l, end = Space.xs, top = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = Palette.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (supporting != null) {
                Text(supporting, style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(onClick = onClose, modifier = Modifier.size(Sizes.touch).semantics { contentDescription = closeLabel }) {
            Icon(ShellIcons.close, contentDescription = null, tint = Palette.InkMuted, modifier = Modifier.size(Sizes.iconSmall))
        }
    }
}

/**
 * One choice in a pane: a ring that fills when chosen, the label, an
 * optional second line. The chosen one is told by its mark and its weight,
 * not by the others fading — every label stays full ink.
 */
@Composable
fun PanelOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
) {
    val motion = LocalMotionPolicy.current
    val mark by animateColorAsState(if (selected) glassAccent() else glassMuted(), motion.settle(), label = "optionMark")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.touch)
            .selectable(selected = selected, enabled = enabled, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = Space.l, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        Box(
            Modifier
                .size(10.dp)
                .then(if (selected) Modifier.background(mark, CircleShape) else Modifier.border(1.2.dp, mark, CircleShape)),
        )
        Column(Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) glassInk() else glassMuted(),
                fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (supporting != null) {
                Text(supporting, style = MaterialTheme.typography.bodySmall, color = glassMuted(), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A plain action row in a pane: no mark, the action's name. */
@Composable
fun PanelAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, supporting: String? = null) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.touch)
            .selectable(selected = false, enabled = enabled, onClick = onClick, role = Role.Button)
            .padding(horizontal = Space.l, vertical = Space.s),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = if (enabled) Palette.Ink else Palette.InkFaint, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodySmall, color = Palette.InkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The name of a group of choices: sentence case, muted, a heading for four rows — not an eyebrow. */
@Composable
fun PanelGroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = glassMuted(),
        modifier = modifier.padding(start = Space.l, end = Space.l, top = Space.m, bottom = Space.xxs).semantics { heading() },
    )
}

/** A hairline between groups. */
@Composable
fun PanelRule(modifier: Modifier = Modifier, inset: Dp = Space.l) {
    Box(modifier.fillMaxWidth().padding(horizontal = inset, vertical = Space.xs).height(1.dp).background(glassLine()))
}

/** Darkens the last rows of a list that continues below its edge, so a cut list never looks complete. */
fun Modifier.fadeBelowFold(scroll: androidx.compose.foundation.gestures.ScrollableState, color: Color, height: Dp = 32.dp): Modifier = drawWithContent {
    drawContent()
    if (scroll.canScrollForward) {
        val h = height.toPx()
        drawRect(
            brush = Brush.verticalGradient(listOf(Color.Transparent, color), startY = size.height - h, endY = size.height),
            topLeft = Offset(0f, size.height - h),
            size = Size(size.width, h),
        )
    }
}

/**
 * K1.6: the same signal on glass whose colour is not one colour (the frosted cost card): the last rows themselves
 * fade out into the glass, instead of a band of a fixed colour being laid over them.
 */
fun Modifier.fadeContentBelowFold(
    scroll: androidx.compose.foundation.gestures.ScrollableState,
    height: Dp = 32.dp,
    /** H1: also fade the rows cut at the top, under a head that stands outside the scroll. */
    alsoAbove: Boolean = false,
): Modifier =
    // An offscreen copy only while something is cut: a list that fits is drawn straight (1414).
    graphicsLayer {
        compositingStrategy = if (scroll.canScrollForward || alsoAbove && scroll.canScrollBackward)
            androidx.compose.ui.graphics.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.CompositingStrategy.Auto
    }
        .drawWithContent {
            drawContent()
            if (alsoAbove && scroll.canScrollBackward) {
                val h = height.toPx() / 2f
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = h),
                    size = Size(size.width, h),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            }
            if (scroll.canScrollForward) {
                val h = height.toPx()
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), startY = size.height - h, endY = size.height),
                    topLeft = Offset(0f, size.height - h),
                    size = Size(size.width, h),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            }
        }

/** [fadeContentBelowFold] for a row of choices cut at its end. */
fun Modifier.fadeContentPastEnd(scroll: androidx.compose.foundation.gestures.ScrollableState, width: Dp = 40.dp): Modifier =
    graphicsLayer {
        compositingStrategy = if (scroll.canScrollForward) androidx.compose.ui.graphics.CompositingStrategy.Offscreen
            else androidx.compose.ui.graphics.CompositingStrategy.Auto
    }
        .drawWithContent {
            drawContent()
            if (scroll.canScrollForward) {
                val w = width.toPx()
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - w, endX = size.width),
                    topLeft = Offset(size.width - w, 0f),
                    size = Size(w, size.height),
                    blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            }
        }

/** Darkens the end of a row that continues past its edge, so a cut row of choices never looks complete. */
fun Modifier.fadePastEnd(scroll: androidx.compose.foundation.gestures.ScrollableState, color: Color, width: Dp = 40.dp): Modifier = drawWithContent {
    drawContent()
    if (scroll.canScrollForward) {
        val w = width.toPx()
        drawRect(
            brush = Brush.horizontalGradient(listOf(Color.Transparent, color), startX = size.width - w, endX = size.width),
            topLeft = Offset(size.width - w, 0f),
            size = Size(w, size.height),
        )
    }
}

/**
 * A choice as a pill: the chosen one with the mint rim, a wash and a check (or the colour it stands for), every label
 * full ink. A radio choice by default; a multiple choice says [role] Checkbox. Shared by the named views and the cost
 * entry's chips.
 */
@Composable
fun PillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: Role = Role.RadioButton,
    /** A colour the choice stands for (a room in a split), shown as a dot when chosen instead of the check. */
    dot: Color? = null,
    enabled: Boolean = true,
    /** K1.7: a mark before the label while not chosen (the "+" of "Własna kategoria"). */
    icon: ImageVector? = null,
) {
    val shape = RoundedCornerShape(Radius.pill)
    val press = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier
            .heightIn(min = Sizes.touch)
            .panelLens()
            .selectable(selected = selected, enabled = enabled, interactionSource = press, indication = null, onClick = onClick, role = role)
            .background(if (selected) glassWash() else glassFill(), shape)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) glassAccent() else glassLine(), shape)
            .padding(horizontal = Space.l),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        if (!selected && icon != null) Icon(icon, contentDescription = null, tint = glassMuted(), modifier = Modifier.size(Sizes.iconSmall))
        if (selected) {
            if (dot != null) {
                Box(Modifier.size(12.dp).background(dot, CircleShape))
            } else {
                Icon(ShellIcons.check, contentDescription = null, tint = glassAccent(), modifier = Modifier.size(Sizes.iconSmall))
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) glassInk() else glassMuted(),
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
