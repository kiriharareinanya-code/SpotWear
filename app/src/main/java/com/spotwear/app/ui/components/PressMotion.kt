package com.spotwear.app.ui.components

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Ported directly from NetMusicLite `PressMotion.kt`:
 * Asymmetric press vs release spring physics with 8.4% travel & 4.8% squash/stretch.
 */
object PressMotion {
    const val SCALE = 0.916f

    val DOWN: FiniteAnimationSpec<Float> =
        spring(dampingRatio = 0.72f, stiffness = 420f)

    val UP: FiniteAnimationSpec<Float> =
        spring(dampingRatio = 0.32f, stiffness = 560f)

    fun spec(pressed: Boolean): FiniteAnimationSpec<Float> = if (pressed) DOWN else UP

    fun stretchX(scale: Float): Float = 1f + (1f - scale) * (4f / 7f)
    fun stretchY(scale: Float): Float = 1f - (1f - scale) * (4f / 7f)
}

/**
 * Ported directly from NetMusicLite `PressStretch.kt`:
 * Non-consuming touch observer giving standalone buttons/cards M3E squash-stretch + spring rebound.
 */
@Composable
fun Modifier.pressStretch(
    enabled: Boolean = true,
    interactionSource: InteractionSource? = null,
    scaleTo: Float = PressMotion.SCALE
): Modifier {
    var observedPress by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) {
        if (!enabled) observedPress = false
    }
    val sourcePressed = if (interactionSource != null) {
        val collected by interactionSource.collectIsPressedAsState()
        collected
    } else {
        false
    }
    val pressed = enabled && if (interactionSource != null) sourcePressed else observedPress
    val scale by animateFloatAsState(
        targetValue = if (pressed) scaleTo else 1f,
        animationSpec = PressMotion.spec(pressed),
        label = "pressStretch"
    )
    if (!enabled) return this
    val observer = if (interactionSource != null) {
        Modifier
    } else {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                observedPress = true
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val touch = event.changes.firstOrNull { it.id == down.id } ?: break
                        val outside = touch.position.x < 0f || touch.position.x > size.width ||
                            touch.position.y < 0f || touch.position.y > size.height
                        if (!touch.pressed || outside ||
                            (touch.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) {
                            break
                        }
                    }
                } finally {
                    observedPress = false
                }
            }
        }
    }
    return this.then(observer).graphicsLayer {
        scaleX = PressMotion.stretchX(scale)
        scaleY = PressMotion.stretchY(scale)
    }
}

@Composable
fun M3ePressSurface(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.pressStretch(enabled = enabled), content = content)
}
