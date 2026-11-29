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

import androidx.collection.IntList
import androidx.collection.MutableIntList
import androidx.collection.emptyIntList
import androidx.collection.mutableIntListOf
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.layout.LazyLayoutIntervalContent
import androidx.compose.foundation.lazy.layout.LazyLayoutItemProvider
import androidx.compose.foundation.lazy.layout.LazyLayoutKeyIndexMap
import androidx.compose.foundation.lazy.layout.LazyLayoutPinnableItem
import androidx.compose.foundation.lazy.layout.MutableIntervalList
import androidx.compose.foundation.lazy.layout.getDefaultLazyLayoutKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

internal interface GroupedLazyListItemProvider : LazyLayoutItemProvider {
    val keyIndexMap: LazyLayoutKeyIndexMap

    val headerIndexes: IntList

    val itemScope: GroupedLazyListItemScope

    val content: GroupedLazyListContent
}

@Composable
internal fun rememberGroupedLazyListItemProviderLambda(
    state: GroupedLazyListState,
    content: () -> GroupedLazyListSnapshot,
): () -> GroupedLazyListItemProvider {
    val latestContent = rememberUpdatedState(content)
    return remember(state) {
        val scope = GroupedLazyListItemScope()
        val contentState = derivedStateOf(referentialEqualityPolicy()) { latestContent.value() }
        val itemProviderState =
            derivedStateOf(referentialEqualityPolicy()) {
                val groupedContent = GroupedLazyListContent(contentState.value, scope)
                GroupedLazyListItemProviderImpl(
                    state = state,
                    content = groupedContent,
                    itemScope = scope,
                    keyIndexMap = LazyLayoutKeyIndexMap(state.nearestRange, groupedContent),
                )
            }
        itemProviderState::value
    }
}

private class GroupedLazyListItemProviderImpl(
    private val state: GroupedLazyListState,
    override val content: GroupedLazyListContent,
    override val itemScope: GroupedLazyListItemScope,
    override val keyIndexMap: LazyLayoutKeyIndexMap,
) : GroupedLazyListItemProvider {
    override val itemCount: Int
        get() = content.itemCount

    @Composable
    override fun Item(index: Int, key: Any) {
        LazyLayoutPinnableItem(key, index, state.pinnedItems) {
            content.withInterval(index) { localIndex, interval ->
                interval.item(itemScope, localIndex)
            }
        }
    }

    override fun getKey(index: Int): Any = keyIndexMap.getKey(index) ?: content.getKey(index)

    override fun getContentType(index: Int): Any? = content.getContentType(index)

    override val headerIndexes: IntList
        get() = content.headerIndexes

    override fun getIndex(key: Any): Int = keyIndexMap.getIndex(key)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GroupedLazyListItemProviderImpl) return false
        return content == other.content
    }

    override fun hashCode(): Int = content.hashCode()
}

internal class GroupedLazyListItemScope : LazyItemScope {
    private val maxWidth = mutableIntStateOf(Int.MAX_VALUE)
    private val maxHeight = mutableIntStateOf(Int.MAX_VALUE)

    fun setMaxSize(width: Int, height: Int) {
        maxWidth.intValue = width
        maxHeight.intValue = height
    }

    override fun Modifier.fillParentMaxSize(fraction: Float): Modifier =
        this.then(
            GroupedLazyParentSizeModifier(
                fraction = fraction,
                width = maxWidth,
                height = maxHeight,
                inspectorName = "fillParentMaxSize",
            ),
        )

    override fun Modifier.fillParentMaxWidth(fraction: Float): Modifier =
        this.then(
            GroupedLazyParentSizeModifier(
                fraction = fraction,
                width = maxWidth,
                height = null,
                inspectorName = "fillParentMaxWidth",
            ),
        )

    override fun Modifier.fillParentMaxHeight(fraction: Float): Modifier =
        this.then(
            GroupedLazyParentSizeModifier(
                fraction = fraction,
                width = null,
                height = maxHeight,
                inspectorName = "fillParentMaxHeight",
            ),
        )

    override fun Modifier.animateItem(
        fadeInSpec: FiniteAnimationSpec<Float>?,
        placementSpec: FiniteAnimationSpec<IntOffset>?,
        fadeOutSpec: FiniteAnimationSpec<Float>?,
    ): Modifier =
        if (fadeInSpec == null && placementSpec == null && fadeOutSpec == null) {
            this
        } else {
            this.then(GroupedLazyAnimateItemElement(fadeInSpec, placementSpec, fadeOutSpec))
        }
}

internal class GroupedLazyListContent(
    snapshot: GroupedLazyListSnapshot,
    val itemScope: GroupedLazyListItemScope,
) : LazyLayoutIntervalContent<GroupedLazyListInterval>() {
    override val intervals: MutableIntervalList<GroupedLazyListInterval> = MutableIntervalList()

    val flattenedItems: List<GroupedLazyFlattenedItem>
    val nonEmptyGroups: List<GroupedLazyGroupSnapshot>
    val groupArrangement: GroupedLazyGroupArrangement
    val itemSpacingValues: List<Dp?>?
    val groupSpacingValues: List<Dp?>?
    val headerIndexes: IntList
    private val minimumSpacingDp: Dp

    init {
        val flattened = mutableListOf<GroupedLazyFlattenedItem>()
        val groups = mutableListOf<GroupedLazyGroupSnapshot>()
        var headers: MutableIntList? = null
        snapshot.groups.forEach { group ->
            if (group.items.isEmpty()) return@forEach
            val groupIndex = groups.size
            groups.add(group)
            group.items.forEachIndexed { localIndex, item ->
                val index = flattened.size
                if (item is LazyItem.StickyHeader) {
                    val values = headers ?: mutableIntListOf().also { headers = it }
                    values.add(index)
                }
                flattened.add(
                    GroupedLazyFlattenedItem(
                        index = index,
                        groupIndex = groupIndex,
                        localIndex = localIndex,
                        item = item,
                    ),
                )
            }
        }
        flattenedItems = flattened
        nonEmptyGroups = groups
        groupArrangement = snapshot.groupArrangement
        itemSpacingValues = snapshot.itemSpacingValues
        groupSpacingValues = snapshot.groupSpacingValues
        headerIndexes = headers ?: emptyIntList()
        minimumSpacingDp =
            minOf(
                0.dp,
                groupArrangement.spacing,
                nonEmptyGroups.minOfOrNull { it.itemArrangement.spacing } ?: 0.dp,
                itemSpacingValues?.filterNotNull()?.minOrNull() ?: 0.dp,
                groupSpacingValues?.filterNotNull()?.minOrNull() ?: 0.dp,
            )
        if (flattened.isNotEmpty()) {
            intervals.addInterval(
                flattened.size,
                GroupedLazyListInterval(flattened),
            )
        }
    }

    fun groupForItem(index: Int): GroupedLazyGroupSnapshot =
        nonEmptyGroups[flattenedItems[index].groupIndex]

    fun groupIndexForItem(index: Int): Int = flattenedItems[index].groupIndex

    fun isStickyHeader(index: Int): Boolean = flattenedItems[index].item is LazyItem.StickyHeader

    fun firstIndexInGroup(groupIndex: Int): Int {
        if (groupIndex !in nonEmptyGroups.indices) return -1
        return if (groupIndex == 0) {
            0
        } else {
            nonEmptyGroups.take(groupIndex).sumOf { it.items.size }
        }
    }

    fun lastIndexInGroup(groupIndex: Int): Int {
        val first = firstIndexInGroup(groupIndex)
        return if (first == -1) -1 else first + nonEmptyGroups[groupIndex].items.size - 1
    }

    fun spacingAfter(index: Int, density: Density): Int {
        if (index >= flattenedItems.lastIndex) return 0
        val current = flattenedItems[index]
        val next = flattenedItems[index + 1]
        return with(density) {
            when {
                current.groupIndex != next.groupIndex ->
                    (groupSpacingValues?.getOrNull(next.groupIndex) ?: groupArrangement.spacing)
                        .roundToPx()
                current.item is LazyItem.StickyHeader ||
                    next.item is LazyItem.StickyHeader ||
                    (current.item as? LazyItem.Item)?.isSectionHeading == true -> 0
                else ->
                    (itemSpacingValues?.getOrNull(index)
                            ?: groupForItem(index).itemArrangement.spacing)
                        .roundToPx()
            }
        }
    }

    fun minimumSpacing(density: Density): Int {
        return with(density) { minimumSpacingDp.roundToPx() }
    }

    fun groupArrangementFor(groupIndex: Int): GroupedLazyItemArrangement =
        nonEmptyGroups[groupIndex].itemArrangement
}

@OptIn(ExperimentalFoundationApi::class)
internal class GroupedLazyListInterval(
    private val items: List<GroupedLazyFlattenedItem>,
) : LazyLayoutIntervalContent.Interval {
    override val key: (index: Int) -> Any
        get() = { index ->
            items[index].item.key ?: getDefaultLazyLayoutKey(index)
        }

    override val type: ((index: Int) -> Any?)
        get() = { index -> items[index].item.contentType }

    val item: @Composable (scope: GroupedLazyListItemScope, index: Int) -> Unit = { scope, index ->
        when (val item = items[index].item) {
            is LazyItem.Item -> item.content.invoke(scope)
            is LazyItem.StickyHeader -> item.content.invoke(scope, index)
        }
    }
}

internal data class GroupedLazyFlattenedItem(
    val index: Int,
    val groupIndex: Int,
    val localIndex: Int,
    val item: LazyItem,
)
