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

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

internal class GroupedLazyListScrollPosition(
    initialIndex: Int = 0,
    initialScrollOffset: Int = 0,
) {
    var index by mutableIntStateOf(initialIndex)

    var scrollOffset by mutableIntStateOf(initialScrollOffset)
        private set

    private var hadFirstNotEmptyLayout = false
    private var lastKnownFirstItemKey: Any? = null

    val nearestRangeState =
        GroupedLazyNearestRangeState(
            initialIndex,
            GroupedLazyNearestItemsSlidingWindowSize,
            GroupedLazyNearestItemsExtraItemCount,
        )

    fun updateFromMeasureResult(measureResult: GroupedLazyListMeasureResult) {
        lastKnownFirstItemKey = measureResult.firstVisibleItem?.key
        if (hadFirstNotEmptyLayout || measureResult.totalItemsCount > 0) {
            hadFirstNotEmptyLayout = true
            val scrollOffset = measureResult.firstVisibleItemScrollOffset
            require(scrollOffset >= 0) { "scrollOffset should be non-negative" }
            update(measureResult.firstVisibleItem?.index ?: 0, scrollOffset)
        }
    }

    fun updateScrollOffset(scrollOffset: Int) {
        require(scrollOffset >= 0) { "scrollOffset should be non-negative" }
        this.scrollOffset = scrollOffset
    }

    fun requestPositionAndForgetLastKnownKey(index: Int, scrollOffset: Int) {
        update(index, scrollOffset)
        lastKnownFirstItemKey = null
    }

    fun updateScrollPositionIfTheFirstItemWasMoved(
        itemProvider: GroupedLazyListItemProvider,
        index: Int,
    ): Int {
        val newIndex = itemProvider.findGroupedLazyLayoutIndexByKey(lastKnownFirstItemKey, index)
        if (index != newIndex) {
            this.index = newIndex
            nearestRangeState.update(index)
        }
        return newIndex
    }

    private fun update(index: Int, scrollOffset: Int) {
        require(index >= 0) { "Index should be non-negative ($index)" }
        this.index = index
        nearestRangeState.update(index)
        this.scrollOffset = scrollOffset
    }
}

internal const val GroupedLazyNearestItemsSlidingWindowSize = 30
internal const val GroupedLazyNearestItemsExtraItemCount = 100
