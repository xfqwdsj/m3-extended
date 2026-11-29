package top.ltfan.m3x.compose.foundation

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class GroupedLazyListAnimationTest {
    @Test
    fun reinsertingWithoutAnimationDropsTheDisappearingItem() = runComposeUiTest {
        val state = GroupedLazyListState()
        var phase by mutableStateOf(0)
        setContent {
            GroupedLazyColumn(Modifier.height(200.dp), state) {
                group {
                    if (phase != 1) {
                        item("returning") {
                            val modifier = Modifier.fillMaxWidth().height(40.dp)
                            Box(
                                if (phase == 0) modifier.animateItem(fadeOutSpec = tween(1_000))
                                else modifier,
                            )
                        }
                    }
                    item("other") {
                        Box(Modifier.fillMaxWidth().height(40.dp).animateItem())
                    }
                }
            }
        }
        waitForIdle()
        mainClock.autoAdvance = false

        val field = GroupedLazyLayoutItemAnimator::class.java.getDeclaredField("disappearingItems")
        field.isAccessible = true
        fun disappearingCount() = (field.get(state.itemAnimator) as List<*>).size

        runOnIdle { phase = 1 }
        mainClock.advanceTimeBy(64)
        runOnIdle {
            assertEquals(1, disappearingCount())
            phase = 2
        }
        mainClock.advanceTimeBy(64)
        runOnIdle { assertEquals(0, disappearingCount()) }
    }

    @Test
    fun animationStateRemainsConsistentAcrossInterruptedReorders() = runComposeUiTest {
        var order by mutableStateOf((0 until 10).toList())
        var animate by mutableStateOf(true)
        setContent {
            GroupedLazyColumn(modifier = Modifier.height(200.dp)) {
                group {
                    items(order, key = { it }) { value ->
                        Box(
                            Modifier.fillMaxWidth().height(40.dp).run {
                                if (animate) {
                                    animateItem(placementSpec = tween(1_000))
                                } else {
                                    this
                                }
                            },
                        ) {
                            Text(value.toString())
                        }
                    }
                }
            }
        }
        waitForIdle()
        mainClock.autoAdvance = false

        runOnIdle { order = order.reversed() }
        mainClock.advanceTimeByFrame()
        runOnIdle { animate = false }
        mainClock.advanceTimeByFrame()
        runOnIdle { order = order.sorted() }
        mainClock.advanceTimeByFrame()
        runOnIdle {
            animate = true
            order = order.reversed()
        }
        mainClock.advanceTimeByFrame()
        mainClock.autoAdvance = true
        waitForIdle()
    }

    @Test
    fun animateItemHandlesReorder() = runComposeUiTest {
        var order by mutableStateOf(listOf("first", "second", "third"))
        setContent {
            GroupedLazyColumn(modifier = Modifier.height(200.dp)) {
                group {
                    items(order, key = { it }) { value ->
                        Box(
                            Modifier.fillMaxWidth()
                                .height(40.dp)
                                .animateItem(
                                    fadeInSpec = null,
                                    placementSpec = tween(100),
                                    fadeOutSpec = null,
                                ),
                        ) {
                            Text(value)
                        }
                    }
                }
            }
        }
        waitForIdle()
        runOnIdle { order = listOf("third", "first", "second") }
        waitForIdle()
    }
}
