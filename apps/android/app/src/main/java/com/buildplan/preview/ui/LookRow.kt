package com.buildplan.preview.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buildplan.preview.R
import com.buildplan.preview.presentation.PresentationMode
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/**
 * The looks the house can be shown in (1417, OWNER: these eight, in this order, no categories). The renderer knows
 * more; what is not here is not offered, and [StartLook] brings a phone that remembers one of those to its neighbour.
 */
internal enum class HouseLook(val mode: PresentationMode, @StringRes val label: Int, @StringRes val description: Int) {
    MODEL(PresentationMode.MODEL, R.string.look_model, R.string.look_model_description),
    REALISTIC(PresentationMode.REALISTIC, R.string.look_realistic, R.string.look_realistic_description),
    CINEMATIC(PresentationMode.CINEMATIC, R.string.look_cinematic, R.string.look_cinematic_description),
    CLAY(PresentationMode.CLAY, R.string.look_clay, R.string.look_clay_description),
    LINE(PresentationMode.LINE, R.string.look_line, R.string.look_line_description),
    TECHNICAL(PresentationMode.TECHNICAL, R.string.look_technical, R.string.look_technical_description),
    XRAY(PresentationMode.XRAY, R.string.look_xray, R.string.look_xray_description),
    BLUEPRINT(PresentationMode.BLUEPRINT, R.string.look_blueprint, R.string.look_blueprint_description),
}

/** Where the chosen look stands in the row, for the stages that unfold out of it. Plain: written by layout, read by it. */
internal class LookPlaces {
    /** Each look's left edge and width in the scrolled row, px. */
    val left = FloatArray(HouseLook.entries.size)
    val width = FloatArray(HouseLook.entries.size)

    /** The chosen one's centre as a share of the row's visible width. */
    var centre = 0.5f

    /** The same, on the stages' axis, which stands a margin in from the glass. */
    val origin: Float get() = centre.coerceIn(0.05f, 0.95f)

    companion object {
        /** The scroll that puts a tile in the middle of the row, so its neighbours are seen on both sides. */
        fun scrollTo(left: Float, width: Float, viewport: Float, most: Int): Int =
            (left + width / 2f - viewport / 2f).roundToInt().coerceIn(0, most.coerceAtLeast(0))
    }
}

/** The eight looks in one row. A touch shows the house in it at once; the row stays, so looks can be compared. */
@Composable
internal fun LookRow(chosen: PresentationMode, scroll: ScrollState, places: LookPlaces, onChoose: (PresentationMode) -> Unit, live: Boolean) {
    val title = stringResource(R.string.look_title)
    val at = HouseLook.entries.indexOfFirst { it.mode == chosen }
    val seen = remember { intArrayOf(-1) }
    val reduced = LocalMotionPolicy.current.reduced
    LaunchedEffect(at) {
        if (at < 0) return@LaunchedEffect
        // Measured first: the row opens already at the chosen look, and glides only when another one is chosen.
        snapshotFlow { scroll.viewportSize }.first { it > 0 }
        val to = LookPlaces.scrollTo(places.left[at], places.width[at], scroll.viewportSize.toFloat(), scroll.maxValue)
        if (seen[0] < 0 || reduced) scroll.scrollTo(to) else scroll.animateScrollTo(to)
        seen[0] = at
    }
    Row(
        Modifier.fillMaxWidth().padding(bottom = Space.s)
            .then(if (live) Modifier.semantics { paneTitle = title } else Modifier.clearAndSetSemantics { }.pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { if (it.pressed != it.previousPressed) it.consume() } }
            })
            .selectableGroup().fadeContentPastEnd(scroll, alsoBefore = true).horizontalScroll(scroll).padding(horizontal = 6.dp),
    ) {
        for ((i, look) in HouseLook.entries.withIndex()) LookTile(look, i == at, Modifier.onPlaced {
            places.left[i] = it.positionInParent().x
            places.width[i] = it.size.width.toFloat()
            if (i == at && scroll.viewportSize > 0) places.centre = (places.left[i] + places.width[i] / 2f - scroll.value) / scroll.viewportSize
        }) { onChoose(look.mode) }
    }
}

@Composable
private fun LookTile(look: HouseLook, chosen: Boolean, modifier: Modifier, onChoose: () -> Unit) {
    val spoken = "${stringResource(look.label)}. ${stringResource(look.description)}"
    val accent = glassAction()
    Column(
        modifier.widthIn(min = 90.dp).clip(RoundedCornerShape(Radius.tile))
            .selectable(chosen, role = Role.RadioButton, onClick = onChoose)
            .semantics { contentDescription = spoken }
            .heightIn(min = Sizes.touch).padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Box {
            LookPicture(look, Modifier.size(PICTURE_W, PICTURE_H).drawBehind {
                if (!chosen) return@drawBehind
                val out = 3.5.dp.toPx()
                drawRoundRect(accent, Offset(-out, -out), Size(size.width + out * 2, size.height + out * 2),
                    CornerRadius(PICTURE_CORNER.toPx() + out), style = Stroke(2.5.dp.toPx()))
            })
            // Chosen is a ring, a mark and a heavier name; never the colour alone.
            if (chosen) Box(Modifier.align(Alignment.BottomEnd).padding(Space.xxs).size(18.dp).background(accent, CircleShape), contentAlignment = Alignment.Center) {
                Icon(ShellIcons.check, null, tint = glassOnAction(), modifier = Modifier.size(13.dp))
            }
        }
        Text(stringResource(look.label), Modifier.clearAndSetSemantics { }, color = glassInk(), maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.labelMedium, fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium)
    }
}

internal val PICTURE_W = 78.dp
internal val PICTURE_H = 54.dp
internal val PICTURE_CORNER = 12.dp
