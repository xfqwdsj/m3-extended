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
import androidx.collection.mutableIntObjectMapOf
import androidx.compose.foundation.lazy.layout.LazyLayoutKeyIndexMap
import androidx.compose.foundation.lazy.layout.LazyLayoutMeasureScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection

internal class GroupedLazyListMeasuredItemProvider(
    constraints: Constraints,
    private val isVertical: Boolean,
    private val itemProvider: GroupedLazyListItemProvider,
    private val measureScope: LazyLayoutMeasureScope,
    private val horizontalAlignment: Alignment.Horizontal?,
    private val verticalAlignment: Alignment.Vertical?,
    private val layoutDirection: LayoutDirection,
    private val reverseLayout: Boolean,
    private val beforeContentPadding: Int,
    private val afterContentPadding: Int,
    private val visualOffset: IntOffset,
    private val animator: GroupedLazyLayoutItemAnimator,
) {
    val childConstraints =
        Constraints(
            maxWidth = if (isVertical) constraints.maxWidth else Constraints.Infinity,
            maxHeight = if (!isVertical) constraints.maxHeight else Constraints.Infinity,
        )

    private val placeablesCache = mutableIntObjectMapOf<List<Placeable>>()

    fun getAndMeasure(
        index: Int,
        constraints: Constraints = childConstraints,
    ): GroupedLazyListMeasuredItem {
        val key = itemProvider.getKey(index)
        val contentType = itemProvider.getContentType(index)
        val placeables = getPlaceables(index, constraints)
        return GroupedLazyListMeasuredItem(
            index = index,
            placeables = placeables,
            isVertical = isVertical,
            horizontalAlignment = horizontalAlignment,
            verticalAlignment = verticalAlignment,
            layoutDirection = layoutDirection,
            reverseLayout = reverseLayout,
            beforeContentPadding = beforeContentPadding,
            afterContentPadding = afterContentPadding,
            spacingAfter = itemProvider.content.spacingAfter(index, measureScope),
            visualOffset = visualOffset,
            key = key,
            contentType = contentType,
            groupIndex = itemProvider.content.groupIndexForItem(index),
            isStickyHeader = itemProvider.content.isStickyHeader(index),
            animator = animator,
            constraints = constraints,
        )
    }

    private fun getPlaceables(index: Int, constraints: Constraints): List<Placeable> {
        val cachedPlaceable = placeablesCache[index]
        return if (cachedPlaceable != null) {
            cachedPlaceable
        } else {
            val measurables = measureScope.compose(index)
            List(measurables.size) { i -> measurables[i].measure(constraints) }
                .also { placeablesCache[index] = it }
        }
    }

    fun keepAround(index: Int) {
        if (index in 0 until itemProvider.itemCount) {
            measureScope.compose(index)
        }
    }

    val keyIndexMap: LazyLayoutKeyIndexMap
        get() = itemProvider.keyIndexMap

    val headerIndexes: IntList
        get() = itemProvider.headerIndexes
}
