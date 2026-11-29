/*
 * Copyright 2020 The Android Open Source Project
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

package top.ltfan.m3x.compose.foundation

import androidx.annotation.IntRange as AndroidXIntRange
import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollIndicatorState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.layout.LazyLayoutPinnedItemList
import androidx.compose.foundation.lazy.layout.LazyLayoutPrefetchState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.annotation.FrequentlyChangingValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.Remeasurement
import androidx.compose.ui.layout.RemeasurementModifier
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.traceValue
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Creates and remembers a [GroupedLazyListState]. */
@Composable
public fun rememberGroupedLazyListState(
    initialFirstVisibleItemIndex: Int = 0,
    initialFirstVisibleItemScrollOffset: Int = 0,
): GroupedLazyListState =
    rememberSaveable(saver = GroupedLazyListState.Saver) {
        GroupedLazyListState(
            initialFirstVisibleItemIndex,
            initialFirstVisibleItemScrollOffset,
        )
    }

/** A state object for controlling and observing a grouped lazy list. */
@Stable
@OptIn(ExperimentalFoundationApi::class)
public class GroupedLazyListState
public constructor(
    firstVisibleItemIndex: Int = 0,
    firstVisibleItemScrollOffset: Int = 0,
) : ScrollableState {
    internal var hasLookaheadOccurred: Boolean = false
        private set

    internal var approachLayoutInfo: GroupedLazyListMeasureResult? = null
        private set

    private val scrollPosition =
        GroupedLazyListScrollPosition(
            firstVisibleItemIndex,
            firstVisibleItemScrollOffset,
        )

    public val firstVisibleItemIndex: Int
        @FrequentlyChangingValue get() = scrollPosition.index

    public val firstVisibleItemScrollOffset: Int
        @FrequentlyChangingValue get() = scrollPosition.scrollOffset

    internal val layoutInfoState =
        mutableStateOf(
            EmptyGroupedLazyListMeasureResult,
            neverEqualPolicy(),
        )

    public val layoutInfo: GroupedLazyListLayoutInfo
        get() = layoutInfoState.value

    public val interactionSource: InteractionSource
        get() = internalInteractionSource

    internal val internalInteractionSource: MutableInteractionSource = MutableInteractionSource()

    internal var scrollToBeConsumed = 0f
        private set

    internal val density: Density
        get() = layoutInfoState.value.density

    internal var skipItemPlacementAnimation: Boolean = false

    private val scrollableState = ScrollableState { -onScroll(-it) }

    internal var numMeasurePasses: Int = 0
        private set

    internal var prefetchingEnabled: Boolean = true

    internal var remeasurement: Remeasurement? = null
        private set

    internal val remeasurementModifier =
        object : RemeasurementModifier {
            override fun onRemeasurementAvailable(remeasurement: Remeasurement) {
                this@GroupedLazyListState.remeasurement = remeasurement
            }
        }

    internal val awaitLayoutModifier = GroupedLazyAwaitFirstLayoutModifier()

    internal val itemAnimator = GroupedLazyLayoutItemAnimator()

    internal val beyondBoundsInfo = GroupedLazyLayoutBeyondBoundsInfo()

    private val cacheWindowScope = GroupedLazyListCacheWindowScope()
    private val cacheWindow =
        CacheWindowLogic(
            groupedDefaultCacheWindow(
                { layoutInfo.visibleItemsAverageSize() },
                ComposeFoundationFlags.isUsingDynamicDefaultCacheWindowInLists,
            ),
        )

    private val useCacheWindow =
        ComposeFoundationFlags.isPreferDefaultCacheWindowOverPrefetchStrategyLazyList

    internal fun keepAround(
        result: GroupedLazyListMeasureResult,
        provider: GroupedLazyListMeasuredItemProvider,
        isLookingAhead: Boolean,
    ) {
        if (
            !useCacheWindow ||
                !prefetchingEnabled ||
                (isLookingAhead && ComposeFoundationFlags.isKeepAroundDuringLookaheadDisabled) ||
                !cacheWindow.hasValidBounds()
        )
            return
        val first = result.visibleItemsInfo.firstOrNull()?.index ?: return
        val last = result.visibleItemsInfo.last().index
        for (index in cacheWindow.perLaneCacheWindowStartIndex[0] until first) provider.keepAround(
            index,
        )
        for (index in last + 1..cacheWindow.perLaneCacheWindowEndItemIndex[0]) provider.keepAround(
            index,
        )
    }

    private inline fun withCacheWindow(
        result: GroupedLazyListMeasureResult,
        block: CacheWindowLogic.(GroupedLazyListCacheWindowScope) -> Unit,
    ) {
        cacheWindowScope.layoutInfo = result
        cacheWindow.block(cacheWindowScope)
    }

    private var currentPrefetchHandle: LazyLayoutPrefetchState.PrefetchHandle? = null

    private var prefetchIndex: Int = -1

    private var wasScrollingForward = false

    private var previousPassDelta = 0f

    private var previousPassItemCount = -1

    private fun calculateScrollOffset(): Int =
        (layoutInfo.visibleItemsAverageSize() * firstVisibleItemIndex) +
            firstVisibleItemScrollOffset

    internal val pinnedItems = LazyLayoutPinnedItemList()

    internal val nearestRange: IntRange by scrollPosition.nearestRangeState

    internal val measurementScopeInvalidator = GroupedLazyObservableScopeInvalidator()

    internal val placementScopeInvalidator = GroupedLazyObservableScopeInvalidator()

    internal val scrollDeltaBetweenPasses: Float
        get() = _lazyLayoutScrollDeltaBetweenPasses.scrollDeltaBetweenPasses

    private val _lazyLayoutScrollDeltaBetweenPasses = GroupedLazyLayoutScrollDeltaBetweenPasses()

    /** Instantly scrolls to [index], offset by [scrollOffset] pixels. */
    public suspend fun scrollToItem(
        @AndroidXIntRange(from = 0) index: Int,
        scrollOffset: Int = 0,
    ) {
        scroll { snapToItemIndexInternal(index, scrollOffset, forceRemeasure = true) }
    }

    /** Requests a scroll to [index] during the next remeasurement. */
    public fun requestScrollToItem(
        @AndroidXIntRange(from = 0) index: Int,
        scrollOffset: Int = 0,
    ) {
        if (isScrollInProgress) {
            layoutInfoState.value.coroutineScope.launch { scroll {} }
        }
        snapToItemIndexInternal(index, scrollOffset, forceRemeasure = false)
    }

    internal fun snapToItemIndexInternal(
        index: Int,
        scrollOffset: Int,
        forceRemeasure: Boolean,
    ) {
        val positionChanged =
            scrollPosition.index != index || scrollPosition.scrollOffset != scrollOffset
        if (positionChanged) itemAnimator.reset()
        if (positionChanged) resetPrefetchState()
        scrollPosition.requestPositionAndForgetLastKnownKey(index, scrollOffset)
        if (forceRemeasure) remeasurement?.forceRemeasure()
        else measurementScopeInvalidator.invalidateScope()
    }

    override suspend fun scroll(
        scrollPriority: MutatePriority,
        block: suspend ScrollScope.() -> Unit,
    ) {
        if (layoutInfoState.value === EmptyGroupedLazyListMeasureResult) {
            awaitLayoutModifier.waitForFirstLayout()
        }
        scrollableState.scroll(scrollPriority, block)
    }

    override fun dispatchRawDelta(delta: Float): Float = scrollableState.dispatchRawDelta(delta)

    override val isScrollInProgress: Boolean
        get() = scrollableState.isScrollInProgress

    override var canScrollForward: Boolean by mutableStateOf(false)
        private set

    override var canScrollBackward: Boolean by mutableStateOf(false)
        private set

    override val lastScrolledForward: Boolean
        get() = scrollableState.lastScrolledForward

    override val lastScrolledBackward: Boolean
        get() = scrollableState.lastScrolledBackward

    override val scrollIndicatorState: ScrollIndicatorState?
        field =
            object : ScrollIndicatorState {
                override val scrollOffset: Int
                    get() =
                        if (layoutInfo.reverseLayout) {
                            layoutInfo.calculateContentSize() -
                                layoutInfo.singleAxisViewportSize -
                                calculateScrollOffset()
                        } else {
                            calculateScrollOffset()
                        }

                override val contentSize: Int
                    get() = layoutInfo.calculateContentSize()

                override val viewportSize: Int
                    get() = layoutInfo.singleAxisViewportSize
            }

    internal fun onScroll(distance: Float): Float {
        if (distance < 0 && !canScrollForward || distance > 0 && !canScrollBackward) {
            return 0f
        }
        require(abs(scrollToBeConsumed) <= 0.5f) {
            "entered drag with non-zero pending scroll"
        }
        scrollToBeConsumed += distance

        if (abs(scrollToBeConsumed) > 0.5f) {
            val preScrollToBeConsumed = scrollToBeConsumed
            val intDelta = scrollToBeConsumed.fastRoundToInt()
            var scrolledLayoutInfo =
                layoutInfoState.value.copyWithScrollDeltaWithoutRemeasure(
                    delta = intDelta,
                    updateAnimations = !hasLookaheadOccurred,
                )
            if (scrolledLayoutInfo != null && approachLayoutInfo != null) {
                val scrolledApproachLayoutInfo =
                    approachLayoutInfo?.copyWithScrollDeltaWithoutRemeasure(
                        delta = intDelta,
                        updateAnimations = true,
                    )
                if (scrolledApproachLayoutInfo != null) {
                    approachLayoutInfo = scrolledApproachLayoutInfo
                } else {
                    scrolledLayoutInfo = null
                }
            }

            if (scrolledLayoutInfo != null) {
                applyMeasureResult(
                    result = scrolledLayoutInfo,
                    isLookingAhead = hasLookaheadOccurred,
                    visibleItemsStayedTheSame = true,
                )
                placementScopeInvalidator.invalidateScope()
                if (prefetchingEnabled) {
                    notifyPrefetchOnScroll(
                        preScrollToBeConsumed - scrollToBeConsumed,
                        scrolledLayoutInfo,
                    )
                }
            } else {
                remeasurement?.forceRemeasure()
                if (prefetchingEnabled) {
                    notifyPrefetchOnScroll(
                        preScrollToBeConsumed - scrollToBeConsumed,
                        layoutInfoState.value,
                    )
                }
            }
        }

        return if (abs(scrollToBeConsumed) <= 0.5f) {
            distance
        } else {
            val scrollConsumed = distance - scrollToBeConsumed
            scrollToBeConsumed = 0f
            scrollConsumed
        }
    }

    private fun notifyPrefetchOnScroll(
        delta: Float,
        layoutInfo: GroupedLazyListMeasureResult,
    ) {
        if (useCacheWindow) {
            withCacheWindow(layoutInfo) { scope -> with(scope) { onScroll(delta) } }
            return
        }
        if (layoutInfo.visibleItemsInfo.isNotEmpty()) {
            val scrollingForward = delta < 0
            val target =
                if (scrollingForward) {
                    layoutInfo.visibleItemsInfo.last().index + 1
                } else {
                    layoutInfo.visibleItemsInfo.first().index - 1
                }
            if (target in 0 until layoutInfo.totalItemsCount) {
                if (prefetchIndex != target) {
                    if (wasScrollingForward != scrollingForward) {
                        resetPrefetchState()
                    }
                    wasScrollingForward = scrollingForward
                    prefetchIndex = target
                    currentPrefetchHandle =
                        layoutInfoState.value.prefetchState?.schedulePrecompositionAndPremeasure(
                            target,
                            layoutInfoState.value.childConstraints,
                        )
                }
                if (scrollingForward) {
                    val last = layoutInfo.visibleItemsInfo.last()
                    val spacing = last.mainAxisSizeWithSpacings - last.size
                    val distanceToPrefetchItem =
                        last.offset + last.size + spacing - layoutInfo.viewportEndOffset
                    if (distanceToPrefetchItem < -delta) currentPrefetchHandle?.markAsUrgent()
                } else {
                    val first = layoutInfo.visibleItemsInfo.first()
                    val distanceToPrefetchItem = layoutInfo.viewportStartOffset - first.offset
                    if (distanceToPrefetchItem < delta) currentPrefetchHandle?.markAsUrgent()
                }
            }
        }
        previousPassDelta = delta
    }

    private fun notifyPrefetchOnVisibleItemsUpdated(layoutInfo: GroupedLazyListMeasureResult) {
        if (useCacheWindow) {
            withCacheWindow(layoutInfo) { scope -> with(scope) { onVisibleItemsUpdated() } }
            return
        }
        if (prefetchIndex != -1 && layoutInfo.visibleItemsInfo.isNotEmpty()) {
            val expected =
                if (wasScrollingForward) layoutInfo.visibleItemsInfo.last().index + 1
                else layoutInfo.visibleItemsInfo.first().index - 1
            if (prefetchIndex != expected) resetPrefetchState()
        }
        if (
            previousPassItemCount != -1 &&
                previousPassItemCount != layoutInfo.totalItemsCount &&
                previousPassDelta != 0f &&
                layoutInfo.visibleItemsInfo.isNotEmpty()
        ) {
            val target =
                if (previousPassDelta < 0) layoutInfo.visibleItemsInfo.last().index + 1
                else layoutInfo.visibleItemsInfo.first().index - 1
            if (target in 0 until layoutInfo.totalItemsCount) {
                currentPrefetchHandle?.cancel()
                prefetchIndex = target
                currentPrefetchHandle =
                    layoutInfoState.value.prefetchState?.schedulePrecompositionAndPremeasure(
                        target,
                        layoutInfoState.value.childConstraints,
                    )
            }
        }
        previousPassItemCount = layoutInfo.totalItemsCount
    }

    private fun resetPrefetchState() {
        cacheWindow.resetStrategy()
        prefetchIndex = -1
        currentPrefetchHandle?.cancel()
        currentPrefetchHandle = null
    }

    /** Animates scrolling to [index], offset by [scrollOffset] pixels. */
    public suspend fun animateScrollToItem(
        @AndroidXIntRange(from = 0) index: Int,
        scrollOffset: Int = 0,
    ) {
        try {
            skipItemPlacementAnimation = true
            scroll {
                GroupedLazyLayoutScrollScope(this@GroupedLazyListState, this)
                    .animateGroupedLazyScrollToItem(
                        index,
                        scrollOffset,
                        GroupedLazyNumberOfItemsToTeleport,
                        density,
                        searchStepLimit = { forward ->
                            val result = layoutInfoState.value
                            if (forward) {
                                val first = result.firstVisibleItem
                                (first?.mainAxisSizeWithSpacings ?: 0) -
                                    result.firstVisibleItemScrollOffset
                            } else {
                                result.firstVisibleItemScrollOffset + 1
                            }
                        },
                    )
            }
        } finally {
            skipItemPlacementAnimation = false
        }
    }

    internal fun applyMeasureResult(
        result: GroupedLazyListMeasureResult,
        isLookingAhead: Boolean,
        visibleItemsStayedTheSame: Boolean = false,
    ) {
        if (!isLookingAhead && hasLookaheadOccurred) {
            approachLayoutInfo = result
            Snapshot.withoutReadObservation {
                if (
                    _lazyLayoutScrollDeltaBetweenPasses.isActive &&
                        result.firstVisibleItem?.index == scrollPosition.index &&
                        result.firstVisibleItemScrollOffset == scrollPosition.scrollOffset
                ) {
                    _lazyLayoutScrollDeltaBetweenPasses.stop()
                }
            }
        } else {
            if (isLookingAhead) {
                hasLookaheadOccurred = true
                cacheWindow.hasLookaheadOccurred = true
            }
            canScrollBackward = result.canScrollBackward
            canScrollForward = result.canScrollForward
            scrollToBeConsumed -= result.consumedScroll
            layoutInfoState.value = result
            if (visibleItemsStayedTheSame) {
                scrollPosition.updateScrollOffset(result.firstVisibleItemScrollOffset)
            } else {
                traceVisibleItems(result)
                scrollPosition.updateFromMeasureResult(result)
                if (prefetchingEnabled) notifyPrefetchOnVisibleItemsUpdated(result)
            }
            if (isLookingAhead) {
                _lazyLayoutScrollDeltaBetweenPasses.updateScrollDeltaForApproach(
                    result.scrollBackAmount,
                    result.density,
                    result.coroutineScope,
                )
            }
            numMeasurePasses++
        }
    }

    private fun traceVisibleItems(measureResult: GroupedLazyListMeasureResult) {
        val firstVisibleItem = measureResult.visibleItemsInfo.firstOrNull()
        val lastVisibleItem = measureResult.visibleItemsInfo.lastOrNull()
        traceValue("firstVisibleItem:index", firstVisibleItem?.index?.toLong() ?: -1L)
        traceValue("lastVisibleItem:index", lastVisibleItem?.index?.toLong() ?: -1L)
    }

    internal fun updateScrollPositionIfTheFirstItemWasMoved(
        itemProvider: GroupedLazyListItemProvider,
        firstItemIndex: Int,
    ): Int = scrollPosition.updateScrollPositionIfTheFirstItemWasMoved(itemProvider, firstItemIndex)

    public companion object {
        /** The default [Saver] implementation for [GroupedLazyListState]. */
        public val Saver: Saver<GroupedLazyListState, *> =
            listSaver(
                save = { listOf(it.firstVisibleItemIndex, it.firstVisibleItemScrollOffset) },
                restore = {
                    GroupedLazyListState(
                        firstVisibleItemIndex = it[0],
                        firstVisibleItemScrollOffset = it[1],
                    )
                },
            )
    }
}

private val EmptyGroupedLazyListMeasureResult =
    GroupedLazyListMeasureResult(
        firstVisibleItem = null,
        firstVisibleItemScrollOffset = 0,
        canScrollForward = false,
        consumedScroll = 0f,
        measureResult =
            object : MeasureResult {
                override val width: Int = 0
                override val height: Int = 0

                @Suppress("PrimitiveInCollection")
                override val alignmentLines: Map<AlignmentLine, Int> = emptyMap()

                override fun placeChildren() {}
            },
        scrollBackAmount = 0f,
        visibleItemsInfo = emptyList(),
        viewportStartOffset = 0,
        viewportEndOffset = 0,
        totalItemsCount = 0,
        reverseLayout = false,
        orientation = Orientation.Vertical,
        afterContentPadding = 0,
        remeasureNeeded = false,
        coroutineScope = CoroutineScope(EmptyCoroutineContext),
        density = Density(1f),
        childConstraints = Constraints(),
        stickingItemsCombinedSize = 0,
        prefetchState = null,
    )

private const val GroupedLazyNumberOfItemsToTeleport = 100
