package com.lumenscan.app.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

val LocalAnimatedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
private val LumenSharedBoundsTransform = BoundsTransform { _: Rect, _: Rect ->
    spring<Rect>(
        dampingRatio = 0.86f,
        stiffness = 380f
    )
}

/**
 * Attaches a Compose shared-element transition when rendered inside LumenScan's
 * [SharedTransitionLayout] + [AnimatedContent], and gracefully no-ops elsewhere.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.lumenSharedElement(
    key: String,
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled || key.isBlank()) return@composed this
    val sharedScope = LocalSharedTransitionScope.current ?: return@composed this
    val visScope = LocalAnimatedVisibilityScope.current ?: return@composed this
    with(sharedScope) {
        this@composed.sharedElement(
            rememberSharedContentState(key = key),
            visScope,
            boundsTransform = LumenSharedBoundsTransform
        )
    }
}

/**
 * Attaches a Compose shared-bounds transition (ideal for containers, titles, and chrome
 * morphing between Library cards and Document Studio headers).
 */
@OptIn(ExperimentalSharedTransitionApi::class)
fun Modifier.lumenSharedBounds(
    key: String,
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled || key.isBlank()) return@composed this
    val sharedScope = LocalSharedTransitionScope.current ?: return@composed this
    val visScope = LocalAnimatedVisibilityScope.current ?: return@composed this
    with(sharedScope) {
        this@composed.sharedBounds(
            rememberSharedContentState(key = key),
            visScope,
            boundsTransform = LumenSharedBoundsTransform
        )
    }
}

/**
 * Subtle MotionLayout-inspired spring scale for tactile interactive elements.
 */
@Composable
fun Modifier.lumenSpringScale(
    pressed: Boolean,
    targetScale: Float = 0.965f
): Modifier {
    val scale by animateFloatAsState(
        targetValue = if (pressed) targetScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "lumenSpringScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
