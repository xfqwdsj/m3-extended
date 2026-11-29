/*
 * Copyright 2025 The Android Open Source Project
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
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.layout.LazyLayoutPrefetchState.PrefetchHandle
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.unit.Density
import kotlin.math.absoluteValue

internal fun groupedDefaultCacheWindow(
    itemSize: () -> Int,
    dynamic: Boolean,
): LazyLayoutCacheWindow =
    if (!dynamic) LazyLayoutCacheWindow(0.1f, 0f, false)
    else
        object : LazyLayoutCacheWindow {
            override val isNonScrollCachingEnabled: Boolean = false

            override fun Density.calculateAheadWindow(viewport: Int): Int {
                val average = Snapshot.withoutReadObservation { itemSize() }
                if (average == 0) return 0
                return average.coerceIn(viewport / 10, viewport / 2)
            }
        }

internal class GroupedLazyListCacheWindowScope : CacheWindowScope {
    lateinit var layoutInfo: GroupedLazyListMeasureResult

    override val totalItemsCount: Int
        get() = layoutInfo.totalItemsCount

    override val hasVisibleItems: Boolean
        get() = layoutInfo.visibleItemsInfo.isNotEmpty()

    override val firstVisibleItemIndex: Int
        get() = layoutInfo.visibleItemsInfo.first().index

    override val lastVisibleItemIndex: Int
        get() = layoutInfo.visibleItemsInfo.last().index

    override val mainAxisViewportSize: Int
        get() = layoutInfo.singleAxisViewportSize

    override val density: Density
        get() = layoutInfo.density

    override val visibleItemsCount: Int
        get() = layoutInfo.visibleItemsInfo.size

    override fun updatePerLaneMainAxisExtraStartSpace(perLaneMainAxisExtraStartSpace: IntArray) {
        val firstVisibleItem = layoutInfo.visibleItemsInfo.first()
        // how much of the first item is peeking out of view at the start of the layout.
        val firstItemOverflowOffset =
            (firstVisibleItem.offset + layoutInfo.beforeContentPadding).coerceAtMost(0)
        // extra space is always positive in this context
        perLaneMainAxisExtraStartSpace[0] = firstItemOverflowOffset.absoluteValue
    }

    override fun updatePerLaneMainAxisExtraEndSpace(perLaneMainAxisExtraEndSpace: IntArray) {
        val lastVisibleItem = layoutInfo.visibleItemsInfo.last()
        // how much of the last item is peeking out of view at the end of the layout
        val lastItemOverflowOffset =
            lastVisibleItem.offset + lastVisibleItem.mainAxisSizeWithSpacings

        // extra space is always positive in this context
        perLaneMainAxisExtraEndSpace[0] =
            (lastItemOverflowOffset - layoutInfo.viewportEndOffset).absoluteValue
    }

    override fun updatePerLaneFirstVisibleItemIndex(perLaneFirstVisibleItemIndex: IntArray) {
        perLaneFirstVisibleItemIndex[0] = firstVisibleItemIndex
    }

    override fun updatePerLaneLastVisibleItemIndexes(perLaneLastVisibleItemIndexes: IntArray) {
        perLaneLastVisibleItemIndexes[0] = lastVisibleItemIndex
    }

    override fun schedulePrefetch(
        lane: Int,
        itemIndex: Int,
        onItemPrefetched: (itemSize: Int) -> Unit,
    ): List<PrefetchHandle> {
        val layoutInfo = this.layoutInfo
        val handle =
            layoutInfo.prefetchState?.schedulePrecompositionAndPremeasure(
                itemIndex,
                layoutInfo.childConstraints,
            ) {
                var size = 0
                repeat(placeablesCount) {
                    val placeableSize = getSize(it)
                    size +=
                        if (layoutInfo.orientation == Orientation.Vertical) placeableSize.height
                        else placeableSize.width
                }
                onItemPrefetched((size + layoutInfo.spacingAfter(itemIndex)).coerceAtLeast(0))
            }
        return listOfNotNull(handle)
    }

    override fun getVisibleItemSize(indexInVisibleItems: Int): Int =
        layoutInfo.visibleItemsInfo[indexInVisibleItems].mainAxisSizeWithSpacings

    override fun getVisibleItemIndex(indexInVisibleItems: Int): Int =
        layoutInfo.visibleItemsInfo[indexInVisibleItems].index

    override fun lastItemIndexInLine(currentItemIndex: Int): Int = currentItemIndex

    override fun getVisibleItemKey(indexInVisibleItems: Int): Any {
        return layoutInfo.visibleItemsInfo[indexInVisibleItems].key
    }

    override fun getVisibleItemLane(indexInVisibleItems: Int): Int = 0

    override fun getLastItemIndex(): Int {
        if (totalItemsCount == 0) return InvalidIndex
        return totalItemsCount - 1
    }
}
