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
import androidx.compose.ui.unit.IntSize

/** Information about one item currently placed by a grouped lazy list. */
public interface GroupedLazyListItemInfo {
    /** The flat index of the item among real group items. */
    public val index: Int

    /** The supplied key or the default key derived from [index]. */
    public val key: Any

    /** The main-axis offset of the item in pixels. */
    public val offset: Int

    /** The measured main-axis size of the item content in pixels. */
    public val size: Int

    /** The content type supplied for the item. */
    public val contentType: Any?

    /** The index of the non-empty group containing this item. */
    public val groupIndex: Int

    /** Whether this item is a sticky header. */
    public val isStickyHeader: Boolean
}

/** The measured layout information of a grouped lazy list. */
public interface GroupedLazyListLayoutInfo {
    /** Items intersecting the viewport and pinned sticky headers, in ascending index order. */
    public val visibleItemsInfo: List<GroupedLazyListItemInfo>

    /** The start offset of the viewport in pixels. */
    public val viewportStartOffset: Int

    /** The end offset of the viewport in pixels. */
    public val viewportEndOffset: Int

    /** The total count of real items in the list. */
    public val totalItemsCount: Int

    /** The size of the layout including content padding. */
    public val viewportSize: IntSize

    /** The layout orientation. */
    public val orientation: Orientation

    /** Whether the direction of scrolling and layout is reversed. */
    public val reverseLayout: Boolean

    /** Content padding before the first item in the scrolling direction. */
    public val beforeContentPadding: Int

    /** Content padding after the last item in the scrolling direction. */
    public val afterContentPadding: Int

    /** The combined main-axis size of the currently pinned sticky headers. */
    public val stickingItemsCombinedSize: Int
}

internal val GroupedLazyListLayoutInfo.singleAxisViewportSize: Int
    get() = if (orientation == Orientation.Vertical) viewportSize.height else viewportSize.width

internal fun GroupedLazyListLayoutInfo.visibleItemsAverageSize(): Int {
    val visibleItems = visibleItemsInfo
    if (visibleItems.isEmpty()) return 0
    val firstOffset = visibleItems.first().offset
    val last = visibleItems.last()
    val span = last.offset + last.size - firstOffset
    return (span / visibleItems.size).coerceAtLeast(0)
}

internal fun GroupedLazyListLayoutInfo.calculateContentSize(): Int {
    val contentPadding = beforeContentPadding + afterContentPadding
    return if (totalItemsCount == 0) {
        contentPadding
    } else {
        visibleItemsAverageSize() * totalItemsCount + contentPadding
    }
}
