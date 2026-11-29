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

import androidx.collection.IntList
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.lazy.layout.LazyLayoutPrefetchState
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastRoundToInt
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope

/** Measures and positions the currently needed items of a grouped lazy list. */
internal fun measureGroupedLazyList(
    itemsCount: Int,
    measuredItemProvider: GroupedLazyListMeasuredItemProvider,
    content: GroupedLazyListContent,
    mainAxisAvailableSize: Int,
    beforeContentPadding: Int,
    afterContentPadding: Int,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    scrollToBeConsumed: Float,
    constraints: Constraints,
    isVertical: Boolean,
    reverseLayout: Boolean,
    density: Density,
    itemAnimator: GroupedLazyLayoutItemAnimator,
    beyondBoundsItemCount: Int,
    pinnedItems: IntList,
    stickyHeadersEnabled: Boolean,
    hasLookaheadOccurred: Boolean,
    isLookingAhead: Boolean,
    coroutineScope: CoroutineScope,
    graphicsContext: GraphicsContext,
    shouldRunItemAnimation: Boolean,
    layout: (Int, Int, Placeable.PlacementScope.() -> Unit) -> MeasureResult,
    prefetchState: LazyLayoutPrefetchState?,
): GroupedLazyListMeasureResult {
    require(beforeContentPadding >= 0) { "invalid beforeContentPadding" }
    require(afterContentPadding >= 0) { "invalid afterContentPadding" }

    if (itemsCount <= 0) {
        var layoutWidth = constraints.minWidth
        var layoutHeight = constraints.minHeight
        itemAnimator.onMeasured(
            consumedScroll = 0,
            layoutWidth = layoutWidth,
            layoutHeight = layoutHeight,
            positionedItems = mutableListOf(),
            keyIndexMap = measuredItemProvider.keyIndexMap,
            itemProvider = measuredItemProvider,
            isVertical = isVertical,
            laneCount = 1,
            isLookingAhead = isLookingAhead,
            hasLookaheadOccurred = hasLookaheadOccurred,
            layoutMinOffset = 0,
            layoutMaxOffset = 0,
            coroutineScope = coroutineScope,
            graphicsContext = graphicsContext,
            shouldRunItemAnimation = true,
        )
        if (!isLookingAhead) {
            val disappearingItemsSize = itemAnimator.minSizeToFitDisappearingItems
            if (disappearingItemsSize != IntSize.Zero) {
                layoutWidth = constraints.constrainWidth(disappearingItemsSize.width)
                layoutHeight = constraints.constrainHeight(disappearingItemsSize.height)
            }
        }
        return GroupedLazyListMeasureResult(
            firstVisibleItem = null,
            firstVisibleItemScrollOffset = 0,
            canScrollForward = false,
            consumedScroll = 0f,
            measureResult = layout(layoutWidth, layoutHeight) {},
            scrollBackAmount = 0f,
            visibleItemsInfo = emptyList(),
            viewportStartOffset = -beforeContentPadding,
            viewportEndOffset = mainAxisAvailableSize + afterContentPadding,
            totalItemsCount = 0,
            reverseLayout = reverseLayout,
            orientation = if (isVertical) Orientation.Vertical else Orientation.Horizontal,
            afterContentPadding = afterContentPadding,
            remeasureNeeded = false,
            coroutineScope = coroutineScope,
            density = density,
            childConstraints = measuredItemProvider.childConstraints,
            stickingItemsCombinedSize = 0,
            prefetchState = prefetchState,
        )
    }

    var currentFirstItemIndex = firstVisibleItemIndex
    var currentFirstItemScrollOffset = firstVisibleItemScrollOffset
    if (currentFirstItemIndex >= itemsCount) {
        currentFirstItemIndex = itemsCount - 1
        currentFirstItemScrollOffset = 0
    }

    var scrollDelta = scrollToBeConsumed.fastRoundToInt()
    currentFirstItemScrollOffset -= scrollDelta
    if (currentFirstItemIndex == 0 && currentFirstItemScrollOffset < 0) {
        scrollDelta += currentFirstItemScrollOffset
        currentFirstItemScrollOffset = 0
    }

    val visibleItems = ArrayDeque<GroupedLazyListMeasuredItem>()
    val minimumItemSpacing = content.minimumSpacing(density)
    val minOffset = -beforeContentPadding + if (minimumItemSpacing < 0) minimumItemSpacing else 0
    currentFirstItemScrollOffset += minOffset
    var maxCrossAxis = 0
    var remeasureNeeded = false

    while (currentFirstItemScrollOffset < 0 && currentFirstItemIndex > 0) {
        val previous = currentFirstItemIndex - 1
        val measuredItem = measuredItemProvider.getAndMeasure(previous)
        visibleItems.addFirst(measuredItem)
        maxCrossAxis = maxOf(maxCrossAxis, measuredItem.crossAxisSize)
        currentFirstItemScrollOffset += measuredItem.mainAxisSizeWithSpacings
        currentFirstItemIndex = previous
    }

    if (currentFirstItemScrollOffset < minOffset) {
        val notConsumedScrollDelta = minOffset - currentFirstItemScrollOffset
        currentFirstItemScrollOffset = minOffset
        scrollDelta -= notConsumedScrollDelta
    }

    currentFirstItemScrollOffset -= minOffset

    var index = currentFirstItemIndex
    val maxMainAxis = (mainAxisAvailableSize + afterContentPadding).coerceAtLeast(0)
    var currentMainAxisOffset = -currentFirstItemScrollOffset
    var indexInVisibleItems = 0
    while (indexInVisibleItems < visibleItems.size) {
        if (currentMainAxisOffset >= maxMainAxis) {
            visibleItems.removeAt(indexInVisibleItems)
            remeasureNeeded = true
        } else {
            index++
            currentMainAxisOffset += visibleItems[indexInVisibleItems].mainAxisSizeWithSpacings
            indexInVisibleItems++
        }
    }

    while (
        index < itemsCount &&
            (currentMainAxisOffset < maxMainAxis ||
                currentMainAxisOffset <= 0 ||
                visibleItems.isEmpty())
    ) {
        val measuredItem = measuredItemProvider.getAndMeasure(index)
        currentMainAxisOffset += measuredItem.mainAxisSizeWithSpacings
        if (currentMainAxisOffset <= minOffset && index != itemsCount - 1) {
            currentFirstItemIndex = index + 1
            currentFirstItemScrollOffset -= measuredItem.mainAxisSizeWithSpacings
            remeasureNeeded = true
        } else {
            maxCrossAxis = maxOf(maxCrossAxis, measuredItem.crossAxisSize)
            visibleItems.addLast(measuredItem)
        }
        index++
    }

    val preScrollBackScrollDelta = scrollDelta
    if (currentMainAxisOffset < mainAxisAvailableSize) {
        val toScrollBack = mainAxisAvailableSize - currentMainAxisOffset
        currentFirstItemScrollOffset -= toScrollBack
        currentMainAxisOffset += toScrollBack
        while (currentFirstItemScrollOffset < beforeContentPadding && currentFirstItemIndex > 0) {
            val previousIndex = currentFirstItemIndex - 1
            val measuredItem = measuredItemProvider.getAndMeasure(previousIndex)
            visibleItems.addFirst(measuredItem)
            maxCrossAxis = maxOf(maxCrossAxis, measuredItem.crossAxisSize)
            currentFirstItemScrollOffset += measuredItem.mainAxisSizeWithSpacings
            currentFirstItemIndex = previousIndex
        }
        scrollDelta += toScrollBack
        if (currentFirstItemScrollOffset < 0) {
            scrollDelta += currentFirstItemScrollOffset
            currentMainAxisOffset += currentFirstItemScrollOffset
            currentFirstItemScrollOffset = 0
        }
    }

    val consumedScroll =
        if (
            scrollToBeConsumed.fastRoundToInt().sign == scrollDelta.sign &&
                abs(scrollToBeConsumed.fastRoundToInt()) >= abs(scrollDelta)
        ) {
            scrollDelta.toFloat()
        } else {
            scrollToBeConsumed
        }
    val unconsumedScroll = scrollToBeConsumed - consumedScroll
    val scrollBackAmount =
        if (isLookingAhead && scrollDelta > preScrollBackScrollDelta && unconsumedScroll <= 0) {
            scrollDelta - preScrollBackScrollDelta + unconsumedScroll
        } else {
            0f
        }

    require(currentFirstItemScrollOffset >= 0) { "negative currentFirstItemScrollOffset" }
    val visibleItemsScrollOffset = -currentFirstItemScrollOffset
    var firstItem = visibleItems.first()

    if (beforeContentPadding > 0 || minimumItemSpacing < 0) {
        for (i in visibleItems.indices) {
            val size = visibleItems[i].mainAxisSizeWithSpacings
            if (
                currentFirstItemScrollOffset != 0 &&
                    size <= currentFirstItemScrollOffset &&
                    i != visibleItems.lastIndex
            ) {
                currentFirstItemScrollOffset -= size
                firstItem = visibleItems[i + 1]
            } else {
                break
            }
        }
    }

    val extraItemsBefore =
        createItemsBeforeList(
            currentFirstItemIndex = currentFirstItemIndex,
            measuredItemProvider = measuredItemProvider,
            beyondBoundsItemCount = beyondBoundsItemCount,
            pinnedItems = pinnedItems,
        )
    extraItemsBefore.fastForEach { maxCrossAxis = maxOf(maxCrossAxis, it.crossAxisSize) }

    val extraItemsAfter =
        createItemsAfterList(
            visibleItems = visibleItems,
            measuredItemProvider = measuredItemProvider,
            itemsCount = itemsCount,
            beyondBoundsItemCount = beyondBoundsItemCount,
            pinnedItems = pinnedItems,
        )
    extraItemsAfter.fastForEach { maxCrossAxis = maxOf(maxCrossAxis, it.crossAxisSize) }

    val noExtraItems =
        firstItem == visibleItems.first() && extraItemsBefore.isEmpty() && extraItemsAfter.isEmpty()

    var layoutWidth =
        constraints.constrainWidth(if (isVertical) maxCrossAxis else currentMainAxisOffset)
    var layoutHeight =
        constraints.constrainHeight(if (isVertical) currentMainAxisOffset else maxCrossAxis)

    val positionedItems =
        calculateGroupedItemsOffsets(
            items = visibleItems,
            extraItemsBefore = extraItemsBefore,
            extraItemsAfter = extraItemsAfter,
            layoutWidth = layoutWidth,
            layoutHeight = layoutHeight,
            finalMainAxisOffset = currentMainAxisOffset,
            mainAxisAvailableSize = mainAxisAvailableSize,
            itemsScrollOffset = visibleItemsScrollOffset,
            isVertical = isVertical,
            reverseLayout = reverseLayout,
            density = density,
            content = content,
        )

    val firstVisibleIndex =
        if (noExtraItems) positionedItems.firstOrNull()?.index ?: 0
        else visibleItems.firstOrNull()?.index ?: 0
    val lastVisibleIndex =
        if (noExtraItems) positionedItems.lastOrNull()?.index ?: 0
        else visibleItems.lastOrNull()?.index ?: 0

    itemAnimator.onMeasured(
        consumedScroll = consumedScroll.toInt(),
        layoutWidth = layoutWidth,
        layoutHeight = layoutHeight,
        positionedItems = positionedItems,
        keyIndexMap = measuredItemProvider.keyIndexMap,
        itemProvider = measuredItemProvider,
        isVertical = isVertical,
        laneCount = 1,
        isLookingAhead = isLookingAhead,
        hasLookaheadOccurred = hasLookaheadOccurred,
        coroutineScope = coroutineScope,
        layoutMinOffset = currentFirstItemScrollOffset,
        layoutMaxOffset = currentMainAxisOffset,
        graphicsContext = graphicsContext,
        shouldRunItemAnimation = shouldRunItemAnimation,
    )

    if (!isLookingAhead) {
        val disappearingItemsSize = itemAnimator.minSizeToFitDisappearingItems
        if (disappearingItemsSize != IntSize.Zero) {
            val oldMainAxisSize = if (isVertical) layoutHeight else layoutWidth
            layoutWidth =
                constraints.constrainWidth(maxOf(layoutWidth, disappearingItemsSize.width))
            layoutHeight =
                constraints.constrainHeight(maxOf(layoutHeight, disappearingItemsSize.height))
            val newMainAxisSize = if (isVertical) layoutHeight else layoutWidth
            if (newMainAxisSize != oldMainAxisSize) {
                positionedItems.fastForEach { it.updateMainAxisLayoutSize(newMainAxisSize) }
            }
        }
    }

    val stickingItems =
        if (!stickyHeadersEnabled) emptyList()
        else
            applyGroupedStickyItems(
                firstVisibleItemIndex = visibleItems.firstOrNull()?.index ?: 0,
                lastVisibleItemIndex = visibleItems.lastOrNull()?.index ?: 0,
                positionedItems = positionedItems,
                stickyItems = measuredItemProvider.headerIndexes,
                beforeContentPadding = beforeContentPadding,
                layoutWidth = layoutWidth,
                layoutHeight = layoutHeight,
                isVertical = isVertical,
                content = content,
                getAndMeasure = measuredItemProvider::getAndMeasure,
            )
    val stickingItemsCombinedSize = stickingItems.sumOf { it.size }

    val finalVisibleItems =
        updatedGroupedVisibleItems(
            firstVisibleIndex = firstVisibleIndex,
            lastVisibleIndex = lastVisibleIndex,
            positionedItems = positionedItems,
            stickingItems = stickingItems,
            viewportStartOffset = -beforeContentPadding,
            viewportEndOffset = maxMainAxis,
        )

    val result =
        GroupedLazyListMeasureResult(
            firstVisibleItem = firstItem,
            firstVisibleItemScrollOffset = currentFirstItemScrollOffset,
            canScrollForward = index < itemsCount || currentMainAxisOffset > mainAxisAvailableSize,
            consumedScroll = consumedScroll,
            measureResult =
                layout(layoutWidth, layoutHeight) {
                    withMotionFrameOfReferencePlacement {
                        positionedItems.fastForEach { it.place(this, isLookingAhead) }
                        stickingItems.fastForEach { it.place(this, isLookingAhead) }
                    }
                },
            scrollBackAmount = scrollBackAmount,
            visibleItemsInfo = finalVisibleItems,
            viewportStartOffset = -beforeContentPadding,
            viewportEndOffset = mainAxisAvailableSize + afterContentPadding,
            totalItemsCount = itemsCount,
            reverseLayout = reverseLayout,
            orientation = if (isVertical) Orientation.Vertical else Orientation.Horizontal,
            afterContentPadding = afterContentPadding,
            remeasureNeeded = remeasureNeeded,
            coroutineScope = coroutineScope,
            density = density,
            childConstraints = measuredItemProvider.childConstraints,
            stickingItemsCombinedSize = stickingItemsCombinedSize,
            spacingAfter = { content.spacingAfter(it, density) },
            prefetchState = prefetchState,
        )
    return result
}

private fun createItemsAfterList(
    visibleItems: ArrayDeque<GroupedLazyListMeasuredItem>,
    measuredItemProvider: GroupedLazyListMeasuredItemProvider,
    itemsCount: Int,
    beyondBoundsItemCount: Int,
    pinnedItems: IntList,
): List<GroupedLazyListMeasuredItem> {
    if (visibleItems.isEmpty()) return emptyList()
    var end = minOf(visibleItems.last().index + beyondBoundsItemCount, itemsCount - 1)
    val list = mutableListOf<GroupedLazyListMeasuredItem>()
    for (i in visibleItems.last().index + 1..end) {
        list.add(measuredItemProvider.getAndMeasure(i))
    }
    pinnedItems.forEach { index ->
        if (index in (end + 1)..<itemsCount) {
            list.add(measuredItemProvider.getAndMeasure(index))
            end = maxOf(end, index)
        }
    }
    return list
}

private fun createItemsBeforeList(
    currentFirstItemIndex: Int,
    measuredItemProvider: GroupedLazyListMeasuredItemProvider,
    beyondBoundsItemCount: Int,
    pinnedItems: IntList,
): List<GroupedLazyListMeasuredItem> {
    val start = maxOf(0, currentFirstItemIndex - beyondBoundsItemCount)
    val list = mutableListOf<GroupedLazyListMeasuredItem>()
    for (i in currentFirstItemIndex - 1 downTo start) {
        list.add(measuredItemProvider.getAndMeasure(i))
    }
    pinnedItems.forEachReversed { index ->
        if (index < start) list.add(measuredItemProvider.getAndMeasure(index))
    }
    return list
}

private fun updatedGroupedVisibleItems(
    firstVisibleIndex: Int,
    lastVisibleIndex: Int,
    positionedItems: List<GroupedLazyListMeasuredItem>,
    stickingItems: List<GroupedLazyListMeasuredItem>,
    viewportStartOffset: Int,
    viewportEndOffset: Int,
): List<GroupedLazyListMeasuredItem> {
    if (positionedItems.isEmpty()) return emptyList()
    val finalVisibleItems = stickingItems.toMutableList()
    positionedItems.fastForEach {
        // Grouped spacing is outside item bounds, so a spacing-only viewport has no visible item.
        if (
            it.index in firstVisibleIndex..lastVisibleIndex &&
                !it.nonScrollableItem &&
                (it.size == 0 ||
                    (it.offset + it.size > viewportStartOffset && it.offset < viewportEndOffset))
        ) {
            finalVisibleItems.add(it)
        }
    }
    finalVisibleItems.sortWith(GroupedLazyMeasuredItemIndexComparator)
    return finalVisibleItems
}

private val GroupedLazyMeasuredItemIndexComparator =
    Comparator<GroupedLazyListMeasuredItem> { first, second ->
        first.index.compareTo(second.index)
    }

private fun calculateGroupedItemsOffsets(
    items: List<GroupedLazyListMeasuredItem>,
    extraItemsBefore: List<GroupedLazyListMeasuredItem>,
    extraItemsAfter: List<GroupedLazyListMeasuredItem>,
    layoutWidth: Int,
    layoutHeight: Int,
    finalMainAxisOffset: Int,
    mainAxisAvailableSize: Int,
    itemsScrollOffset: Int,
    isVertical: Boolean,
    reverseLayout: Boolean,
    density: Density,
    content: GroupedLazyListContent,
): MutableList<GroupedLazyListMeasuredItem> {
    val mainAxisLayoutSize = if (isVertical) layoutHeight else layoutWidth
    val hasSpareSpace = finalMainAxisOffset < minOf(mainAxisLayoutSize, mainAxisAvailableSize)
    require(!hasSpareSpace || itemsScrollOffset == 0) { "non-zero itemsScrollOffset" }
    val positionedItems =
        ArrayList<GroupedLazyListMeasuredItem>(
            items.size + extraItemsBefore.size + extraItemsAfter.size,
        )

    if (hasSpareSpace) {
        require(extraItemsBefore.isEmpty() && extraItemsAfter.isEmpty()) { "no extra items" }
        positionWithGroupArrangements(
            items = items,
            layoutWidth = layoutWidth,
            layoutHeight = layoutHeight,
            mainAxisLayoutSize = mainAxisLayoutSize,
            reverseLayout = reverseLayout,
            density = density,
            content = content,
            positionedItems = positionedItems,
        )
    } else {
        var currentMainAxis = itemsScrollOffset
        extraItemsBefore.fastForEach {
            currentMainAxis -= it.mainAxisSizeWithSpacings
            it.position(currentMainAxis, layoutWidth, layoutHeight)
            positionedItems.add(it)
        }
        currentMainAxis = itemsScrollOffset
        items.fastForEach {
            it.position(currentMainAxis, layoutWidth, layoutHeight)
            positionedItems.add(it)
            currentMainAxis += it.mainAxisSizeWithSpacings
        }
        extraItemsAfter.fastForEach {
            it.position(currentMainAxis, layoutWidth, layoutHeight)
            positionedItems.add(it)
            currentMainAxis += it.mainAxisSizeWithSpacings
        }
    }
    return positionedItems
}

private fun positionWithGroupArrangements(
    items: List<GroupedLazyListMeasuredItem>,
    layoutWidth: Int,
    layoutHeight: Int,
    mainAxisLayoutSize: Int,
    reverseLayout: Boolean,
    density: Density,
    content: GroupedLazyListContent,
    positionedItems: MutableList<GroupedLazyListMeasuredItem>,
) {
    val itemsByGroup = items.groupBy { it.groupIndex }
    val groupIndices = itemsByGroup.keys.sorted().let { if (reverseLayout) it.asReversed() else it }
    val groupContentSizes = IntArray(groupIndices.size)
    groupIndices.forEachIndexed { position, groupIndex ->
        val groupItems = itemsByGroup.getValue(groupIndex)
        groupContentSizes[position] =
            groupItems.indices.sumOf { index ->
                val item = groupItems[index]
                val spacing =
                    if (index != groupItems.lastIndex) {
                        content.spacingAfter(item.index, density)
                    } else {
                        0
                    }
                item.size + spacing
            }
    }
    val groupArrangementSpacing = with(density) { content.groupArrangement.spacing.roundToPx() }
    val groupGapBefore =
        IntArray(groupIndices.size) { position ->
            if (position == 0) {
                0
            } else {
                groupBoundarySpacing(
                    content,
                    minOf(groupIndices[position - 1], groupIndices[position]),
                    maxOf(groupIndices[position - 1], groupIndices[position]),
                    density,
                )
            }
        }
    // Fold boundary overrides into slots so arbitrary arrangements keep their alignment while the
    // arrangement's own spacing produces the resolved gap between groups.
    val groupSlotSizes =
        IntArray(groupIndices.size) { position ->
            val size = groupContentSizes[position]
            if (position == groupIndices.lastIndex) size
            else size + groupGapBefore[position + 1] - groupArrangementSpacing
        }
    val groupOffsets = IntArray(groupIndices.size)
    when (val arrangement = content.groupArrangement) {
        is GroupedLazyGroupArrangement.Vertical ->
            with(arrangement.arrangement) {
                density.arrange(mainAxisLayoutSize, groupSlotSizes, groupOffsets)
            }
        is GroupedLazyGroupArrangement.Horizontal ->
            with(arrangement.arrangement) {
                density.arrange(
                    mainAxisLayoutSize,
                    groupSlotSizes,
                    LayoutDirection.Ltr,
                    groupOffsets,
                )
            }
    }
    groupIndices.forEachIndexed { groupPosition, groupIndex ->
        val naturalOrder = itemsByGroup.getValue(groupIndex)
        val groupItems = if (reverseLayout) naturalOrder.asReversed() else naturalOrder
        val itemArrangement = content.groupArrangementFor(groupIndex)
        val itemArrangementSpacing = with(density) { itemArrangement.spacing.roundToPx() }
        // Item layout uses the same slot adjustment to avoid applying a resolved gap twice.
        val itemSlotSizes =
            IntArray(groupItems.size) { index ->
                val item = groupItems[index]
                if (index == groupItems.lastIndex) item.size
                else {
                    val boundary = minOf(item.index, groupItems[index + 1].index)
                    item.size + content.spacingAfter(boundary, density) - itemArrangementSpacing
                }
            }
        val itemOffsets = IntArray(groupItems.size)
        when (itemArrangement) {
            is GroupedLazyItemArrangement.Vertical ->
                with(itemArrangement.arrangement) {
                    density.arrange(
                        groupContentSizes[groupPosition],
                        itemSlotSizes,
                        itemOffsets,
                    )
                }
            is GroupedLazyItemArrangement.Horizontal ->
                with(itemArrangement.arrangement) {
                    density.arrange(
                        groupContentSizes[groupPosition],
                        itemSlotSizes,
                        LayoutDirection.Ltr,
                        itemOffsets,
                    )
                }
        }
        groupItems.forEachIndexed { index, item ->
            val logicalOffset = groupOffsets[groupPosition] + itemOffsets[index]
            val offset =
                if (reverseLayout) mainAxisLayoutSize - logicalOffset - item.size else logicalOffset
            item.position(offset, layoutWidth, layoutHeight)
            positionedItems.add(item)
        }
    }
    if (reverseLayout) positionedItems.reverse()
}

private fun applyGroupedStickyItems(
    firstVisibleItemIndex: Int,
    lastVisibleItemIndex: Int,
    positionedItems: MutableList<GroupedLazyListMeasuredItem>,
    stickyItems: IntList,
    beforeContentPadding: Int,
    layoutWidth: Int,
    layoutHeight: Int,
    isVertical: Boolean,
    content: GroupedLazyListContent,
    getAndMeasure: (Int) -> GroupedLazyListMeasuredItem,
): List<GroupedLazyListMeasuredItem> {
    if (
        lastVisibleItemIndex - firstVisibleItemIndex < 0 ||
            positionedItems.isEmpty() ||
            stickyItems.isEmpty()
    ) {
        return emptyList()
    }
    var currentHeader = -1
    stickyItems.forEach { index ->
        if (index <= firstVisibleItemIndex) currentHeader = index
    }
    if (currentHeader == -1) return emptyList()
    val groupIndex = content.groupIndexForItem(currentHeader)
    if (firstVisibleItemIndex > content.lastIndexInGroup(groupIndex)) return emptyList()

    val existingIndex = positionedItems.indexOfFirst { it.index == currentHeader }
    val item =
        if (existingIndex >= 0) positionedItems.removeAt(existingIndex)
        else getAndMeasure(currentHeader)
    val originalOffset = if (existingIndex >= 0) item.mainAxisOffset(isVertical) else Int.MIN_VALUE
    var offset = maxOf(-beforeContentPadding, originalOffset)
    val nextGroupFirst = positionedItems.firstOrNull {
        it.index > currentHeader &&
            (it.groupIndex > groupIndex || it.isStickyHeader) &&
            !it.nonScrollableItem
    }
    if (nextGroupFirst != null) {
        offset = minOf(offset, nextGroupFirst.mainAxisOffset(isVertical) - item.size)
    }
    item.makeNonScrollable()
    item.position(offset, layoutWidth, layoutHeight)
    return listOf(item)
}

private fun GroupedLazyListMeasuredItem.mainAxisOffset(isVertical: Boolean): Int =
    getOffset(0).let { if (isVertical) it.y else it.x }

private fun groupBoundarySpacing(
    content: GroupedLazyListContent,
    previousGroupIndex: Int,
    nextGroupIndex: Int,
    density: Density,
): Int {
    val previousLast = content.lastIndexInGroup(previousGroupIndex)
    val nextFirst = content.firstIndexInGroup(nextGroupIndex)
    if (previousLast < 0 || nextFirst < 0) return 0
    return content.spacingAfter(previousLast, density)
}
