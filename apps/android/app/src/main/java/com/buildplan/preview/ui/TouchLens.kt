package com.buildplan.preview.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun Modifier.clearClick(enabled: Boolean = true, label: String? = null, action: () -> Unit) =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
        enabled = enabled, role = Role.Button, onClickLabel = label, onClick = action)

// The largest displacement is at r = R/sqrt(5), below 0.061 R. Include room for
// the rim, shadow and bilinear filtering. This space is only in the drawing buffer.
internal object LensProfile {
    const val radiusDp = 156
    const val strength = 0.21f
    fun gutterPx(radius: Float) = ceil(radius * 0.12f).toInt()
}

private val LocalLensPane = staticCompositionLocalOf { false }

/** The whole panel responds once. Keep the normal semantics and interaction sources. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun LensControls(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalLensPane provides true,
        androidx.compose.material3.LocalRippleConfiguration provides null,
        androidx.compose.foundation.LocalIndication provides androidx.compose.material3.ripple(),
        content = content,
    )
}

@Composable
internal fun Modifier.panelLens() = if (LocalLensPane.current) this else touchLens()

/** Observe, never consume. The actual controls still handle scrolling, long press and accessibility. */
@Composable
internal fun Modifier.touchLens(): Modifier {
    val reduced = LocalMotionPolicy.current.reduced
    var down by remember { mutableStateOf(false) }
    var point by remember { mutableStateOf(Offset.Zero) }
    val pressure = animateFloatAsState(if (down) 1f else 0f, tween(if (down) 80 else 175), label = "glassPressure")
    val layer = rememberGraphicsLayer()
    val lens = remember(reduced) {
        if (!reduced && Build.VERSION.SDK_INT >= 33) runCatching { FingerOptics() }.getOrNull() else null
    }
    return pointerInput(Unit) {
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            point = first.position
            down = true
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id } ?: break
                    if (!change.pressed) break
                    point = change.position
                }
            } finally {
                down = false
            }
        }
    }.drawWithContent {
        val p = pressure.value.coerceIn(0f, 1f)
        if (p == 0f || size.minDimension <= 0f) {
            if (layer.renderEffect != null) layer.renderEffect = null
            drawContent()
            return@drawWithContent
        }
        // Keep the centre on the finger, including a drag out of the panel.
        val at = point
        val radius = LensProfile.radiusDp.dp.toPx()
        val margin = LensProfile.gutterPx(radius)
        val centre = at + Offset(margin.toFloat(), margin.toFloat())
        val effect = if (Build.VERSION.SDK_INT >= 33 && lens != null) {
            lens.effect(centre.x, centre.y, radius, p)
        } else null
        if (effect == null) {
            drawContent()
            // Older devices and reduced motion get a stationary, local highlight.
            drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.14f*p),
                Color.Transparent), center = at, radius = radius))
            return@drawWithContent
        }
        // RenderEffect clips its output to the layer, even with clip=false. Record
        // the pane into an oversized transparent layer without changing layout,
        // placement of the live backdrop, hit targets or neighbouring controls.
        val inset = margin.toFloat()
        val buffer = IntSize(size.width.roundToInt() + 2*margin, size.height.roundToInt() + 2*margin)
        layer.renderEffect = effect
        layer.record(size = buffer) {
            translate(inset, inset) { this@drawWithContent.drawContent() }
        }
        translate(-inset, -inset) { drawLayer(layer) }
    }
}

@RequiresApi(33)
private class FingerOptics {
    // Smooth displacement and zero slope at the perimeter. One sample of the control itself.
    private val shader = RuntimeShader("""
        uniform shader pane;
        uniform float4 lens;
        half4 main(float2 xy) {
            float2 d = xy - lens.xy;
            float radius2 = dot(d,d) / (lens.z*lens.z);
            if (radius2 >= 1.0) return pane.eval(xy);
            float falloff = 1.0 - radius2;
            float pull = lens.w * falloff * falloff;
            half4 color = pane.eval(xy - d * (${LensProfile.strength} * pull));
            color.rgb += half3(color.a * lens.w * (0.055*falloff*falloff));
            return color;
        }
    """)
    private var disabled = false
    fun effect(x: Float, y: Float, radius: Float, pressure: Float): RenderEffect? {
        if (disabled) return null
        return try {
            shader.setFloatUniform("lens",x,y,radius,pressure)
            android.graphics.RenderEffect.createRuntimeShaderEffect(shader,"pane").asComposeRenderEffect()
        } catch (_: IllegalArgumentException) {
            disabled = true
            null
        }
    }
}
