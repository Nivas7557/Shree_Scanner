package com.lumenscan.app.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

val LocalAnimatedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Centralized fluid motion specs tuned for silky 60/120 Hz navigation without harsh overshoot.
 */
object LumenMotionSpecs {
    // Ultra-fluid critically-damped spring for high refresh rate (90Hz / 120Hz) displays
    val fluidOffsetSpring = spring<IntOffset>(
        dampingRatio = 0.92f,
        stiffness = 420f
    )
    val fluidScaleSpring = spring<Float>(
        dampingRatio = 0.88f,
        stiffness = 380f
    )
    val pillPopSpring = spring<Float>(
        dampingRatio = 0.76f,
        stiffness = 450f
    )
    val crispFadeIn = tween<Float>(durationMillis = 220, easing = FastOutSlowInEasing)
    val crispFadeOut = tween<Float>(durationMillis = 150, easing = FastOutSlowInEasing)

    // Smooth parallax slide + gentle depth scale + crossfade between bottom-nav tabs.
    fun tabTransition(forward: Boolean): ContentTransform {
        val enterOffset = if (forward) { full: Int -> full / 10 } else { full: Int -> -full / 10 }
        val exitOffset = if (forward) { full: Int -> -full / 14 } else { full: Int -> full / 14 }
        return (fadeIn(crispFadeIn) +
            slideInHorizontally(fluidOffsetSpring, enterOffset) +
            scaleIn(initialScale = 0.985f, animationSpec = fluidScaleSpring)) togetherWith
            (fadeOut(crispFadeOut) +
                slideOutHorizontally(fluidOffsetSpring, exitOffset) +
                scaleOut(targetScale = 0.985f, animationSpec = fluidScaleSpring))
    }

    // Silky slide + subtle scale transition between scanner workflow stages (Camera -> Crop -> Studio -> Export).
    fun stageTransition(forward: Boolean): ContentTransform {
        val enterOffset = if (forward) { full: Int -> full / 8 } else { full: Int -> -full / 8 }
        val exitOffset = if (forward) { full: Int -> -full / 14 } else { full: Int -> full / 14 }
        return (fadeIn(crispFadeIn) +
            slideInHorizontally(fluidOffsetSpring, enterOffset) +
            scaleIn(initialScale = 0.975f, animationSpec = fluidScaleSpring)) togetherWith
            (fadeOut(crispFadeOut) +
                slideOutHorizontally(fluidOffsetSpring, exitOffset) +
                scaleOut(targetScale = 0.98f, animationSpec = fluidScaleSpring))
    }

    // Soft depth reveal when opening or closing the editor from the library.
    fun editorReveal(opening: Boolean): ContentTransform {
        return if (opening) {
            (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.955f, animationSpec = fluidScaleSpring)) togetherWith
                (fadeOut(tween(150, easing = FastOutSlowInEasing)) +
                    scaleOut(targetScale = 0.985f, animationSpec = fluidScaleSpring))
        } else {
            (fadeIn(tween(210, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.985f, animationSpec = fluidScaleSpring)) togetherWith
                (fadeOut(tween(140, easing = FastOutSlowInEasing)) +
                    scaleOut(targetScale = 0.955f, animationSpec = fluidScaleSpring))
        }
    }
}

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
 * Subtle spring scale feedback for tactile interactive elements.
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
