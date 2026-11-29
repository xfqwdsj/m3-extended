package top.ltfan.m3x.settingspage.material

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.CheckboxColors
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemElevation
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.RadioButtonColors
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import top.ltfan.m3x.settingspage.CustomSettingsKey
import top.ltfan.m3x.settingspage.SettingsItem
import top.ltfan.m3x.settingspage.SettingsValue
import top.ltfan.m3x.settingspage.SliderCommitMode

/**
 * Resolves type-specific presentation options for settings items.
 *
 * ### Dispatch
 * - Each method receives the actual item visible in the current tree.
 * - Returning `null` selects the settings renderer defaults.
 * - Selector callbacks keep the option's `SettingsValue<T>` type.
 * - [customItems] resolves custom options and editors through the item's typed key.
 *
 * ### Stability
 * Keep provider instances stable while a settings page is displayed. Methods are composable and may
 * read observable state when an application intentionally changes item configuration at runtime.
 */
@Stable
public interface SettingsItemOptionsProvider {
    /** Returns options for a category heading, or `null` to use the default heading. */
    @Composable public fun category(item: SettingsItem.Category): SettingsCategoryOptions? = null

    /** Returns options for a switch row, or `null` to use the default switch row. */
    @Composable public fun switch(item: SettingsItem.Item.Switch): SettingsSwitchOptions? = null

    /** Returns options for a single-selector row and its editor, or `null` to use the defaults. */
    @Composable
    public fun <T> selector(item: SettingsItem.Item.Selector<T>): SettingsSelectorOptions<T>? = null

    /** Returns options for a multi-selector row and its editor, or `null` to use the defaults. */
    @Composable
    public fun <T> multiSelector(
        item: SettingsItem.Item.MultiSelector<T>,
    ): SettingsMultiSelectorOptions<T>? = null

    /** Returns options for a numeric row and its editor, or `null` to use the defaults. */
    @Composable
    public fun <T : Number> singleNumber(
        item: SettingsItem.Item.SingleNumber<T>,
    ): SettingsSingleNumberOptions<T>? = null

    /** Returns options for a numeric range row and its editor, or `null` to use the defaults. */
    @Composable
    public fun <T : Number> numberRange(
        item: SettingsItem.Item.NumberRange<T>,
    ): SettingsNumberRangeOptions<T>? = null

    /** Returns options for a text row and its editor, or `null` to use the defaults. */
    @Composable public fun text(item: SettingsItem.Item.Text): SettingsTextOptions? = null

    /** Custom item registrations for this provider. */
    public val customItems: SettingsCustomOptionsRegistry
        get() = SettingsCustomOptionsRegistry.Empty
}

/**
 * Registers presentation options for application-defined setting types.
 *
 * ### Resolution
 * - Register the same [CustomSettingsKey] instance exposed by the model's custom item.
 * - The options callback receives the actual item with the key's value type.
 * - Returning `null` uses the default row appearance and leaves the item without an editor.
 * - Each key can be registered once. Keep the registry across recompositions and read observable
 *   presentation state inside the options callback.
 */
@Stable
public class SettingsCustomOptionsRegistry(configure: Builder.() -> Unit) {
    private val registrations = Builder().apply(configure).registrations.toMap()

    public class Builder internal constructor() {
        internal val registrations =
            mutableMapOf<
                CustomSettingsKey<*>,
                @Composable
                (SettingsItem.Item.Custom<*>) -> SettingsCustomOptions<*>?,
            >()

        /**
         * Associates [key] with a composable [options] callback for its value type.
         *
         * @param T the value and draft type bound to [key]
         * @throws IllegalArgumentException if the key is already registered
         */
        public fun <T> register(
            key: CustomSettingsKey<T>,
            options: @Composable (SettingsItem.Item.Custom<T>) -> SettingsCustomOptions<T>?,
        ) {
            require(key !in registrations) { "Duplicate custom settings key: ${key.id}" }
            registrations[key] = { item ->
                if (item.rendererKey === key) {
                    @Suppress("UNCHECKED_CAST") options(item as SettingsItem.Item.Custom<T>)
                } else null
            }
        }
    }

    @Composable
    internal fun resolve(item: SettingsItem.Item.Custom<*>): SettingsCustomOptions<*>? =
        registrations[item.rendererKey]?.invoke(item)

    internal companion object {
        val Empty = SettingsCustomOptionsRegistry {}
    }
}

/**
 * An ambient settings item options provider.
 *
 * ### Precedence
 * 1. An explicit `itemOptions` argument.
 * 2. The nearest provided local value.
 * 3. Settings renderer defaults.
 *
 * Keep provided values stable. This local supplies a provider to a subtree and does not merge
 * individual callbacks from multiple providers.
 */
public val LocalSettingsItemOptionsProvider:
    ProvidableCompositionLocal<SettingsItemOptionsProvider?> =
    staticCompositionLocalOf {
        null
    }

/** A type-specific settings presentation configuration. */
@Immutable
public sealed interface SettingsItemOptions {
    /** The common row appearance, or `null` for options that only affect a category heading. */
    public val row: SettingsListItemOptions?
}

/**
 * A typed editor for an application-rendered custom setting.
 *
 * ### Contract
 * - `item` is the custom item whose [SettingsItem.Item.Custom.rendererKey] selected this editor.
 * - `draft` is the current uncommitted value of type [T].
 * - `onDraftChange` updates the session draft.
 * - [SettingsPage] supplies Save, Cancel, Back, and outside dismissal when it hosts the editor.
 *
 * @param T the custom setting value type
 */
public typealias CustomSettingsEditor<T> =
    @Composable
    (
        item: SettingsItem.Item.Custom<T>,
        draft: T,
        onDraftChange: (T) -> Unit,
    ) -> Unit

internal typealias UntypedCustomSettingsEditor =
    @Composable
    (
        item: SettingsItem.Item.Custom<*>,
        draft: Any?,
        onDraftChange: (Any?) -> Unit,
    ) -> Unit

/**
 * Material list-item parameters shared by every settings row.
 *
 * Each property falls back to the settings renderer default independently. Page rows and editor
 * options derive their default shapes from their position. Switch rows use their resting shape and
 * colors when checked by default. The resolved configuration is shared by a row's sizing and
 * visible compositions.
 *
 * @property shapes complete list-item shapes that replace the renderer's default shapes
 * @property colors list-item colors for normal, selected, disabled, and dragged states
 * @property contentPadding padding between the item surface and its content slots
 * @property verticalAlignment vertical alignment of the content slots
 * @property elevation normal and dragged elevation for the item surface
 */
@Immutable
public class SettingsListItemOptions(
    public val shapes: ListItemShapes? = null,
    public val colors: ListItemColors? = null,
    public val contentPadding: PaddingValues? = null,
    public val verticalAlignment: Alignment.Vertical? = null,
    public val elevation: ListItemElevation? = null,
)

/**
 * Presentation options for a category heading.
 *
 * @property titleModifier modifier applied to the heading content column
 */
@Immutable
public class SettingsCategoryOptions(
    public val titleModifier: Modifier = Modifier,
) : SettingsItemOptions {
    public override val row: SettingsListItemOptions? = null
}

/**
 * Presentation options for a switch row.
 *
 * @property row shared list-item appearance
 * @property switchColors optional colors for the trailing Material switch
 */
@Immutable
public class SettingsSwitchOptions(
    public override val row: SettingsListItemOptions = SettingsListItemOptions(),
    public val switchColors: SwitchColors? = null,
) : SettingsItemOptions

/**
 * Presentation options for a single-selector row and each option in its editor.
 *
 * @property row shared summary-row appearance
 * @property option resolves per-option appearance from the option's stable ID or typed value
 * @param T the selected value type
 */
@Immutable
public class SettingsSelectorOptions<T>(
    public override val row: SettingsListItemOptions = SettingsListItemOptions(),
    public val option: (@Composable (SettingsValue<T>) -> SettingsSelectorOptionOptions?)? = null,
) : SettingsItemOptions

/**
 * Presentation options for one radio-button option.
 *
 * @property row shared list-item appearance
 * @property radioButtonColors optional trailing radio-button colors
 */
@Immutable
public class SettingsSelectorOptionOptions(
    public val row: SettingsListItemOptions = SettingsListItemOptions(),
    public val radioButtonColors: RadioButtonColors? = null,
)

/**
 * Presentation options for a multi-selector row and each option in its editor.
 *
 * @property row shared summary-row appearance
 * @property option resolves per-option appearance from the option's stable ID or typed value
 * @param T the selected value type
 */
@Immutable
public class SettingsMultiSelectorOptions<T>(
    public override val row: SettingsListItemOptions = SettingsListItemOptions(),
    public val option: (@Composable (SettingsValue<T>) -> SettingsMultiSelectorOptionOptions?)? =
        null,
) : SettingsItemOptions

/**
 * Presentation options for one checkbox option.
 *
 * @property row shared list-item appearance
 * @property checkboxColors optional trailing checkbox colors
 */
@Immutable
public class SettingsMultiSelectorOptionOptions(
    public val row: SettingsListItemOptions = SettingsListItemOptions(),
    public val checkboxColors: CheckboxColors? = null,
)

/**
 * Presentation options for a single numeric row and its editor.
 *
 * @property row shared list-item appearance
 * @property sliderColors optional inline slider colors
 * @property textFieldColors optional precise-input colors
 * @property sliderCommitMode slider timing, or `null` for [SliderCommitMode.OnRelease]
 * @param T the numeric value type
 */
@Immutable
public class SettingsSingleNumberOptions<T : Number>(
    public override val row: SettingsListItemOptions = SettingsListItemOptions(),
    public val sliderColors: SliderColors? = null,
    public val textFieldColors: TextFieldColors? = null,
    public val sliderCommitMode: SliderCommitMode? = null,
) : SettingsItemOptions

/**
 * Presentation options for a numeric range row and each bound of its editor.
 *
 * ### Slider colors
 * When both endpoints share a single range slider, the entire control uses [startSliderColors],
 * then [endSliderColors], then Material's default colors. Separate sliders use their respective
 * endpoint colors.
 *
 * @property row shared list-item appearance
 * @property startSliderColors colors for the start slider or the first choice for a shared slider
 * @property endSliderColors colors for the end slider or the fallback for a shared slider
 * @property startTextFieldColors colors for the start text field
 * @property endTextFieldColors colors for the end text field
 * @property sliderCommitMode slider timing, or `null` for [SliderCommitMode.OnRelease]
 * @param T the numeric value type
 */
@Immutable
public class SettingsNumberRangeOptions<T : Number>(
    public override val row: SettingsListItemOptions = SettingsListItemOptions(),
    public val startSliderColors: SliderColors? = null,
    public val endSliderColors: SliderColors? = null,
    public val startTextFieldColors: TextFieldColors? = null,
    public val endTextFieldColors: TextFieldColors? = null,
    public val sliderCommitMode: SliderCommitMode? = null,
) : SettingsItemOptions

/**
 * Presentation options for a text row and its editor.
 *
 * @property row shared list-item appearance
 * @property textFieldColors optional precise-input colors
 */
@Immutable
public class SettingsTextOptions(
    public override val row: SettingsListItemOptions = SettingsListItemOptions(),
    public val textFieldColors: TextFieldColors? = null,
) : SettingsItemOptions

/**
 * Presentation options and optional editor for an application-rendered custom item.
 *
 * @property row shared list-item appearance
 * @property editor typed draft editor, or `null` to report a missing custom editor
 * @param T the custom setting value type
 */
@Immutable
public class SettingsCustomOptions<T>(
    public override val row: SettingsListItemOptions = SettingsListItemOptions(),
    public val editor: CustomSettingsEditor<T>? = null,
) : SettingsItemOptions {
    internal val untypedEditor: UntypedCustomSettingsEditor? = editor?.let { typedEditor ->
        { item, draft, onDraftChange ->
            @Suppress("UNCHECKED_CAST") val typedItem = item as SettingsItem.Item.Custom<T>
            @Suppress("UNCHECKED_CAST") val typedDraft = draft as T
            typedEditor(typedItem, typedDraft) { next -> onDraftChange(next) }
        }
    }
}

@Composable
internal fun SettingsItemOptionsProvider.resolveSettingsItemOptions(
    item: SettingsItem.Item<*>,
): SettingsItemOptions? =
    when (item) {
        is Switch -> switch(item)
        is Selector<*> -> selector(item)
        is MultiSelector<*> -> multiSelector(item)
        is SingleNumber<*> -> singleNumber(item)
        is NumberRange<*> -> numberRange(item)
        is Text -> text(item)
        is Custom<*> -> customItems.resolve(item)
    }

@Composable
internal fun ListItemShapes.settingsSwitchShapes(): ListItemShapes =
    remember(this) { copy(selectedShape = shape) }

/** The shared segmented colors for setting switches with no selected-state appearance. */
@Composable
internal fun rememberSettingsSwitchRowColors(): ListItemColors {
    val colors = ListItemDefaults.segmentedColors()
    return remember(colors) { colors.settingsSwitchRowColors() }
}

/** Shares switch colors across page rows and fills the cache when a row first needs them. */
internal class SettingsSwitchRowColorsCache {
    private var cached: Pair<ListItemColors, ListItemColors>? = null

    fun resolve(colors: ListItemColors): ListItemColors =
        cached?.takeIf { colors == it.first }?.second
            ?: colors.settingsSwitchRowColors().also {
                cached = colors to it
            }
}

private fun ListItemColors.settingsSwitchRowColors(): ListItemColors =
    copy(
        selectedContainerColor = containerColor,
        selectedContentColor = contentColor,
        selectedLeadingContentColor = leadingContentColor,
        selectedTrailingContentColor = trailingContentColor,
        selectedOverlineContentColor = overlineContentColor,
        selectedSupportingContentColor = supportingContentColor,
    )
