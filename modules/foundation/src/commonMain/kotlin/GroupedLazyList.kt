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

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyScopeMarker
import androidx.compose.foundation.lazy.layout.getDefaultLazyLayoutKey
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A vertically scrolling list that composes items on demand in groups. Item measurements describe
 * the content itself. Spacing advances the layout between items and groups.
 *
 * @param modifier the modifier to apply to this layout.
 * @param state the state object used to control or observe the list.
 * @param contentPadding padding around the whole content.
 * @param reverseLayout whether scrolling and layout are reversed.
 * @param groupArrangement the arrangement and default spacing between groups.
 * @param horizontalAlignment the horizontal alignment of items in the layout.
 * @param itemArrangement the arrangement and default spacing between content items in a group.
 * @param itemSpacing resolves spacing between consecutive items within a group by their keys.
 *   Return `null` to use the group's arrangement spacing.
 * @param groupSpacing resolves spacing between non-empty groups by the last and first item keys.
 *   Return `null` to use [groupArrangement]'s spacing.
 * @param flingBehavior controls scrolling after the user releases a drag.
 * @param userScrollEnabled enables user gestures and accessibility scroll actions.
 * @param overscrollEffect renders overscroll when supplied.
 * @param content registers the groups and their items.
 */
@Composable
public fun GroupedLazyColumn(
    modifier: Modifier = Modifier,
    state: GroupedLazyListState = rememberGroupedLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    reverseLayout: Boolean = false,
    groupArrangement: Arrangement.Vertical =
        if (reverseLayout) Arrangement.Bottom else Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    itemArrangement: Arrangement.Vertical = Arrangement.spacedBy(0.dp),
    itemSpacing: ((previousKey: Any, nextKey: Any) -> Dp?)? = null,
    groupSpacing: ((previousGroupLastKey: Any, nextGroupFirstKey: Any) -> Dp?)? = null,
    flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior(),
    userScrollEnabled: Boolean = true,
    overscrollEffect: OverscrollEffect? = rememberOverscrollEffect(),
    content: GroupedLazyListScope.() -> Unit,
) {
    GroupedLazyListLayout(
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        reverseLayout = reverseLayout,
        isVertical = true,
        horizontalAlignment = horizontalAlignment,
        verticalAlignment = null,
        groupArrangement = GroupedLazyGroupArrangement.Vertical(groupArrangement),
        itemArrangement = GroupedLazyItemArrangement.Vertical(itemArrangement),
        itemSpacing = itemSpacing,
        groupSpacing = groupSpacing,
        flingBehavior = flingBehavior,
        userScrollEnabled = userScrollEnabled,
        overscrollEffect = overscrollEffect,
        content = content,
    )
}

/**
 * A horizontally scrolling list that composes items on demand in groups. See [GroupedLazyColumn]
 * for the DSL and boundary spacing contracts.
 *
 * @param verticalAlignment the vertical alignment of items in the layout.
 */
@Composable
public fun GroupedLazyRow(
    modifier: Modifier = Modifier,
    state: GroupedLazyListState = rememberGroupedLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    reverseLayout: Boolean = false,
    groupArrangement: Arrangement.Horizontal =
        if (reverseLayout) Arrangement.End else Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    itemArrangement: Arrangement.Horizontal = Arrangement.spacedBy(0.dp),
    itemSpacing: ((previousKey: Any, nextKey: Any) -> Dp?)? = null,
    groupSpacing: ((previousGroupLastKey: Any, nextGroupFirstKey: Any) -> Dp?)? = null,
    flingBehavior: FlingBehavior = ScrollableDefaults.flingBehavior(),
    userScrollEnabled: Boolean = true,
    overscrollEffect: OverscrollEffect? = rememberOverscrollEffect(),
    content: GroupedLazyListScope.() -> Unit,
) {
    GroupedLazyListLayout(
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        reverseLayout = reverseLayout,
        isVertical = false,
        horizontalAlignment = null,
        verticalAlignment = verticalAlignment,
        groupArrangement = GroupedLazyGroupArrangement.Horizontal(groupArrangement),
        itemArrangement = GroupedLazyItemArrangement.Horizontal(itemArrangement),
        itemSpacing = itemSpacing,
        groupSpacing = groupSpacing,
        flingBehavior = flingBehavior,
        userScrollEnabled = userScrollEnabled,
        overscrollEffect = overscrollEffect,
        content = content,
    )
}

/** Scope for building grouped lazy lists. */
@LazyScopeMarker
public sealed interface GroupedLazyListScope {
    /** Whether the list is vertical (`true`) or horizontal (`false`). */
    public val isVertical: Boolean

    /** Whether the layout is reversed. */
    public val reverse: Boolean

    /** The spacing between groups. */
    public val spacing: Dp
}

/** Adds [group] to the list. */
public fun GroupedLazyListScope.group(group: LazyGroup) {
    (this as GroupedLazyListBuilder).groups.add(group)
}

/** Adds a group using [content] and the list's default item arrangement. */
public inline fun GroupedLazyListScope.group(crossinline content: LazyListGroupScope.() -> Unit) {
    group(LazyGroup { content() })
}

/** Adds a group using [content] and a vertical item arrangement. */
public inline fun GroupedLazyListScope.group(
    itemArrangement: Arrangement.Vertical,
    crossinline content: LazyListGroupScope.() -> Unit,
) {
    group(LazyGroup(itemArrangement) { content() })
}

/** Adds a group using [content] and a horizontal item arrangement. */
public inline fun GroupedLazyListScope.group(
    itemArrangement: Arrangement.Horizontal,
    crossinline content: LazyListGroupScope.() -> Unit,
) {
    group(LazyGroup(itemArrangement) { content() })
}

/** Adds [count] groups, each configured by [content] with its index. */
public inline fun GroupedLazyListScope.groups(
    count: Int,
    crossinline content: LazyListGroupScope.(index: Int) -> Unit,
) {
    for (index in 0 until count) group { content(index) }
}

/** Adds one group per element of [items], configured by [content]. */
public inline fun <T> GroupedLazyListScope.groups(
    items: List<T>,
    crossinline content: LazyListGroupScope.(T) -> Unit,
) {
    groups(count = items.size, content = { index -> content(items[index]) })
}

/** Adds a single item as a group. */
public fun GroupedLazyListScope.item(
    key: Any? = null,
    contentType: Any? = null,
    content: @Composable LazyItemScope.() -> Unit,
) {
    group { item(key, contentType, content) }
}

/** Adds [count] items as a group. */
public inline fun GroupedLazyListScope.items(
    count: Int,
    crossinline key: (index: Int) -> Any? = { null },
    crossinline contentType: (index: Int) -> Any? = { null },
    crossinline itemContent: @Composable LazyItemScope.(index: Int) -> Unit,
) {
    group { items(count, key, contentType, itemContent) }
}

/** Adds one item per element of [items] as a group. */
public inline fun <T> GroupedLazyListScope.items(
    items: List<T>,
    crossinline key: (item: T) -> Any? = { null },
    crossinline contentType: (item: T) -> Any? = { null },
    crossinline itemContent: @Composable LazyItemScope.(T) -> Unit,
) {
    group { items(items, key, contentType, itemContent) }
}

/** Scope for building a group of lazy list items and sticky headers. */
@LazyScopeMarker public sealed interface LazyListGroupScope

/** Adds [item] to the group. */
public fun LazyListGroupScope.item(item: LazyItem) {
    (this as LazyListGroupBuilder).items.add(item)
}

/** Adds a single item to the group. */
public fun LazyListGroupScope.item(
    key: Any? = null,
    contentType: Any? = null,
    content: @Composable LazyItemScope.() -> Unit,
) {
    item(LazyItem.Item(key, contentType, content))
}

/** Adds [count] items to the group. */
public inline fun LazyListGroupScope.items(
    count: Int,
    key: (index: Int) -> Any? = { null },
    contentType: (index: Int) -> Any? = { null },
    crossinline content: @Composable LazyItemScope.(index: Int) -> Unit,
) {
    for (index in 0 until count) item(key(index), contentType(index)) { content(index) }
}

/** Adds one item per element of [items] to the group. */
public inline fun <T> LazyListGroupScope.items(
    items: List<T>,
    key: (item: T) -> Any? = { null },
    contentType: (item: T) -> Any? = { null },
    crossinline content: @Composable LazyItemScope.(T) -> Unit,
) {
    items(
        count = items.size,
        key = { key(items[it]) },
        contentType = { contentType(items[it]) },
        content = { content(items[it]) },
    )
}

/**
 * Adds a sticky header that pins until the next sticky header or group boundary. The content
 * receives its flat item index.
 */
public fun LazyListGroupScope.stickyHeader(
    key: Any? = null,
    contentType: Any? = null,
    content: @Composable LazyItemScope.(globalIndex: Int) -> Unit,
) {
    item(LazyItem.StickyHeader(key, contentType, content))
}

/** An item in a grouped lazy list. */
public sealed class LazyItem {
    public abstract val key: Any?
    public abstract val contentType: Any?

    /**
     * A regular item in the lazy list.
     *
     * @property isSectionHeading whether the group omits its row spacing after this item
     */
    public data class Item(
        override val key: Any?,
        override val contentType: Any?,
        val content: @Composable LazyItemScope.() -> Unit,
        val isSectionHeading: Boolean,
    ) : LazyItem() {
        public constructor(
            key: Any? = null,
            contentType: Any? = null,
            content: @Composable LazyItemScope.() -> Unit,
        ) : this(key, contentType, content, isSectionHeading = false)
    }

    /** A sticky header in the lazy list. */
    public data class StickyHeader(
        override val key: Any? = null,
        override val contentType: Any? = null,
        val content: @Composable LazyItemScope.(globalIndex: Int) -> Unit,
    ) : LazyItem()
}

/** A group of lazy list items. */
public interface LazyGroup {
    /**
     * Adds the content of this group to the list.
     *
     * @param index the position of the group in the DSL, including empty groups.
     */
    public fun LazyListGroupScope.content(index: Int)
}

/** Creates a [LazyGroup] using the list's default item arrangement. */
public fun LazyGroup(content: LazyListGroupScope.(index: Int) -> Unit): LazyGroup =
    GroupedLazyGroupImpl(null, content)

/** Creates a [LazyGroup] using a vertical item arrangement. */
public fun LazyGroup(
    itemArrangement: Arrangement.Vertical,
    content: LazyListGroupScope.(index: Int) -> Unit,
): LazyGroup = GroupedLazyGroupImpl(GroupedLazyItemArrangement.Vertical(itemArrangement), content)

/** Creates a [LazyGroup] using a horizontal item arrangement. */
public fun LazyGroup(
    itemArrangement: Arrangement.Horizontal,
    content: LazyListGroupScope.(index: Int) -> Unit,
): LazyGroup = GroupedLazyGroupImpl(GroupedLazyItemArrangement.Horizontal(itemArrangement), content)

private class GroupedLazyGroupImpl(
    val itemArrangement: GroupedLazyItemArrangement?,
    private val groupContent: LazyListGroupScope.(index: Int) -> Unit,
) : LazyGroup {
    override fun LazyListGroupScope.content(index: Int) {
        groupContent(index)
    }
}

internal class GroupedLazyListBuilder(
    override val isVertical: Boolean,
    override val reverse: Boolean,
    override val spacing: Dp,
) : GroupedLazyListScope {
    val groups = mutableListOf<LazyGroup>()
}

internal class LazyListGroupBuilder : LazyListGroupScope {
    val items = mutableListOf<LazyItem>()
}

internal sealed interface GroupedLazyGroupArrangement {
    val spacing: Dp
    val isVertical: Boolean

    data class Vertical(val arrangement: Arrangement.Vertical) : GroupedLazyGroupArrangement {
        override val spacing: Dp
            get() = arrangement.spacing

        override val isVertical: Boolean
            get() = true
    }

    data class Horizontal(val arrangement: Arrangement.Horizontal) : GroupedLazyGroupArrangement {
        override val spacing: Dp
            get() = arrangement.spacing

        override val isVertical: Boolean
            get() = false
    }
}

internal sealed interface GroupedLazyItemArrangement {
    val spacing: Dp
    val isVertical: Boolean

    data class Vertical(val arrangement: Arrangement.Vertical) : GroupedLazyItemArrangement {
        override val spacing: Dp
            get() = arrangement.spacing

        override val isVertical: Boolean
            get() = true
    }

    data class Horizontal(val arrangement: Arrangement.Horizontal) : GroupedLazyItemArrangement {
        override val spacing: Dp
            get() = arrangement.spacing

        override val isVertical: Boolean
            get() = false
    }
}

internal data class GroupedLazyListSnapshot(
    val groups: List<GroupedLazyGroupSnapshot>,
    val groupArrangement: GroupedLazyGroupArrangement,
    val itemSpacingValues: List<Dp?>? = null,
    val groupSpacingValues: List<Dp?>? = null,
)

internal data class GroupedLazyGroupSnapshot(
    val items: List<LazyItem>,
    val itemArrangement: GroupedLazyItemArrangement,
)

@OptIn(ExperimentalFoundationApi::class)
internal fun buildGroupedLazyList(
    isVertical: Boolean,
    reverse: Boolean,
    groupArrangement: GroupedLazyGroupArrangement,
    itemArrangement: GroupedLazyItemArrangement,
    itemSpacing: ((previousKey: Any, nextKey: Any) -> Dp?)? = null,
    groupSpacing: ((previousGroupLastKey: Any, nextGroupFirstKey: Any) -> Dp?)? = null,
    content: GroupedLazyListScope.() -> Unit,
): GroupedLazyListSnapshot {
    require(groupArrangement.isVertical == isVertical) {
        "Group arrangement orientation must match the grouped list"
    }
    require(itemArrangement.isVertical == isVertical) {
        "Item arrangement orientation must match the grouped list"
    }
    val builder =
        GroupedLazyListBuilder(
            isVertical = isVertical,
            reverse = reverse,
            spacing = groupArrangement.spacing,
        )
    builder.content()
    val groups =
        builder.groups.mapIndexed { index, group ->
            val groupBuilder = LazyListGroupBuilder()
            with(group) { groupBuilder.content(index) }
            val resolvedArrangement =
                (group as? GroupedLazyGroupImpl)?.itemArrangement ?: itemArrangement
            require(resolvedArrangement.isVertical == isVertical) {
                "Group item arrangement orientation must match the grouped list"
            }
            GroupedLazyGroupSnapshot(
                items = groupBuilder.items.toList(),
                itemArrangement = resolvedArrangement,
            )
        }
    val nonEmptyGroups = groups.filter { it.items.isNotEmpty() }
    val groupFirstIndices = IntArray(nonEmptyGroups.size)
    var groupStart = 0
    nonEmptyGroups.forEachIndexed { index, group ->
        groupFirstIndices[index] = groupStart
        groupStart += group.items.size
    }
    val itemSpacingValues = itemSpacing?.let { spacing ->
        if (groupStart < 2) {
            emptyList()
        } else {
            MutableList<Dp?>(groupStart - 1) { null }
                .also { values ->
                    nonEmptyGroups.forEachIndexed { groupIndex, group ->
                        val firstIndex = groupFirstIndices[groupIndex]
                        group.items.zipWithNext().forEachIndexed { localIndex, (previous, next) ->
                            val index = firstIndex + localIndex
                            values[index] =
                                spacing(
                                    previous.key ?: getDefaultLazyLayoutKey(index),
                                    next.key ?: getDefaultLazyLayoutKey(index + 1),
                                )
                        }
                    }
                }
        }
    }
    val groupSpacingValues = groupSpacing?.let { spacing ->
        nonEmptyGroups.mapIndexed { index, group ->
            if (index == 0) null
            else {
                val previous = nonEmptyGroups[index - 1]
                val previousKey =
                    previous.items.lastOrNull()?.key
                        ?: getDefaultLazyLayoutKey(
                            groupFirstIndices[index - 1] + previous.items.lastIndex,
                        )
                val nextKey =
                    group.items.firstOrNull()?.key
                        ?: getDefaultLazyLayoutKey(groupFirstIndices[index])
                spacing(previousKey, nextKey)
            }
        }
    }
    return GroupedLazyListSnapshot(
        groups = groups,
        groupArrangement = groupArrangement,
        itemSpacingValues = itemSpacingValues,
        groupSpacingValues = groupSpacingValues,
    )
}
