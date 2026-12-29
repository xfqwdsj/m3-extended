/*
 * Copyright 2025 Kyant
 *
 * Modified for M3X.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package top.ltfan.m3x.compose.foundation.gestures

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.ltfan.m3x.compose.animation.core.withDefaultVisibilityThreshold

/**
 * Coordinates a bounded dragged value, press response and velocity using caller-supplied motion.
 */
public class DampedDragState(
    private val animationScope: CoroutineScope,
    public val initialValue: Float,
    public val valueRange: ClosedRange<Float>,
    public val visibilityThreshold: Float,
    private val valueAnimationSpec: AnimationSpec<Float>,
    effectsAnimationSpec: AnimationSpec<Float>,
    spatialAnimationSpec: AnimationSpec<Float>,
    private val spatialMotionEnabled: () -> Boolean,
    public val initialScale: Float,
    public val pressedScale: Float,
    public val onDragStarted: DampedDragState.(position: Offset) -> Unit,
    public val onDragStopped: DampedDragState.(cancelled: Boolean, position: Offset?) -> Unit,
    public val onDrag:
        DampedDragState.(size: IntSize, position: Offset, dragAmount: Offset) -> Unit,
) {

    private val pressProgressAnimationSpec =
        effectsAnimationSpec.withDefaultVisibilityThreshold(0.001f)
    private val scaleAnimationSpec = spatialAnimationSpec.withDefaultVisibilityThreshold(0.001f)

    private val valueAnimation = Animatable(initialValue, visibilityThreshold)
    private val normalizedVelocity = mutableFloatStateOf(0f)
    private val pressProgressAnimation = Animatable(0f, 0.001f)
    private val scaleAnimation = Animatable(initialScale, 0.001f)

    private var isPressed = false
    private var releaseWaitJob: Job? = null

    public val value: Float
        get() = valueAnimation.value

    public val progress: Float
        get() = (value - valueRange.start) / (valueRange.endInclusive - valueRange.start)

    public val targetValue: Float
        get() = valueAnimation.targetValue

    public val pressProgress: Float
        get() = pressProgressAnimation.value.coerceIn(0f, 1f)

    public val scaleProgress: Float
        get() = (scaleAnimation.value - initialScale) / (pressedScale - initialScale)

    public val scaleX: Float
        get() = scaleAnimation.value

    public val scaleY: Float
        get() = scaleAnimation.value

    public val velocity: Float
        get() = normalizedVelocity.floatValue

    public val modifier: Modifier =
        Modifier.pointerInput(Unit) {
            inspectDragGestures(
                dragPass = PointerEventPass.Initial,
                onDragStart = { down ->
                    onDragStarted(down.position)
                    press()
                },
                onDragEnd = { up ->
                    up.consume()
                    onDragStopped(false, up.position)
                    release()
                },
                onDragCancel = {
                    onDragStopped(true, null)
                    release()
                },
            ) { change, dragAmount ->
                onDrag(size, change.position, dragAmount)
            }
        }

    /** Holds the press response across value animations until [release]. */
    public fun press() {
        isPressed = true
        releaseWaitJob?.cancel()
        animatePressResponse(true)
    }

    public fun release() {
        isPressed = false
        releaseWaitJob?.cancel()
        if (!spatialMotionEnabled()) {
            animatePressResponse(false)
            normalizedVelocity.floatValue = 0f
            return
        }
        releaseWaitJob = animationScope.launch {
            withFrameNanos {}
            val threshold = (valueRange.endInclusive - valueRange.start) * 0.025f
            snapshotFlow { value == targetValue || abs(value - targetValue) < threshold }
                .first { it }
            animatePressResponse(false)
        }
    }

    private fun animatePressResponse(pressed: Boolean) {
        // Animatable owns interruption so retargeting preserves each spring's current velocity.
        animationScope.launch {
            if (!spatialMotionEnabled()) {
                pressProgressAnimation.snapTo(0f)
                scaleAnimation.snapTo(initialScale)
                return@launch
            }
            launch {
                pressProgressAnimation.animateTo(
                    if (pressed) 1f else 0f,
                    pressProgressAnimationSpec,
                )
            }
            launch {
                scaleAnimation.animateTo(
                    if (pressed) pressedScale else initialScale,
                    scaleAnimationSpec,
                )
            }
        }
    }

    private suspend fun moveTo(value: Float) {
        val target = value.coerceIn(valueRange)
        if (spatialMotionEnabled()) {
            val span = valueRange.endInclusive - valueRange.start
            valueAnimation.animateTo(target, valueAnimationSpec) {
                normalizedVelocity.floatValue = if (span > 0f) velocity / span else 0f
            }
        } else valueAnimation.snapTo(target)
        normalizedVelocity.floatValue = 0f
    }

    public fun updateValue(value: Float) {
        animationScope.launch { moveTo(value) }
    }

    /** Animates selection with an arrival-bound press response when no press is held. */
    public fun animateToValue(value: Float) {
        animationScope.launch {
            val feedback = !isPressed && spatialMotionEnabled()
            if (feedback) animatePressResponse(true)
            launch { moveTo(value) }
            if (feedback) release()
        }
    }
}
