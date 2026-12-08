package top.ltfan.m3x.compose.foundation

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import top.ltfan.m3x.compose.foundation.gestures.DampedDragState

@OptIn(ExperimentalCoroutinesApi::class)
class DampedDragLifecycleTest {
    @Test fun repressBeforeReleaseFrameKeepsPressedResponse(): TestResult = repressCase(0)

    @Test
    fun repressWhileReleaseWaitsForPositionKeepsPressedResponse(): TestResult = repressCase(160)

    @Test fun repressDuringReleaseAnimationRestoresPressedResponse(): TestResult = repressCase(1056)

    @Test
    fun valueSelectionWhilePressedDoesNotReleaseResponse(): TestResult = repressCase(160, true)

    private fun repressCase(
        releaseDelay: Long,
        selectWhilePressed: Boolean = false,
    ): TestResult = runTest {
        val clock =
            object : MonotonicFrameClock {
                override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                    delay(16)
                    val result = onFrame(testScheduler.currentTime * 1_000_000)
                    Snapshot.sendApplyNotifications()
                    return result
                }
            }
        val animation =
            DampedDragState(
                CoroutineScope(coroutineContext + clock),
                0f,
                0f..2f,
                0.001f,
                tween(1000, easing = LinearEasing),
                tween(200, easing = LinearEasing),
                tween(200, easing = LinearEasing),
                { true },
                1f,
                78f / 56f,
                {},
                { _, _ -> },
                { _, _, _ -> },
            )
        animation.press()
        advanceUntilIdle()
        animation.updateValue(2f)
        animation.release()
        advanceTimeBy(releaseDelay)
        runCurrent()
        val beforePress = animation.pressProgress
        val beforeScale = animation.scaleX
        if (releaseDelay == 1056L) assertTrue(beforePress > 0f && beforePress < 1f)
        animation.press()
        runCurrent()
        assertEquals(beforePress, animation.pressProgress)
        assertEquals(beforeScale, animation.scaleX)
        if (selectWhilePressed) animation.animateToValue(1f)
        advanceTimeBy(240)
        runCurrent()
        val pressed = Triple(1f, animation.pressedScale, animation.pressedScale)
        assertEquals(pressed, Triple(animation.pressProgress, animation.scaleX, animation.scaleY))
        val responses = mutableListOf<Triple<Float, Float, Float>>()
        backgroundScope.launch {
            snapshotFlow { Triple(animation.pressProgress, animation.scaleX, animation.scaleY) }
                .collect { responses += it }
        }
        runCurrent()
        advanceUntilIdle()
        assertTrue(responses.isNotEmpty())
        assertTrue(
            responses.all { it == pressed },
            "An earlier release must not outlive retouch: $responses",
        )
        assertEquals(if (selectWhilePressed) 1f else 2f, animation.value)
        animation.release()
        advanceUntilIdle()
        assertEquals(0f, animation.pressProgress)
        assertEquals(animation.initialScale, animation.scaleX)
        assertEquals(animation.initialScale, animation.scaleY)
        assertEquals(0f, animation.velocity)
    }
}
