/*
 * Copyright 2021 The Android Open Source Project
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

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.checkScrollableContainerConstraints
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.lazy.layout.LazyLayout
import androidx.compose.foundation.lazy.layout.LazyLayoutMeasurePolicy
import androidx.compose.foundation.lazy.layout.LazyLayoutPrefetchState
import androidx.compose.foundation.scrollableArea
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GroupedLazyListLayout(
    modifier: Modifier,
    state: GroupedLazyListState,
    contentPadding: PaddingValues,
    reverseLayout: Boolean,
    isVertical: Boolean,
    horizontalAlignment: Alignment.Horizontal?,
    verticalAlignment: Alignment.Vertical?,
    groupArrangement: GroupedLazyGroupArrangement,
    itemArrangement: GroupedLazyItemArrangement,
    itemSpacing: ((previousKey: Any, nextKey: Any) -> Dp?)?,
    groupSpacing: ((previousGroupLastKey: Any, nextGroupFirstKey: Any) -> Dp?)?,
    flingBehavior: FlingBehavior,
    userScrollEnabled: Boolean,
    overscrollEffect: OverscrollEffect?,
    content: GroupedLazyListScope.() -> Unit,
) {
    val latestContent = rememberUpdatedState(content)
    val itemProviderLambda =
        rememberGroupedLazyListItemProviderLambda(state) {
            buildGroupedLazyList(
                isVertical = isVertical,
                reverse = reverseLayout,
                groupArrangement = groupArrangement,
                itemArrangement = itemArrangement,
                itemSpacing = itemSpacing,
                groupSpacing = groupSpacing,
                content = latestContent.value,
            )
        }
    val semanticState = rememberGroupedLazyListSemanticState(state, isVertical)
    val coroutineScope = rememberCoroutineScope()
    val graphicsContext = LocalGraphicsContext.current
    val stickyHeadersEnabled = !LocalScrollCaptureInProgress.current
    val beyondBoundsItemCount = groupedLazyDefaultBeyondBoundsItemCount()
    val prefetchState =
        remember(state) {
            LazyLayoutPrefetchState {
                val count =
                    nestedPrefetchItemCount.takeUnless { it == -1 }
                        ?: GroupedLazyNestedPrefetchItemCount
                repeat(count) { offset ->
                    schedulePrecomposition(
                        Snapshot.withoutReadObservation { state.firstVisibleItemIndex } + offset,
                    )
                }
            }
        }

    val measurementInvalidator = state.measurementScopeInvalidator
    val measurePolicy =
        remember(
            itemProviderLambda,
            state,
            contentPadding,
            reverseLayout,
            isVertical,
            horizontalAlignment,
            verticalAlignment,
            coroutineScope,
            graphicsContext,
            stickyHeadersEnabled,
            beyondBoundsItemCount,
            prefetchState,
        ) {
            LazyLayoutMeasurePolicy { containerConstraints ->
                measurementInvalidator.attachToScope()
                val hasLookaheadOccurred = state.hasLookaheadOccurred || isLookingAhead
                checkScrollableContainerConstraints(
                    containerConstraints,
                    if (isVertical) Orientation.Vertical else Orientation.Horizontal,
                )

                val startPadding =
                    if (isVertical) {
                        contentPadding.calculateLeftPadding(layoutDirection).roundToPx()
                    } else {
                        contentPadding.calculateStartPadding(layoutDirection).roundToPx()
                    }
                val endPadding =
                    if (isVertical) {
                        contentPadding.calculateRightPadding(layoutDirection).roundToPx()
                    } else {
                        contentPadding.calculateEndPadding(layoutDirection).roundToPx()
                    }
                val topPadding = contentPadding.calculateTopPadding().roundToPx()
                val bottomPadding = contentPadding.calculateBottomPadding().roundToPx()
                val totalVerticalPadding = topPadding + bottomPadding
                val totalHorizontalPadding = startPadding + endPadding
                val totalMainAxisPadding =
                    if (isVertical) totalVerticalPadding else totalHorizontalPadding
                val beforeContentPadding =
                    when {
                        isVertical && !reverseLayout -> topPadding
                        isVertical && reverseLayout -> bottomPadding
                        !isVertical && !reverseLayout -> startPadding
                        else -> endPadding
                    }
                val afterContentPadding = totalMainAxisPadding - beforeContentPadding
                val contentConstraints =
                    containerConstraints.offset(-totalHorizontalPadding, -totalVerticalPadding)
                val itemProvider = itemProviderLambda()
                itemProvider.itemScope.setMaxSize(
                    width = contentConstraints.maxWidth,
                    height = contentConstraints.maxHeight,
                )

                val mainAxisAvailableSize =
                    if (isVertical) {
                        containerConstraints.maxHeight - totalVerticalPadding
                    } else {
                        containerConstraints.maxWidth - totalHorizontalPadding
                    }
                val visualItemOffset =
                    if (!reverseLayout || mainAxisAvailableSize > 0) {
                        IntOffset(startPadding, topPadding)
                    } else {
                        IntOffset(-endPadding, -bottomPadding)
                    }
                val measuredItemProvider =
                    GroupedLazyListMeasuredItemProvider(
                        constraints = contentConstraints,
                        isVertical = isVertical,
                        itemProvider = itemProvider,
                        measureScope = this,
                        horizontalAlignment = horizontalAlignment,
                        verticalAlignment = verticalAlignment,
                        layoutDirection = layoutDirection,
                        reverseLayout = reverseLayout,
                        beforeContentPadding = beforeContentPadding,
                        afterContentPadding = afterContentPadding,
                        visualOffset = visualItemOffset,
                        animator = state.itemAnimator,
                    )

                val firstVisibleItemIndex: Int
                val firstVisibleScrollOffset: Int
                Snapshot.withoutReadObservation {
                    firstVisibleItemIndex =
                        state.updateScrollPositionIfTheFirstItemWasMoved(
                            itemProvider,
                            state.firstVisibleItemIndex,
                        )
                    firstVisibleScrollOffset = state.firstVisibleItemScrollOffset
                }
                val pinnedItems =
                    itemProvider.calculateGroupedLazyLayoutPinnedIndices(
                        pinnedItemList = state.pinnedItems,
                        beyondBoundsInfo = state.beyondBoundsInfo,
                    )
                val scrollToBeConsumed =
                    if (isLookingAhead || !hasLookaheadOccurred) {
                        state.scrollToBeConsumed
                    } else {
                        state.scrollDeltaBetweenPasses
                    }
                val measureResult =
                    measureGroupedLazyList(
                        itemsCount = itemProvider.itemCount,
                        measuredItemProvider = measuredItemProvider,
                        content = itemProvider.content,
                        mainAxisAvailableSize = mainAxisAvailableSize,
                        beforeContentPadding = beforeContentPadding,
                        afterContentPadding = afterContentPadding,
                        firstVisibleItemIndex = firstVisibleItemIndex,
                        firstVisibleItemScrollOffset = firstVisibleScrollOffset,
                        scrollToBeConsumed = scrollToBeConsumed,
                        constraints = contentConstraints,
                        isVertical = isVertical,
                        reverseLayout = reverseLayout,
                        density = this,
                        itemAnimator = state.itemAnimator,
                        beyondBoundsItemCount = beyondBoundsItemCount,
                        pinnedItems = pinnedItems,
                        stickyHeadersEnabled = stickyHeadersEnabled,
                        hasLookaheadOccurred = hasLookaheadOccurred,
                        isLookingAhead = isLookingAhead,
                        coroutineScope = coroutineScope,
                        graphicsContext = graphicsContext,
                        shouldRunItemAnimation = !state.skipItemPlacementAnimation,
                        layout = { width, height, placement ->
                            layout(
                                containerConstraints.constrainWidth(width + totalHorizontalPadding),
                                containerConstraints.constrainHeight(height + totalVerticalPadding),
                                emptyMap(),
                            ) {
                                placement()
                                state.placementScopeInvalidator.attachToScope()
                            }
                        },
                        prefetchState = prefetchState,
                    )
                state.applyMeasureResult(measureResult, isLookingAhead)
                state.keepAround(measureResult, measuredItemProvider, isLookingAhead)
                measureResult
            }
        }

    val orientation = if (isVertical) Orientation.Vertical else Orientation.Horizontal
    val beyondBoundsModifier =
        if (userScrollEnabled) {
            Modifier.groupedLazyLayoutBeyondBoundsModifier(
                state =
                    remember(state, beyondBoundsItemCount) {
                        object : GroupedLazyLayoutBeyondBoundsState {
                            override val itemCount: Int
                                get() = state.layoutInfo.totalItemsCount

                            override val hasVisibleItems: Boolean
                                get() = state.layoutInfo.visibleItemsInfo.isNotEmpty()

                            override val firstPlacedIndex: Int
                                get() =
                                    maxOf(
                                        0,
                                        state.firstVisibleItemIndex - beyondBoundsItemCount,
                                    )

                            override val lastPlacedIndex: Int
                                get() =
                                    minOf(
                                        itemCount - 1,
                                        (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index
                                            ?: 0) + beyondBoundsItemCount,
                                    )

                            override fun itemsPerViewport(): Int {
                                if (!hasVisibleItems) return 0
                                val average = state.layoutInfo.visibleItemsAverageSize()
                                if (average == 0) return 1
                                return (state.layoutInfo.singleAxisViewportSize / average)
                                    .coerceAtLeast(1)
                            }
                        }
                    },
                beyondBoundsInfo = state.beyondBoundsInfo,
                reverseLayout = reverseLayout,
                orientation = orientation,
            )
        } else {
            Modifier
        }

    val bringIntoViewSpec =
        rememberGroupedLazyLayoutBringIntoViewSpec(reverseLayout, isVertical) {
            state.layoutInfoState.value.stickingItemsCombinedSize
        }
    LazyLayout(
        modifier =
            modifier
                .then(state.remeasurementModifier)
                .then(state.awaitLayoutModifier)
                .groupedLazyLayoutSemantics(
                    itemProviderLambda = itemProviderLambda,
                    state = semanticState,
                    orientation = orientation,
                    userScrollEnabled = userScrollEnabled,
                    reverseScrolling = reverseLayout,
                )
                .then(beyondBoundsModifier)
                .scrollableArea(
                    state = state,
                    orientation = orientation,
                    enabled = userScrollEnabled,
                    reverseScrolling = reverseLayout,
                    flingBehavior = flingBehavior,
                    interactionSource = state.internalInteractionSource,
                    overscrollEffect = overscrollEffect,
                    bringIntoViewSpec = bringIntoViewSpec,
                )
                .groupedLazyLayoutItemAnimator(state.itemAnimator),
        prefetchState = prefetchState,
        measurePolicy = measurePolicy,
        itemProvider = itemProviderLambda,
    )
}

private const val GroupedLazyNestedPrefetchItemCount = 2
