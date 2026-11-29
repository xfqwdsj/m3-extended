/*
 * Copyright 2023 The Android Open Source Project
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
import androidx.collection.emptyIntList
import androidx.collection.mutableIntListOf
import androidx.compose.foundation.lazy.layout.LazyLayoutPinnedItemList
import androidx.compose.ui.util.fastForEach
import kotlin.math.min

internal interface GroupedLazyLayoutBeyondBoundsState {
    val itemCount: Int
    val hasVisibleItems: Boolean
    val firstPlacedIndex: Int
    val lastPlacedIndex: Int

    fun itemsPerViewport(): Int
}

internal fun GroupedLazyListItemProvider.calculateGroupedLazyLayoutPinnedIndices(
    pinnedItemList: LazyLayoutPinnedItemList,
    beyondBoundsInfo: GroupedLazyLayoutBeyondBoundsInfo,
): IntList {
    val pinnedItemsSnapshot = pinnedItemList.toList()
    if (!beyondBoundsInfo.hasIntervals() && pinnedItemsSnapshot.isEmpty()) return emptyIntList()
    val pinnedItems = mutableIntListOf()
    val beyondBoundsStart: Int
    val beyondBoundsEnd: Int
    if (beyondBoundsInfo.hasIntervals()) {
        beyondBoundsStart = beyondBoundsInfo.start
        beyondBoundsEnd = min(beyondBoundsInfo.end, itemCount - 1)
    } else {
        beyondBoundsStart = 1
        beyondBoundsEnd = 0
    }
    pinnedItemsSnapshot.fastForEach { pinned ->
        val index = findGroupedLazyLayoutIndexByKey(pinned.key, pinned.index)
        if (index in beyondBoundsStart..beyondBoundsEnd) return@fastForEach
        if (index !in 0 until itemCount) return@fastForEach
        pinnedItems.add(index)
    }
    for (index in beyondBoundsStart..beyondBoundsEnd) pinnedItems.add(index)
    pinnedItems.sort()
    return pinnedItems
}
