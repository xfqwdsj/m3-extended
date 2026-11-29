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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import top.ltfan.m3x.settingspage.SettingsItem.Item.Custom
import top.ltfan.m3x.settingspage.SliderCommitMode

/** A type-specific settings presentation configuration. */
@Immutable
public sealed interface SettingsItemOptions {
    /** The common row appearance, or `null` to inherit the row appearance. */
    public val row: SettingsListItemOptions?
}

/**
 * A typed editor for an application-rendered custom setting.
 *
 * ### Contract
 * - `item` is the custom item whose [Custom.rendererKey] selected this editor.
 * - `draft` is the current uncommitted value of type [T].
 * - `onDraftChange` updates the session draft.
 * - [SettingsPage] supplies Save, Cancel, Back, and outside dismissal when it hosts the editor.
 *
 * @param T the custom setting value type
 */
public typealias CustomSettingsEditor<T> =
    @Composable
    (
        item: Custom<T>,
        draft: T,
        onDraftChange: (T) -> Unit,
    ) -> Unit

internal typealias UntypedCustomSettingsEditor =
    @Composable
    (
        item: Custom<*>,
        draft: Any?,
        onDraftChange: (Any?) -> Unit,
    ) -> Unit

/**
 * Material list-item parameters shared by every settings row.
 *
 * Each property inherits independently through [SettingsPresentation]. Page rows and editor options
 * derive their default shapes from their position. Switch rows use their resting shape and colors
 * when checked by default. The resolved configuration is shared by a row's sizing and visible
 * compositions.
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
    public val titleModifier: Modifier? = null,
)

/**
 * Presentation options for a switch row.
 *
 * @property row shared list-item appearance
 * @property switchColors optional colors for the trailing Material switch
 */
@Immutable
public class SettingsSwitchOptions(
    public override val row: SettingsListItemOptions? = null,
    public val switchColors: SwitchColors? = null,
) : SettingsItemOptions

/**
 * Presentation options for one radio-button option.
 *
 * @property row shared list-item appearance
 * @property radioButtonColors optional trailing radio-button colors
 */
@Immutable
public class SettingsSelectorOptionOptions(
    public val row: SettingsListItemOptions? = null,
    public val radioButtonColors: RadioButtonColors? = null,
)

/**
 * Presentation options for one checkbox option.
 *
 * @property row shared list-item appearance
 * @property checkboxColors optional trailing checkbox colors
 */
@Immutable
public class SettingsMultiSelectorOptionOptions(
    public val row: SettingsListItemOptions? = null,
    public val checkboxColors: CheckboxColors? = null,
)

/**
 * Appearance shared by a single numeric input and either endpoint of a numeric range.
 *
 * @property sliderColors colors for the inline slider
 * @property textFieldColors colors for the precise-input text field
 */
@Immutable
public class SettingsNumberInputOptions(
    public val sliderColors: SliderColors? = null,
    public val textFieldColors: TextFieldColors? = null,
)

/**
 * Shared numeric presentation. A range uses [input] for both endpoints when configured through
 * [SettingsPresentation.Builder.numbers] or the symmetric
 * [SettingsPresentation.Builder.numberRange] overload.
 *
 * @property row shared list-item appearance
 * @property input appearance for slider and precise input controls
 * @property sliderCommitMode slider timing. The renderer defaults to [SliderCommitMode.OnRelease].
 */
@Immutable
public class SettingsNumericOptions(
    public override val row: SettingsListItemOptions? = null,
    public val input: SettingsNumberInputOptions? = null,
    public val sliderCommitMode: SliderCommitMode? = null,
) : SettingsItemOptions

/**
 * Presentation for a numeric range with independent endpoint options.
 *
 * When a range renders a single slider, color resolution uses the highest-priority rule supplying a
 * slider color. Within that declaration, [sharedSliderColors] wins, followed by the slider colors
 * in [start] and [end]. Separate sliders use their endpoint colors.
 *
 * @property row shared list-item appearance
 * @property start appearance for the start endpoint
 * @property end appearance for the end endpoint
 * @property sliderCommitMode the commit timing for the whole range
 * @property sharedSliderColors colors for a single slider controlling both endpoints
 */
@Immutable
public class SettingsNumberRangeOptions(
    public override val row: SettingsListItemOptions? = null,
    public val start: SettingsNumberInputOptions? = null,
    public val end: SettingsNumberInputOptions? = null,
    public val sliderCommitMode: SliderCommitMode? = null,
    public val sharedSliderColors: SliderColors? = null,
) : SettingsItemOptions {
    internal val resolvedSharedSliderColors: SliderColors?
        get() = sharedSliderColors ?: start?.sliderColors ?: end?.sliderColors
}

/**
 * Presentation options for a text row and its editor.
 *
 * @property row shared list-item appearance
 * @property textFieldColors optional precise-input colors
 */
@Immutable
public class SettingsTextOptions(
    public override val row: SettingsListItemOptions? = null,
    public val textFieldColors: TextFieldColors? = null,
) : SettingsItemOptions

/**
 * Presentation options and optional editor for an application-rendered custom item.
 *
 * @property row shared list-item appearance
 * @property editor typed draft editor, or `null` to inherit an editor
 * @param T the custom setting value type
 */
@Immutable
public class SettingsCustomOptions<T>(
    public val row: SettingsListItemOptions? = null,
    public val editor: CustomSettingsEditor<T>? = null,
) {
    internal val untypedEditor: UntypedCustomSettingsEditor? = editor?.let { typedEditor ->
        { item, draft, onDraftChange ->
            @Suppress("UNCHECKED_CAST") val typedItem = item as Custom<T>
            @Suppress("UNCHECKED_CAST") val typedDraft = draft as T
            typedEditor(typedItem, typedDraft) { next -> onDraftChange(next) }
        }
    }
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
