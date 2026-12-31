package com.hwface.editor.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

// Material 3 Expressive motion: bouncy springs and a quick press-in scale for buttons.

val ExpressiveSpring = spring<Float>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
val ExpressiveSnapSpring = spring<Float>(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium)

// Mockup motion: the sheet opens with a small overshoot (cubic-bezier(.38,1.21,.22,1)),
// and closes quickly without overshoot (cubic-bezier(.3,0,.8,.15)).
val SheetOpenSpring = spring<Float>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
val SheetCloseTween = tween<Float>(durationMillis = 300, easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f))
val PanelPopSpring = spring<Float>(dampingRatio = 0.66f, stiffness = Spring.StiffnessMedium)

/** Slides and fades an item in after a short delay, used to stagger the sheet contents. */
@Composable
fun Modifier.staggerItem(index: Int, visible: Boolean = true): Modifier {
    val progress = remember { Animatable(if (visible) 0f else 1f) }
    LaunchedEffect(visible) {
        if (visible) {
            progress.snapTo(0f)
            delay(80L + index * 40L)
            progress.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow))
        } else {
            progress.snapTo(1f)
        }
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 20
        val s = 0.94f + 0.06f * progress.value
        scaleX = s
        scaleY = s
    }
}

/** Scales the element down a little while pressed, with a spring back on release. */
@Composable
fun Modifier.expressivePress(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && pressed) pressedScale else 1f,
        animationSpec = ExpressiveSnapSpring,
        label = "pressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
