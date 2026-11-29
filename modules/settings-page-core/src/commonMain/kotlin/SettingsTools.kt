package top.ltfan.m3x.settingspage

/** A settings tree and its optional, independent persistence status. */
public class SettingsSource(
    public val id: String,
    public val tree: SettingsTree,
    public val persistence: SettingsPersistence? = null,
)

/** Combines generated and handwritten trees and validates item and option IDs across sources. */
public class CompositeSettingsTree(public val sources: List<SettingsSource>) : SettingsTree {
    init {
        require(sources.map { it.id }.distinct().size == sources.size) {
            "Duplicate settings source ID"
        }
    }

    override val items: List<SettingsItem>
        get() {
            val all = sources.flatMap { it.tree.items }
            SettingsItems.requireUniqueIds(all)
            return all
        }
}

/** Tree traversal shared by renderers. */
public object SettingsItems {
    /**
     * Requires unique item and option IDs across all roots.
     *
     * Hidden items and dynamically supplied options share the same ID space as visible items.
     */
    public fun requireUniqueIds(roots: List<SettingsItem>) {
        val ids = HashSet<String>()
        for (root in roots) root.checkUniqueIds(ids)
    }

    private fun SettingsItem.checkUniqueIds(ids: MutableSet<String>) {
        require(ids.add(id)) { "Duplicate settings item or option ID" }
        val options =
            when (this) {
                is SettingsItem.Item.Selector<*> -> options
                is SettingsItem.Item.MultiSelector<*> -> options
                else -> emptyList()
            }
        for (option in options) {
            require(ids.add(option.id)) { "Duplicate settings item or option ID" }
        }
        for (child in children.orEmpty()) child.checkUniqueIds(ids)
    }

    public fun all(item: SettingsItem): List<SettingsItem> =
        listOf(item) + item.children.orEmpty().flatMap(::all)

    public fun visibleGroups(item: SettingsItem): List<SettingsItem> {
        if (!item.shouldShow) return emptyList()
        return if (item is Category)
            listOf(item) +
                item.children.filterIsInstance<SettingsItem.Category>().flatMap(::visibleGroups)
        else listOf(item)
    }

    public fun visibleEntries(item: SettingsItem): List<SettingsItem.Item<*>> {
        if (!item.shouldShow || item !is Item<*>) return emptyList()
        return listOf(item) + item.children.orEmpty().flatMap(::visibleEntries)
    }
}

/** Identity operations for option collections. */
public object SettingsValues {
    public fun containsId(values: Collection<SettingsValue<*>>, id: String): Boolean = values.any {
        it.id == id
    }

    public fun selectedIds(values: Collection<SettingsValue<*>>): Set<String> =
        values.mapTo(mutableSetOf()) { it.id }

    public fun <T> withOption(
        values: Set<SettingsValue<T>>,
        option: SettingsValue<T>,
    ): Set<SettingsValue<T>> =
        values.filterNotTo(mutableSetOf()) { it.id == option.id }.apply { add(option) }

    public fun <T> withoutOption(values: Set<SettingsValue<T>>, id: String): Set<SettingsValue<T>> =
        values.filterNotTo(mutableSetOf()) { it.id == id }
}
