package top.ltfan.m3x.compose.foundation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class GroupedLazyListDslTest {
    @Test
    fun groupsPreserveOrderAndBuiltResultsAreSnapshots() {
        val first = LazyGroup { item(key = "first") {} }
        val snapshot =
            buildGroupedLazyList(
                isVertical = true,
                reverse = false,
                groupArrangement = GroupedLazyGroupArrangement.Vertical(Arrangement.spacedBy(8.dp)),
                itemArrangement = GroupedLazyItemArrangement.Vertical(Arrangement.spacedBy(4.dp)),
            ) {
                group(first)
                group { item(key = "second") {} }
            }

        assertEquals(2, snapshot.groups.size)
        assertEquals("first", snapshot.groups[0].items.single().key)
        assertEquals("second", snapshot.groups[1].items.single().key)
    }

    @Test
    fun itemAndStickyHeaderAppendInDeclarationOrder() {
        val snapshot =
            buildGroupedLazyList(
                isVertical = true,
                reverse = false,
                groupArrangement = GroupedLazyGroupArrangement.Vertical(Arrangement.spacedBy(0.dp)),
                itemArrangement = GroupedLazyItemArrangement.Vertical(Arrangement.spacedBy(0.dp)),
            ) {
                group {
                    item(key = "regular") {}
                    stickyHeader(key = "sticky") {}
                }
            }

        val items = snapshot.groups.single().items
        assertEquals(listOf("regular", "sticky"), items.map { it.key })
        assertEquals(LazyItem.Item::class, items[0]::class)
        assertEquals(LazyItem.StickyHeader::class, items[1]::class)
    }

    @Test
    fun itemSpacingProviderIsOnlyReadAtItemBoundaries() {
        var reads = 0
        buildGroupedLazyList(
            isVertical = true,
            reverse = false,
            groupArrangement = GroupedLazyGroupArrangement.Vertical(Arrangement.spacedBy(8.dp)),
            itemArrangement = GroupedLazyItemArrangement.Vertical(Arrangement.spacedBy(4.dp)),
            itemSpacing = { _, _ ->
                reads++
                4.dp
            },
        ) {
            repeat(2) { groupIndex ->
                group {
                    repeat(2) { itemIndex ->
                        item(key = "$groupIndex-$itemIndex") {}
                    }
                }
            }
        }

        assertEquals(2, reads)
    }

    @Test
    fun spacingProviderSupportsEmptyContent() {
        val snapshot =
            buildGroupedLazyList(
                isVertical = true,
                reverse = false,
                groupArrangement = GroupedLazyGroupArrangement.Vertical(Arrangement.spacedBy(8.dp)),
                itemArrangement = GroupedLazyItemArrangement.Vertical(Arrangement.spacedBy(4.dp)),
                itemSpacing = { _, _ -> 4.dp },
                groupSpacing = { _, _ -> 8.dp },
            ) {}

        assertEquals(emptyList(), snapshot.groups)
    }

    @Test
    fun customLazyGroupImplementationsRemainSupported() {
        val custom =
            object : LazyGroup {
                override fun LazyListGroupScope.content(index: Int) {
                    item(key = "custom-$index") {}
                }
            }
        val snapshot =
            buildGroupedLazyList(
                isVertical = true,
                reverse = false,
                groupArrangement = GroupedLazyGroupArrangement.Vertical(Arrangement.spacedBy(0.dp)),
                itemArrangement = GroupedLazyItemArrangement.Vertical(Arrangement.spacedBy(0.dp)),
            ) {
                group(custom)
            }

        assertEquals("custom-0", snapshot.groups.single().items.single().key)
    }
}
