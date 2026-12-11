package fi.sakky.wilmafast.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * iOS-style rubber band state for a vertically scrolling container.
 *
 * The raw drag distance is tracked separately from what is drawn. The drawn
 * translation is [maxTranslationPx] * raw / (maxTranslationPx + raw), so the
 * first pixels follow the finger almost 1:1 and further pulling meets
 * progressively stronger resistance.
 */
@Stable
class RubberBandState internal constructor(
    private val maxTranslationPx: Float
) {
    var raw by mutableFloatStateOf(0f)
        private set

    private var settleJob: Job? = null

    /** Vertical translation to apply to the content, in pixels. */
    val translation: Float
        get() {
            val r = raw
            if (r == 0f) return 0f
            val magnitude = abs(r)
            return sign(r) * (maxTranslationPx * magnitude / (maxTranslationPx + magnitude))
        }

    fun drag(delta: Float) {
        if (delta == 0f) return
        settleJob?.cancel()
        settleJob = null
        raw = (raw + delta).coerceIn(-maxTranslationPx * 6f, maxTranslationPx * 6f)
    }

    /** Consumes a reversing drag before the list starts scrolling again. */
    fun unwind(delta: Float): Float {
        val current = raw
        if (current == 0f || delta * current >= 0f) return 0f
        // Do not overshoot past zero; only consume the part that removes the band.
        val consumed = if ((current + delta) * current <= 0f) -current else delta
        raw = current + consumed
        return consumed
    }

    fun settle(scope: CoroutineScope) {
        if (raw == 0f) return
        settleJob?.cancel()
        settleJob = scope.launch {
            animate(
                initialValue = raw,
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = 420f
                )
            ) { value, _ ->
                raw = value
            }
        }
    }

    fun reset() {
        settleJob?.cancel()
        settleJob = null
        raw = 0f
    }
}

@Stable
class RubberBandOverscroll internal constructor(
    val state: RubberBandState,
    val connection: NestedScrollConnection
)

@Composable
fun rememberRubberBandOverscroll(
    maxPull: Dp = 190.dp,
    enabled: Boolean = true
): RubberBandOverscroll {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val state = remember(density, maxPull) {
        RubberBandState(with(density) { maxPull.toPx() })
    }
    val connection = remember(state, scope, enabled) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!enabled || available.y == 0f) return Offset.Zero
                val consumed = state.unwind(available.y)
                return if (consumed == 0f) Offset.Zero else Offset(0f, consumed)
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (!enabled || available.y == 0f) return Offset.Zero
                // The list only reports an unconsumed vertical delta once it
                // has hit an edge (or its content fits entirely).
                state.drag(available.y)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!enabled || state.raw == 0f) return Velocity.Zero
                state.settle(scope)
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (enabled) state.settle(scope)
                return Velocity.Zero
            }
        }
    }
    return remember(state, connection) { RubberBandOverscroll(state, connection) }
}

/**
 * Reusable wrapper for any vertically scrollable tab content.
 *
 * The content lambda receives the modifier that must be applied to the
 * scrollable itself (LazyColumn, Column with verticalScroll, ...). Keeping the
 * nested-scroll modifier on the scrollable instead of the outer Box preserves
 * the exact behavior used by the schedule list while making it reusable.
 */
@Composable
fun RubberBandOverscrollContainer(
    modifier: Modifier = Modifier,
    resetKey: Any? = null,
    content: @Composable (Modifier) -> Unit
) {
    val rubberBand = rememberRubberBandOverscroll()
    LaunchedEffect(resetKey) { rubberBand.state.reset() }

    Box(modifier = modifier.clipToBounds()) {
        // Disable the platform stretch effect so only our rubber band runs.
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
            content(Modifier.fillMaxSize().rubberBand(rubberBand))
        }
    }
}

/** Applies the vertical rubber band to a scrollable container. */
fun Modifier.rubberBand(rubberBand: RubberBandOverscroll): Modifier =
    this
        .nestedScroll(rubberBand.connection)
        .graphicsLayer { translationY = rubberBand.state.translation }
