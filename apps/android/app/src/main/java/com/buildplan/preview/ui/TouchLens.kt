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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun Modifier.clearClick(enabled: Boolean = true, label: String? = null, action: () -> Unit) =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null,
        enabled = enabled, role = Role.Button, onClickLabel = label, onClick = action)

/** Observe, never consume. The actual controls still handle scrolling, long press and accessibility. */
@Composable
internal fun Modifier.touchLens(): Modifier {
    val reduced = LocalMotionPolicy.current.reduced
    var down by remember { mutableStateOf(false) }
    var point by remember { mutableStateOf(Offset.Zero) }
    val pressure = animateFloatAsState(if (down) 1f else 0f, tween(if (down) 80 else 175), label = "glassPressure")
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
    }.graphicsLayer {
        val p = pressure.value
        renderEffect = null
        scaleX = 1f
        scaleY = 1f
        alpha = 1f
        if (p > 0f && size.minDimension > 0f) {
            val x = point.x.coerceIn(0f,size.width)
            val y = point.y.coerceIn(0f,size.height)
            if (reduced) {
                alpha = 1f - 0.13f*p
            } else {
                if (Build.VERSION.SDK_INT >= 33 && lens != null) {
                    renderEffect = lens.effect(x,y,78.dp.toPx(),p)
                }
                // A light lift keeps the outer rim from being cropped by the effect's input layer.
                transformOrigin = TransformOrigin(x/size.width,y/size.height)
                val lift = if (renderEffect == null) 0.045f else 0.012f
                scaleX = 1f + p*lift
                scaleY = scaleX
            }
        }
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
            half4 color = pane.eval(xy - d * (0.21 * pull));
            float glint = 1.0 - smoothstep(0.0,0.12,abs(radius2-0.42));
            color.rgb += half3(color.a * lens.w * (0.047*falloff + 0.085*glint*max(0.0,-d.y/lens.z)));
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
