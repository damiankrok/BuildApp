package com.buildplan.preview.ui

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.DrawScope

/** The house lies in a layer of its own under the app's drawing and cannot be read from it here: panes take their plain glass. */
internal class HouseBackdrop { fun Modifier.recordViewport(): Modifier = this; fun release() {} }
internal val LocalHouseBackdrop = staticCompositionLocalOf<HouseBackdrop?> { null }
class LiquidGlass internal constructor() { internal var inWindow = Offset.Unspecified }
@Composable fun rememberLiquidGlass(enabled: Boolean = true): LiquidGlass? = null
fun Modifier.placeLiquid(glass: LiquidGlass?): Modifier = this
internal fun Outline.cornerPx(): Float = when (this) { is Outline.Rounded -> roundRect.topLeftCornerRadius.x; else -> 0f }
internal fun DrawScope.drawLiveGlass(glass: LiquidGlass?, corner: Float) = false
private val RimLight = arrayOf(0f to Color.White.copy(alpha = 0.55f), 0.45f to Color.White.copy(alpha = 0.08f), 1f to Color.White.copy(alpha = 0.3f))
internal fun DrawScope.drawLiquidRim(outline: Outline, alpha: Float) {
    if (alpha <= 0f) return
    val rim = Brush.linearGradient(*RimLight, start = Offset.Zero, end = Offset(size.width, size.height))
    drawOutline(outline, rim, style = Stroke(width = 6.dp.toPx()), alpha = alpha * 0.22f)
    drawOutline(outline, rim, style = Stroke(width = 2.5.dp.toPx()), alpha = alpha)
}
