package com.hollow.app.isolation.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Global reduce-motion flag respected by stagger, press-scale, and count-up effects. */
val LocalReduceMotion = compositionLocalOf { false }

/**
 * Material 3 Expressive & HFW-style motion specs:
 * Silky physical springs for transitions, staggered list entrances, tactile press detents, and count-ups.
 */
object Motion {
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    private const val ENTER_MS = 280
    private const val EXIT_MS = 180
    private const val SETUP_ENTER_MS = 300
    private const val SETUP_EXIT_MS = 200

    fun expressiveSpatialOffsetSpec(): FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = 0.86f,
        stiffness = 440f
    )

    fun expressiveSpatialFloatSpec(): FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.84f,
        stiffness = 440f
    )

    fun expressiveEffectsFloatSpec(): FiniteAnimationSpec<Float> = spring(
        dampingRatio = 0.92f,
        stiffness = 620f
    )

    // Push/pop inside a flow (smooth shared-axis X slide + scale + fade)
    fun sharedAxisEnter(forward: Boolean): EnterTransition =
        slideInHorizontally(expressiveSpatialOffsetSpec()) { w -> if (forward) w / 4 else -w / 4 } +
            fadeIn(tween(ENTER_MS, easing = EmphasizedDecelerate)) +
            scaleIn(
                initialScale = if (forward) 0.96f else 1.015f,
                animationSpec = expressiveSpatialFloatSpec()
            )

    fun sharedAxisExit(forward: Boolean): ExitTransition =
        slideOutHorizontally(tween(EXIT_MS, easing = EmphasizedAccelerate)) { w -> if (forward) -w / 5 else w / 5 } +
            fadeOut(tween(EXIT_MS, easing = EmphasizedAccelerate))

    // Setup wizard step transition (smooth MD3 horizontal shared axis)
    fun setupStepEnter(forward: Boolean): EnterTransition =
        slideInHorizontally(expressiveSpatialOffsetSpec()) { w -> if (forward) w / 3 else -w / 3 } +
            fadeIn(tween(SETUP_ENTER_MS, easing = EmphasizedDecelerate))

    fun setupStepExit(forward: Boolean): ExitTransition =
        slideOutHorizontally(tween(SETUP_EXIT_MS, easing = EmphasizedAccelerate)) { w -> if (forward) -w / 4 else w / 4 } +
            fadeOut(tween(SETUP_EXIT_MS, easing = EmphasizedAccelerate))

    // Root gate transitions (Lock -> Onboarding -> Dashboard)
    fun rootStageEnter(): EnterTransition =
        fadeIn(tween(320, easing = EmphasizedDecelerate)) +
            scaleIn(initialScale = 0.96f, animationSpec = expressiveSpatialFloatSpec())

    fun rootStageExit(): ExitTransition =
        fadeOut(tween(180, easing = EmphasizedAccelerate)) +
            scaleOut(targetScale = 1.02f, animationSpec = tween(180, easing = EmphasizedAccelerate))

    // Expressive fade-through
    fun fadeThroughEnter(): EnterTransition =
        fadeIn(tween(ENTER_MS, easing = EmphasizedDecelerate)) +
            scaleIn(initialScale = 0.965f, animationSpec = expressiveSpatialFloatSpec())

    fun fadeThroughExit(): ExitTransition =
        fadeOut(tween(EXIT_MS, easing = EmphasizedAccelerate))

    // Bottom-tab peer switch
    fun tabEnter(forward: Boolean): EnterTransition =
        slideInHorizontally(expressiveSpatialOffsetSpec()) { w -> if (forward) w else -w } +
            fadeIn(tween(ENTER_MS / 2, easing = EmphasizedDecelerate))

    fun tabExit(forward: Boolean): ExitTransition =
        slideOutHorizontally(tween(EXIT_MS, easing = EmphasizedAccelerate)) { w -> if (forward) -w else w } +
            fadeOut(tween(EXIT_MS, easing = EmphasizedAccelerate))

    // Preview / viewer
    fun previewEnter(): EnterTransition =
        fadeIn(tween(ENTER_MS / 2)) +
            scaleIn(initialScale = 0.88f, animationSpec = expressiveSpatialFloatSpec())

    fun previewExit(): ExitTransition =
        fadeOut(tween(EXIT_MS)) +
            scaleOut(targetScale = 0.93f, animationSpec = tween(EXIT_MS, easing = EmphasizedAccelerate))
}

/**
 * HFW-style staggered entrance for list rows/cards:
 * Only animates on first compose while the list is not actively scrolling.
 */
@Composable
fun Modifier.staggerIn(index: Int, listState: ScrollableState? = null): Modifier {
    val reduce = LocalReduceMotion.current
    val scrolling = listState?.isScrollInProgress == true
    val animate = !reduce && !scrolling
    val entry = remember { Animatable(if (animate) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (animate) {
            if (index in 1..8) delay(index * 24L)
            entry.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 320f))
        }
    }
    return this.graphicsLayer {
        val e = entry.value
        if (e != 0f) {
            translationY = e * 22.dp.toPx()
            alpha = 1f - e.coerceIn(0f, 1f) * 0.82f
        }
    }
}

/** Springy shrink detent tied to an InteractionSource. */
@Composable
fun Modifier.pressScale(source: InteractionSource, pressedScale: Float = 0.96f): Modifier {
    val reduce = LocalReduceMotion.current
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduce) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium),
        label = "press_scale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Smooth count-up animation for dashboard metric tiles. */
@Composable
fun rememberCountUp(
    target: Int,
    animateFromZero: Boolean = true,
    startDelayMillis: Long = 0L,
    durationMillis: Int = 550
): Int {
    val reduce = LocalReduceMotion.current
    var shown by remember { mutableIntStateOf(if (animateFromZero && !reduce) 0 else target) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(target) {
        if (first && animateFromZero && !reduce && startDelayMillis > 0L) {
            delay(startDelayMillis)
        }
        first = false
        shown = target
    }
    val value by animateIntAsState(
        targetValue = shown,
        animationSpec = if (reduce) tween(0) else tween(durationMillis, easing = LinearOutSlowInEasing),
        label = "count_up"
    )
    return value
}
