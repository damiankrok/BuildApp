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
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role

@Composable
internal fun Modifier.clearClick(enabled: Boolean = true, label: String? = null, action: () -> Unit) =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
        enabled = enabled, role = Role.Button, onClickLabel = label, onClick = action)

/**
 * The finger's lens, sized by the pane it bulges (1412). A pane's size is the geometric mean of its sides: the
 * header capsule with ⋮ (97 × 48 dp) gets a lens of about 42 dp, the house pill with the logo about 66 dp, and a
 * full-width panel — the amount panel, the statistics sheet — at most [MAX_RADIUS_DP], 70 % of 1411's 156 dp.
 * A small lens also magnifies less: from [MAX_STRENGTH] (≈ 1.27× under the finger) down to [MIN_STRENGTH_SHARE]
 * of it, so the bulge of a 48 dp control's rim stays under 2 dp.
 *
 * The shader pulls a pixel at r·R from the finger in by r·s·(1 − r²)²·R; the largest outward shift of anything
 * the pane draws is therefore [PEAK_SHIFT]·s·R, at r = 1/√5. The drawing buffer adds that and the pane's own ink
 * outside its bounds — the soft depth under the glass and the contact hairline — so the lens never shows a cut.
 * This space is only in the drawing buffer: layout and touch targets keep their size.
 */
internal object LensProfile {
    const val MAX_RADIUS_DP = 109f
    const val MIN_RADIUS_DP = 20f
    /** Lens radius per dp of the pane's size (√(width·height)). */
    const val SIZE_FACTOR = 0.62f
    const val MAX_STRENGTH = 0.21f
    const val MIN_STRENGTH_SHARE = 0.6f
    /** max over r of r(1 − r²)², reached at r = 1/√5. */
    val PEAK_SHIFT = 16f / (25f * sqrt(5f))
    /** How far the glass draws outside its bounds: the deepest depth with its drop, and the contact hairline. */
    val overhangDp: Float get() = Depth.panel.value * (1f + DEPTH_DROP) + CONTACT_OUTSIDE_DP
    private const val CONTACT_OUTSIDE_DP = 1f
    /** Bilinear filtering and rounding, in pixels. */
    private const val FILTER_PX = 2f

    /** The lens radius for a pane of [widthDp] × [heightDp]. */
    fun radiusDp(widthDp: Float, heightDp: Float): Float =
        (SIZE_FACTOR * sqrt(max(widthDp, 0f) * max(heightDp, 0f))).coerceIn(MIN_RADIUS_DP, MAX_RADIUS_DP)

    /** The lens strength for a lens of [radiusDp]: the full strength only at the largest lens. */
    fun strength(radiusDp: Float): Float {
        val t = ((radiusDp - MIN_RADIUS_DP) / (MAX_RADIUS_DP - MIN_RADIUS_DP)).coerceIn(0f, 1f)
        return MAX_STRENGTH * (MIN_STRENGTH_SHARE + (1f - MIN_STRENGTH_SHARE) * t)
    }

    /** The magnification right under the finger. */
    fun magnification(strength: Float): Float = 1f / (1f - strength)

    /** The largest outward shift of the pane's drawing, in the units of [radius]. */
    fun peakShift(radius: Float, strength: Float): Float = PEAK_SHIFT * strength * radius

    /** The transparent margin of the lens's drawing buffer on every side, in pixels. */
    fun gutterPx(radiusPx: Float, strength: Float, density: Float): Int =
        ceil(peakShift(radiusPx, strength) + overhangDp * density + FILTER_PX).toInt()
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

/**
 * Observe, never consume. The actual controls still handle scrolling, long press and accessibility. A touch [still]
 * says yes to leaves the pane flat: quick typing must not bulge and redraw the whole card at every letter (1415).
 */
@Composable
internal fun Modifier.touchLens(still: (Offset) -> Boolean = { false }): Modifier {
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
            if (still(first.position)) return@awaitEachGesture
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
        val radiusDp = LensProfile.radiusDp(size.width / density, size.height / density)
        val radius = radiusDp * density
        val strength = LensProfile.strength(radiusDp)
        val margin = LensProfile.gutterPx(radius, strength, density)
        val centre = at + Offset(margin.toFloat(), margin.toFloat())
        val effect = if (Build.VERSION.SDK_INT >= 33 && lens != null) {
            lens.effect(centre.x, centre.y, radius, p, strength)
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
        uniform float strength;
        half4 main(float2 xy) {
            float2 d = xy - lens.xy;
            float radius2 = dot(d,d) / (lens.z*lens.z);
            if (radius2 >= 1.0) return pane.eval(xy);
            float falloff = 1.0 - radius2;
            float pull = lens.w * falloff * falloff;
            half4 color = pane.eval(xy - d * (strength * pull));
            color.rgb += half3(color.a * lens.w * (0.055*falloff*falloff));
            return color;
        }
    """)
    private var disabled = false
    fun effect(x: Float, y: Float, radius: Float, pressure: Float, strength: Float): RenderEffect? {
        if (disabled) return null
        return try {
            shader.setFloatUniform("lens",x,y,radius,pressure)
            shader.setFloatUniform("strength",strength)
            android.graphics.RenderEffect.createRuntimeShaderEffect(shader,"pane").asComposeRenderEffect()
        } catch (_: IllegalArgumentException) {
            disabled = true
            null
        }
    }
}
