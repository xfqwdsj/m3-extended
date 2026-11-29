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

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.lazy.layout.LazyLayoutPrefetchState
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.fastForEach
import kotlinx.coroutines.CoroutineScope

internal class GroupedLazyListMeasureResult(
    val firstVisibleItem: GroupedLazyListMeasuredItem?,
    val firstVisibleItemScrollOffset: Int,
    val canScrollForward: Boolean,
    val consumedScroll: Float,
    private val measureResult: MeasureResult,
    val scrollBackAmount: Float,
    val remeasureNeeded: Boolean,
    val coroutineScope: CoroutineScope,
    val density: Density,
    val childConstraints: Constraints,
    override val stickingItemsCombinedSize: Int,
    val spacingAfter: (Int) -> Int = { 0 },
    val prefetchState: LazyLayoutPrefetchState?,
    override val visibleItemsInfo: List<GroupedLazyListMeasuredItem>,
    override val viewportStartOffset: Int,
    override val viewportEndOffset: Int,
    override val totalItemsCount: Int,
    override val reverseLayout: Boolean,
    override val orientation: Orientation,
    override val afterContentPadding: Int,
) : GroupedLazyListLayoutInfo, MeasureResult by measureResult {
    val canScrollBackward: Boolean
        get() = (firstVisibleItem?.index ?: 0) != 0 || firstVisibleItemScrollOffset != 0

    override val viewportSize: IntSize
        get() = IntSize(width, height)

    override val beforeContentPadding: Int
        get() = -viewportStartOffset

    fun copyWithScrollDeltaWithoutRemeasure(
        delta: Int,
        updateAnimations: Boolean,
    ): GroupedLazyListMeasureResult? {
        if (
            remeasureNeeded ||
                visibleItemsInfo.isEmpty() ||
                firstVisibleItem == null ||
                (firstVisibleItemScrollOffset - delta) !in
                    0 until firstVisibleItem.mainAxisSizeWithSpacings
        ) {
            return null
        }
        val first = visibleItemsInfo.first()
        val last = visibleItemsInfo.last()
        if (first.nonScrollableItem || last.nonScrollableItem || firstVisibleItem !== first)
            return null
        val canApply =
            if (delta < 0) {
                val deltaToFirstItemChange = first.offset + first.size - viewportStartOffset
                val deltaToLastItemChange =
                    last.offset + last.mainAxisSizeWithSpacings - viewportEndOffset
                minOf(deltaToFirstItemChange, deltaToLastItemChange) > -delta
            } else {
                val deltaToFirstItemChange = viewportStartOffset - first.offset
                val deltaToLastItemChange = viewportEndOffset - last.offset
                minOf(deltaToFirstItemChange, deltaToLastItemChange) > delta
            }
        return if (canApply) {
            visibleItemsInfo.fastForEach { it.applyScrollDelta(delta, updateAnimations) }
            GroupedLazyListMeasureResult(
                firstVisibleItem = firstVisibleItem,
                firstVisibleItemScrollOffset = firstVisibleItemScrollOffset - delta,
                canScrollForward = canScrollForward || delta > 0,
                consumedScroll = delta.toFloat(),
                measureResult = measureResult,
                scrollBackAmount = scrollBackAmount,
                remeasureNeeded = remeasureNeeded,
                coroutineScope = coroutineScope,
                density = density,
                childConstraints = childConstraints,
                visibleItemsInfo = visibleItemsInfo,
                viewportStartOffset = viewportStartOffset,
                viewportEndOffset = viewportEndOffset,
                totalItemsCount = totalItemsCount,
                reverseLayout = reverseLayout,
                orientation = orientation,
                afterContentPadding = afterContentPadding,
                stickingItemsCombinedSize = stickingItemsCombinedSize,
                spacingAfter = spacingAfter,
                prefetchState = prefetchState,
            )
        } else {
            null
        }
    }
}
