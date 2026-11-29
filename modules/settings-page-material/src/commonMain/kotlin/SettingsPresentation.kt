package top.ltfan.m3x.settingspage.material

import androidx.compose.material3.SliderColors
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocal
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import top.ltfan.m3x.settingspage.CustomSettingsKey
import top.ltfan.m3x.settingspage.SettingsItem
import top.ltfan.m3x.settingspage.SliderCommitMode

/** Selects the innermost receiver among scopes marked with this annotation. */
@DslMarker
@Target(AnnotationTarget.CLASS, AnnotationTarget.TYPE)
@Retention(AnnotationRetention.BINARY)
public annotation class SettingsPresentationDsl

/**
 * Appearance and editor overrides for settings content. Reuse the configuration while its inputs
 * are unchanged.
 *
 * Each field uses the most specific matching rule. Settings rows resolve by item ID, type, shared
 * defaults, and renderer defaults, in that order. Editor choices resolve by option ID, editor ID,
 * control type, common editor option defaults, and renderer defaults.
 *
 * At equal specificity, an explicit presentation argument takes precedence over the nearest
 * [ProvideSettingsPresentation] scope, followed by outer scopes. Within one configuration, a later
 * declaration replaces the fields it supplies for the same target. Omitted and `null` fields
 * inherit.
 */
@Immutable
public class SettingsPresentation private constructor(private val rules: PresentationRules) {
    public constructor(configure: Builder.() -> Unit) : this(Builder().apply(configure).snapshot())

    private val rows = rules.compileRows()
    private val commonCustomRow = rules.allCustomRows?.withFallback(rules.allRows) ?: rules.allRows
    private val customRows =
        rules.custom.mapValues { (_, rule) ->
            rule.withInherited(commonCustomRow, SettingsItemOptions::withFallback)
        }
    private val radio =
        rules.radio.withInherited(
            rules.allEditorOptions?.let { SettingsSelectorOptionOptions(row = it) },
            SettingsSelectorOptionOptions::withFallback,
        )
    private val checkbox =
        rules.checkbox.withInherited(
            rules.allEditorOptions?.let { SettingsMultiSelectorOptionOptions(row = it) },
            SettingsMultiSelectorOptionOptions::withFallback,
        )
    private val categories = rules.categories.withInherited(null, ::preferCategory)

    /** Builds a configuration. Repeated declarations of a target combine their supplied fields. */
    @SettingsPresentationDsl
    public class Builder internal constructor() {
        private var allRows: SettingsItemOptions? = null
        private var allCustomRows: SettingsItemOptions? = null
        private var allEditorOptions: SettingsListItemOptions? = null
        private var choiceRows: RowOptions? = null
        private var numbers: SettingsNumericOptions? = null
        private var textFieldColors: TextFieldColors? = null
        private val rows = mutableMapOf<RowKind, OptionRulesBuilder<SettingsItemOptions>>()
        private val custom =
            mutableMapOf<CustomSettingsKey<*>, OptionRulesBuilder<SettingsItemOptions>>()
        private val categories = OptionRulesBuilder<SettingsCategoryOptions>()
        private val radio = OptionRulesBuilder<SettingsSelectorOptionOptions>()
        private val checkbox = OptionRulesBuilder<SettingsMultiSelectorOptionOptions>()

        internal fun snapshot(): PresentationRules =
            PresentationRules(
                allRows = allRows,
                allCustomRows = allCustomRows,
                allEditorOptions = allEditorOptions,
                choiceRows = choiceRows,
                numbers = numbers,
                textFieldColors = textFieldColors,
                rows = rows.mapValues { (_, builder) -> builder.snapshot() },
                custom = custom.mapValues { (_, builder) -> builder.snapshot() },
                categories = categories.snapshot(),
                radio = radio.snapshot(),
                checkbox = checkbox.snapshot(),
            )

        /** Configures settings rows in a page and standalone [SettingsRow]s. */
        public fun allRows(options: SettingsListItemOptions) {
            allRows = RowOptions(options).withFallback(allRows)
        }

        /** Configures the rows of single-choice and multiple-choice editors. */
        public fun allEditorOptions(options: SettingsListItemOptions) {
            allEditorOptions = options.withFallback(allEditorOptions)
        }

        /** Configures the summary rows of single-choice and multiple-choice settings. */
        public fun choiceRows(options: SettingsListItemOptions) {
            choiceRows = RowOptions(options.withFallback(choiceRows?.row))
        }

        /** Configures shared defaults for single numbers and both endpoints of numeric ranges. */
        public fun numbers(options: SettingsNumericOptions) {
            numbers = options.withNumericFallback(numbers)
        }

        /** Configures slider defaults for all numbers and ranges at the same level as [numbers]. */
        public fun sliders(colors: SliderColors? = null, commitMode: SliderCommitMode? = null) {
            if (colors == null && commitMode == null) return
            numbers(
                SettingsNumericOptions(
                    input = colors?.let { SettingsNumberInputOptions(sliderColors = it) },
                    sliderCommitMode = commitMode,
                ),
            )
        }

        /** Configures text fields in built-in text and numeric editors. */
        public fun textFields(colors: TextFieldColors) {
            textFieldColors = colors
        }

        /** Configures category headings or the heading with [itemId]. */
        public fun category(options: SettingsCategoryOptions, itemId: String? = null) {
            categories.at(itemId).set(options, ::preferCategory)
        }

        /** Configures switch rows or the switch with [itemId]. */
        public fun switch(options: SettingsSwitchOptions, itemId: String? = null) {
            row(RowKind.Switch, options, itemId)
        }

        /** Configures single-choice summary rows or the summary row with [itemId]. */
        public fun selector(options: SettingsListItemOptions, itemId: String? = null) {
            row(RowKind.Selector, RowOptions(options), itemId)
        }

        /** Configures multiple-choice summary rows or the summary row with [itemId]. */
        public fun multiSelector(options: SettingsListItemOptions, itemId: String? = null) {
            row(RowKind.MultiSelector, RowOptions(options), itemId)
        }

        /** Configures single-number settings or the single-number setting with [itemId]. */
        public fun singleNumber(options: SettingsNumericOptions, itemId: String? = null) {
            row(RowKind.SingleNumber, options, itemId)
        }

        /** Configures range settings or the range setting with [itemId]. */
        public fun numberRange(options: SettingsNumberRangeOptions, itemId: String? = null) {
            row(RowKind.NumberRange, options, itemId)
        }

        /** Applies symmetric input options to all ranges or to the range with [itemId]. */
        public fun numberRange(options: SettingsNumericOptions, itemId: String? = null) {
            numberRange(options.asRangeOptions(), itemId)
        }

        /** Configures text settings or the text setting with [itemId]. */
        public fun text(options: SettingsTextOptions, itemId: String? = null) {
            row(RowKind.Text, options, itemId)
        }

        /** Configures all custom settings rows. */
        public fun customRows(options: SettingsListItemOptions) {
            allCustomRows = RowOptions(options).withFallback(allCustomRows)
        }

        /**
         * Configures custom settings with [key], optionally targeting the setting with [itemId].
         */
        public fun <T> custom(
            key: CustomSettingsKey<T>,
            options: SettingsCustomOptions<T>,
            itemId: String? = null,
        ) {
            custom
                .getOrPut(key) { OptionRulesBuilder() }
                .at(itemId)
                .set(
                    CustomOptions(options.row, options.untypedEditor),
                    SettingsItemOptions::withFallback,
                )
        }

        /**
         * Configures radio options for all single-choice editors, the editor with [itemId], or the
         * option with [optionId] in that editor.
         *
         * @throws IllegalArgumentException if [optionId] is set without [itemId]
         */
        public fun radioOption(
            options: SettingsSelectorOptionOptions,
            itemId: String? = null,
            optionId: String? = null,
        ) {
            require(itemId != null || optionId == null) {
                "An option ID requires its owning setting ID."
            }
            radio.at(itemId).at(optionId).set(options, SettingsSelectorOptionOptions::withFallback)
        }

        /**
         * Configures checkbox options for all multiple-choice editors, the editor with [itemId], or
         * the option with [optionId] in that editor.
         *
         * @throws IllegalArgumentException if [optionId] is set without [itemId]
         */
        public fun checkboxOption(
            options: SettingsMultiSelectorOptionOptions,
            itemId: String? = null,
            optionId: String? = null,
        ) {
            require(itemId != null || optionId == null) {
                "An option ID requires its owning setting ID."
            }
            checkbox
                .at(itemId)
                .at(optionId)
                .set(options, SettingsMultiSelectorOptionOptions::withFallback)
        }

        private fun row(kind: RowKind, options: SettingsItemOptions, itemId: String?) {
            rows
                .getOrPut(kind) { OptionRulesBuilder() }
                .at(itemId)
                .set(options, SettingsItemOptions::withFallback)
        }
    }

    internal val isEmpty: Boolean = rules == EmptyPresentationRules

    internal fun category(id: String): SettingsCategoryOptions? = categories.resolve(id)

    internal fun resolve(item: SettingsItem.Item<*>): SettingsItemOptions? {
        val kind =
            when (item) {
                is Switch -> RowKind.Switch
                is Selector<*> -> RowKind.Selector
                is MultiSelector<*> -> RowKind.MultiSelector
                is SingleNumber<*> -> RowKind.SingleNumber
                is NumberRange<*> -> RowKind.NumberRange
                is Text -> RowKind.Text
                is Custom<*> ->
                    return customRows[item.rendererKey]?.resolve(item.id) ?: commonCustomRow
            }
        return rows[kind]?.resolve(item.id) ?: rules.allRows
    }

    internal fun radioOption(itemId: String, optionId: String): SettingsSelectorOptionOptions? =
        radio.resolve(itemId, optionId)

    internal fun checkboxOption(
        itemId: String,
        optionId: String,
    ): SettingsMultiSelectorOptionOptions? = checkbox.resolve(itemId, optionId)

    internal fun over(parent: SettingsPresentation): SettingsPresentation =
        when {
            isEmpty -> parent
            parent.isEmpty || this === parent -> this
            else -> SettingsPresentation(rules.over(parent.rules))
        }

    internal companion object {
        val Empty = SettingsPresentation(EmptyPresentationRules)
    }
}

private val LocalPresentation = compositionLocalOf { SettingsPresentation.Empty }

/** The effective settings presentation inherited from [ProvideSettingsPresentation]. */
public val LocalSettingsPresentation: CompositionLocal<SettingsPresentation> = LocalPresentation

/** Adds [presentation] to the inherited settings configuration for [content]. */
@Composable
public fun ProvideSettingsPresentation(
    presentation: SettingsPresentation,
    content: @Composable () -> Unit,
) {
    val effective = currentSettingsPresentation(presentation)
    CompositionLocalProvider(LocalPresentation provides effective, content = content)
}

@Composable
internal fun currentSettingsPresentation(explicit: SettingsPresentation?): SettingsPresentation {
    val inherited = LocalSettingsPresentation.current
    return remember(explicit, inherited) { explicit?.over(inherited) ?: inherited }
}

internal enum class RowKind {
    Switch,
    Selector,
    MultiSelector,
    SingleNumber,
    NumberRange,
    Text,
}

private val EmptyPresentationRules = PresentationRules()

internal data class PresentationRules(
    val allRows: SettingsItemOptions? = null,
    val allCustomRows: SettingsItemOptions? = null,
    val allEditorOptions: SettingsListItemOptions? = null,
    val choiceRows: RowOptions? = null,
    val numbers: SettingsNumericOptions? = null,
    val textFieldColors: TextFieldColors? = null,
    val rows: Map<RowKind, OptionRules<SettingsItemOptions>> = emptyMap(),
    val custom: Map<CustomSettingsKey<*>, OptionRules<SettingsItemOptions>> = emptyMap(),
    val categories: OptionRules<SettingsCategoryOptions> = OptionRules(),
    val radio: OptionRules<SettingsSelectorOptionOptions> = OptionRules(),
    val checkbox: OptionRules<SettingsMultiSelectorOptionOptions> = OptionRules(),
) {
    fun compileRows(): Map<RowKind, OptionRules<SettingsItemOptions>> {
        if (choiceRows == null && numbers == null && textFieldColors == null) {
            return rows.mapValues { (_, rules) ->
                rules.withInherited(allRows, SettingsItemOptions::withFallback)
            }
        }
        val choices = choiceRows?.withFallback(allRows)
        val text = textFieldColors?.let { SettingsTextOptions(allRows?.row, it) }
        val broadNumeric = textFieldColors?.let {
            SettingsNumericOptions(allRows?.row, SettingsNumberInputOptions(textFieldColors = it))
        }
        val numeric =
            numbers?.withNumericFallback(
                broadNumeric,
                numbers.row?.withFallback(allRows?.row) ?: allRows?.row,
            ) ?: broadNumeric
        val range = numeric?.asRangeOptions()
        return buildMap {
            for (kind in RowKind.entries) {
                val family =
                    when (kind) {
                        RowKind.Selector,
                        RowKind.MultiSelector -> choices
                        RowKind.SingleNumber -> numeric
                        RowKind.NumberRange -> range
                        RowKind.Text -> text
                        RowKind.Switch -> null
                    }
                val explicit = rows[kind]
                if (explicit != null) {
                    put(
                        kind,
                        explicit.withInherited(
                            family ?: allRows,
                            SettingsItemOptions::withFallback,
                        ),
                    )
                } else if (family != null) {
                    put(kind, OptionRules(family))
                }
            }
        }
    }

    /** Combines equal targets before row compilation applies their inherited defaults. */
    fun over(parent: PresentationRules): PresentationRules =
        PresentationRules(
            allRows = allRows?.withFallback(parent.allRows) ?: parent.allRows,
            allCustomRows =
                allCustomRows?.withFallback(parent.allCustomRows) ?: parent.allCustomRows,
            allEditorOptions =
                allEditorOptions?.withFallback(parent.allEditorOptions) ?: parent.allEditorOptions,
            choiceRows =
                choiceRows?.let { RowOptions(it.row.withFallback(parent.choiceRows?.row)) }
                    ?: parent.choiceRows,
            numbers = numbers?.withNumericFallback(parent.numbers) ?: parent.numbers,
            textFieldColors = textFieldColors ?: parent.textFieldColors,
            rows = rows.over(parent.rows, SettingsItemOptions::withFallback),
            custom = custom.over(parent.custom, SettingsItemOptions::withFallback),
            categories = categories.over(parent.categories, ::preferCategory),
            radio = radio.over(parent.radio, SettingsSelectorOptionOptions::withFallback),
            checkbox =
                checkbox.over(parent.checkbox, SettingsMultiSelectorOptionOptions::withFallback),
        )
}

private class OptionRulesBuilder<T> {
    private var value: T? = null
    private val children = mutableMapOf<String, OptionRulesBuilder<T>>()

    fun at(id: String?): OptionRulesBuilder<T> =
        if (id == null) this else children.getOrPut(id) { OptionRulesBuilder() }

    fun set(options: T, merge: (T, T?) -> T) {
        value = merge(options, value)
    }

    fun snapshot(): OptionRules<T> =
        OptionRules(value, children.mapValues { (_, child) -> child.snapshot() })
}

/** An index of options by item ID and, inside a choice editor, by option ID. */
internal data class OptionRules<T>(
    val options: T? = null,
    val children: Map<String, OptionRules<T>> = emptyMap(),
) {
    fun withInherited(fallback: T?, merge: (T, T?) -> T): OptionRules<T> {
        val effective = options?.let { merge(it, fallback) } ?: fallback
        if (effective === options && children.isEmpty()) return this
        return OptionRules(
            effective,
            children.mapValues { (_, child) ->
                child.withInherited(effective, merge)
            },
        )
    }

    fun resolve(itemId: String, optionId: String? = null): T? {
        val item = children[itemId] ?: return options
        return if (optionId == null) item.options
        else item.children[optionId]?.options ?: item.options
    }

    fun over(parent: OptionRules<T>, merge: (T, T?) -> T): OptionRules<T> =
        OptionRules(
            options?.let { merge(it, parent.options) } ?: parent.options,
            children.over(parent.children, merge),
        )
}

private fun <K, T> Map<K, OptionRules<T>>.over(
    parent: Map<K, OptionRules<T>>,
    merge: (T, T?) -> T,
): Map<K, OptionRules<T>> {
    if (isEmpty()) return parent
    if (parent.isEmpty()) return this
    val result = parent.toMutableMap()
    for ((key, rule) in this) {
        result[key] = parent[key]?.let { rule.over(it, merge) } ?: rule
    }
    return result
}

private fun preferCategory(
    options: SettingsCategoryOptions,
    fallback: SettingsCategoryOptions?,
): SettingsCategoryOptions = if (options.titleModifier != null) options else fallback ?: options

internal class RowOptions(override val row: SettingsListItemOptions) : SettingsItemOptions

internal class CustomOptions(
    override val row: SettingsListItemOptions?,
    val editor: UntypedCustomSettingsEditor?,
) : SettingsItemOptions

private fun SettingsItemOptions.withFallback(fallback: SettingsItemOptions?): SettingsItemOptions {
    if (fallback == null) return this
    val row = row?.withFallback(fallback.row) ?: fallback.row
    return when (this) {
        is RowOptions -> RowOptions(checkNotNull(row))
        is SettingsSwitchOptions ->
            SettingsSwitchOptions(
                row,
                switchColors ?: (fallback as? SettingsSwitchOptions)?.switchColors,
            )
        is SettingsNumericOptions -> withNumericFallback(fallback as? SettingsNumericOptions, row)
        is SettingsNumberRangeOptions -> {
            val other = fallback as? SettingsNumberRangeOptions
            SettingsNumberRangeOptions(
                row = row,
                start = mergeNumberInput(start, other?.start),
                end = mergeNumberInput(end, other?.end),
                sliderCommitMode = sliderCommitMode ?: other?.sliderCommitMode,
                // Resolve the shared control before inherited endpoint colors can obscure this
                // rule.
                sharedSliderColors =
                    resolvedSharedSliderColors ?: other?.resolvedSharedSliderColors,
            )
        }
        is SettingsTextOptions ->
            SettingsTextOptions(
                row,
                textFieldColors ?: (fallback as? SettingsTextOptions)?.textFieldColors,
            )
        is CustomOptions -> CustomOptions(row, editor ?: (fallback as? CustomOptions)?.editor)
    }
}

private fun SettingsNumericOptions.asRangeOptions(): SettingsNumberRangeOptions =
    SettingsNumberRangeOptions(row, input, input, sliderCommitMode)

private fun SettingsNumericOptions.withNumericFallback(
    fallback: SettingsNumericOptions?,
    mergedRow: SettingsListItemOptions? = row?.withFallback(fallback?.row) ?: fallback?.row,
): SettingsNumericOptions {
    if (fallback == null && mergedRow === row) return this
    return SettingsNumericOptions(
        row = mergedRow,
        input = mergeNumberInput(input, fallback?.input),
        sliderCommitMode = sliderCommitMode ?: fallback?.sliderCommitMode,
    )
}

private fun mergeNumberInput(
    options: SettingsNumberInputOptions?,
    fallback: SettingsNumberInputOptions?,
): SettingsNumberInputOptions? =
    when {
        options == null -> fallback
        fallback == null || options === fallback -> options
        else ->
            SettingsNumberInputOptions(
                options.sliderColors ?: fallback.sliderColors,
                options.textFieldColors ?: fallback.textFieldColors,
            )
    }

private fun SettingsListItemOptions.withFallback(
    fallback: SettingsListItemOptions?,
): SettingsListItemOptions =
    if (fallback == null) this
    else
        SettingsListItemOptions(
            shapes ?: fallback.shapes,
            colors ?: fallback.colors,
            contentPadding ?: fallback.contentPadding,
            verticalAlignment ?: fallback.verticalAlignment,
            elevation ?: fallback.elevation,
        )

private fun SettingsSelectorOptionOptions.withFallback(
    fallback: SettingsSelectorOptionOptions?,
): SettingsSelectorOptionOptions =
    if (fallback == null) this
    else
        SettingsSelectorOptionOptions(
            row?.withFallback(fallback.row) ?: fallback.row,
            radioButtonColors ?: fallback.radioButtonColors,
        )

private fun SettingsMultiSelectorOptionOptions.withFallback(
    fallback: SettingsMultiSelectorOptionOptions?,
): SettingsMultiSelectorOptionOptions =
    if (fallback == null) this
    else
        SettingsMultiSelectorOptionOptions(
            row?.withFallback(fallback.row) ?: fallback.row,
            checkboxColors ?: fallback.checkboxColors,
        )
