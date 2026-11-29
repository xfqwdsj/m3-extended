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

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.CollectionInfo

@Composable
internal fun rememberGroupedLazyListSemanticState(
    state: GroupedLazyListState,
    isVertical: Boolean,
): GroupedLazyLayoutSemanticState =
    remember(state, isVertical) {
        GroupedLazyLayoutSemanticState(state = state, isVertical = isVertical)
    }

private fun GroupedLazyLayoutSemanticState(
    state: GroupedLazyListState,
    isVertical: Boolean,
): GroupedLazyLayoutSemanticState =
    object : GroupedLazyLayoutSemanticState {
        private val totalItemsCount by derivedStateOf { state.layoutInfo.totalItemsCount }

        override val scrollOffset: Float
            get() =
                estimatedGroupedLazyScrollOffset(
                    state.firstVisibleItemIndex,
                    state.firstVisibleItemScrollOffset,
                )

        override val maxScrollOffset: Float
            get() =
                estimatedGroupedLazyMaxScrollOffset(
                    state.firstVisibleItemIndex,
                    state.firstVisibleItemScrollOffset,
                    state.canScrollForward,
                )

        override suspend fun scrollToItem(index: Int) {
            state.scrollToItem(index)
        }

        override fun collectionInfo(): CollectionInfo =
            if (isVertical) {
                CollectionInfo(rowCount = totalItemsCount, columnCount = 1)
            } else {
                CollectionInfo(rowCount = 1, columnCount = totalItemsCount)
            }

        override val viewport: Int
            get() =
                if (state.layoutInfo.orientation == Orientation.Vertical) {
                    state.layoutInfo.viewportSize.height
                } else {
                    state.layoutInfo.viewportSize.width
                }

        override val contentPadding: Int
            get() = state.layoutInfo.beforeContentPadding + state.layoutInfo.afterContentPadding
    }

private fun estimatedGroupedLazyScrollOffset(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
): Float = (firstVisibleItemScrollOffset + firstVisibleItemIndex * 500).toFloat()

private fun estimatedGroupedLazyMaxScrollOffset(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    canScrollForward: Boolean,
): Float =
    estimatedGroupedLazyScrollOffset(firstVisibleItemIndex, firstVisibleItemScrollOffset) +
        if (canScrollForward) 100 else 0
