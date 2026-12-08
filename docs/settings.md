# Settings models and editors

## Define a tree independently of UI

`settings-page-core` models settings without Compose or Material. A `SettingsTree` supplies items;
optional `SettingsPersistence` supplies persistence status/retry. `SettingsStoreDescriber` combines
both for generated store-backed descriptions. A handwritten tree can expose dynamic items,
options, visibility, and numeric bounds. Observable getters make those changes visible to UI.
`CompositeSettingsTree` combines generated and handwritten sources while retaining their sources.

`Resource<T>` labels keep the tree toolkit-independent. Use `composeResource { … }` to resolve
localized strings and painters in the renderer’s composition. See the
[resource boundaries](architecture.md#resources) and the
[demo resource adapters](../modules/demo/src/commonMain/kotlin/DemoStrings.kt).

Source: [tree and item contracts](../modules/settings-page-core/src/commonMain/kotlin/Settings.kt).
Example: [handwritten demo tree](../modules/demo/src/commonMain/kotlin/ManualSettingsTree.kt).

## Generate editable descriptions

Annotate a data class with `@SettingsStore` and readable primary-constructor properties with
`@SettingsItem`. Both `val` and `var` work. An accessible `copy` function is required for immutable
updates, including category properties and fields inside sealed choices. Body/computed properties
cannot serve as generated editable fields; diagnostics identify the original property.

The processor creates `<Model>Describer` and `MutableStore<Model>.settingsDescriber()`. Keep the
resulting describer instance stable while the page is displayed. Apply KSP to every platform
compilation that references generated declarations (for example `kspJvm` and `kspJs`), or follow the
repository demo's common-metadata generation wiring when generating shared source.

`SettingsResetMode.None` is the default. `Menu` generates a fresh model's default for each item and
requires an accessible no-argument model constructor. Material rows expose reset by long press or
secondary click only for eligible visible, enabled items.

Sources: [annotations](../modules/settings-page-core/src/commonMain/kotlin/annotation/Annotation.kt),
[property validation](../modules/settings-page-processor/src/main/kotlin/EditableSettingsProperty.kt), and
[generation](../modules/settings-page-processor/src/main/kotlin/SettingsStoreFileGenerator.kt).

## Mount the page inside the application theme and host

Keep the generated describer stable and mount the page inside an Expressive theme and an
`OverlayHost`.

```kotlin
@Composable
fun ProfileSettingsPage(store: MutableStore<ExampleSettingsStore>) {
    val describer = remember(store) { store.settingsDescriber() }
    val overlayState = remember { OverlayHostState() }
    MaterialExpressiveTheme {
        OverlayHost(overlayState) {
            SettingsPage(describer)
        }
    }
}
```

For a generated custom item, define a key object such as
`object AccentRendererKey : CustomSettingsKey<Accent>("accent")` and annotate the property with
`@CustomSettingsItem<Accent>(AccentRendererKey::class)` alongside `@SettingsItem`. A handwritten
custom item exposes the same key as its `rendererKey`. Register the key with
`SettingsPresentation.Builder.custom`. The editor receives the typed draft. Pass an item ID to
target a single setting that uses the key.

```kotlin
val presentation = remember {
    SettingsPresentation {
        custom(
            AccentRendererKey,
            SettingsCustomOptions(
                editor = { _, draft, change -> AccentPicker(draft, onChange = change) },
            ),
        )
    }
}

SettingsPage(describer, presentation = presentation)
```

The key instance determines which registration applies. Its ID is used in missing-editor
diagnostics. See the [demo's accent editor](../modules/demo/src/commonMain/kotlin/DemoPages.kt).

`SettingsPage` draws Material segmented rows and category headings in a grouped lazy list.
Use `groupSpacing` to set the distance between sections. By default, each row stays in place when
its editor opens with the ordinary `OverlayDialog` transition. Provide
`LocalSharedElementTransitionsEnabled` with a value of `true` to pair rows and editors by stable item
ID through `OverlayHost`. Reduced motion keeps the ordinary transition.

Switch rows retain their checked state and interaction semantics while the settings renderer
removes the selected container, content, and shape treatment by default. Set row shapes and colors
independently to override those defaults. Explicit shapes apply to the whole row, including its
outline at a group edge.

## Customize item appearance

Pass a `SettingsPresentation` to a page, standalone row, or editor. To share it across a subtree,
wrap the content in `ProvideSettingsPresentation`. Use the stable item ID from the settings tree
to override a single item.

Each field inherits independently. Item rules take precedence over type rules. Type rules take
precedence over shared defaults such as `numbers` and `choiceRows`, then `allRows` and the
renderer defaults. For custom items, key-specific defaults take precedence over `customRows`.

At equal specificity, the explicit argument takes precedence over the nearest provider, followed
by outer providers. Within one configuration, the last value set for a field on the same target
wins. Omitted fields and fields set to `null` inherit.

This example sets shared padding and switch colors for the subtree. The page overrides the row
colors for one switch and the commit timing for one numeric setting.

```kotlin
val switchColors = SwitchDefaults.colors()
val notificationColors = ListItemDefaults.segmentedColors(
    containerColor = MaterialTheme.colorScheme.secondaryContainer,
)
val appPresentation = remember(switchColors) {
    SettingsPresentation {
        allRows(SettingsListItemOptions(contentPadding = PaddingValues(16.dp)))
        switch(SettingsSwitchOptions(switchColors = switchColors))
    }
}
val pagePresentation = remember(notificationColors) {
    SettingsPresentation {
        switch(
            SettingsSwitchOptions(row = SettingsListItemOptions(colors = notificationColors)),
            itemId = "notifications",
        )
        singleNumber(
            SettingsNumericOptions(sliderCommitMode = SliderCommitMode.WhileDragging),
            itemId = "preview.scale",
        )
    }
}

ProvideSettingsPresentation(appPresentation) {
    SettingsPage(describer, presentation = pagePresentation)
}
```

Use `numbers` with `SettingsNumericOptions` to share row appearance, slider timing, and input
colors across single numbers and both range endpoints. Use `sliders` to set only slider colors or
timing at that same level. A later call to either method updates the numeric fields it supplies.

Use `textFields` for the color default across built-in text editors and numeric entry fields.
These editors use state-based Expressive outlined fields with tonal colors by default. Numeric
rules can override the colors. Use `choiceRows` to share the row appearance between single-choice
and multiple-choice summaries. To use the Material 3 checkbox styling in multi-choice editors,
set `ComposeMaterial3Flags.isCheckboxStylingFixEnabled = true` before the app's first composition.

For range-specific options, pass `SettingsNumericOptions` to `numberRange` to style both
endpoints, or pass `SettingsNumberRangeOptions` with `start` and `end` to style them separately.
A shared range slider uses the color from the highest-priority rule that supplies one. Within
that rule, `sharedSliderColors` takes precedence over the start color, followed by the end color.

`allRows` applies to the settings list and standalone `SettingsRow`. Use `allEditorOptions` for
the option rows inside single-choice and multiple-choice editors. Use `radioOption` or
`checkboxOption` to configure the corresponding control and row, optionally targeting an
editor by `itemId` or an individual choice by both `itemId` and `optionId`. The exact option
takes precedence over the editor, then the control type and `allEditorOptions`.

This example sets the radio button color for one option in the theme editor.

```kotlin
val radioColors = RadioButtonDefaults.colors(
    selectedColor = MaterialTheme.colorScheme.tertiary,
)
val presentation = remember(radioColors) {
    SettingsPresentation {
        radioOption(
            SettingsSelectorOptionOptions(radioButtonColors = radioColors),
            itemId = "theme",
            optionId = "theme.dark",
        )
    }
}
```

Read theme values in composition and use them as keys when you remember the configuration.
An open editor applies configuration changes to the active item.

## Choose edit timing and numeric representation

Switches submit immediately. Sliders submit on gesture completion by default. Call
`sliders(commitMode = SliderCommitMode.WhileDragging)` to submit during dragging and keyboard
adjustment. Set `sliderCommitMode` in `SettingsNumericOptions` or `SettingsNumberRangeOptions`
to override the timing for a kind or item.

When `allowInput` is enabled, clicking the row opens precise input. Built-in modal editors keep
a draft until Save. Cancel, Back, and outside dismissal discard the draft. `SettingsEditSession`
exposes observable draft and validation state for custom renderers.

The commit path checks the model's built-in constraints first and returns a structured
`SettingsCommitResult.BuiltInIssue` on failure. For additional rules, return a `Resource<String>`
from `SettingsItem.Item.validate`. The commit result carries that resource as
`SettingsCommitResult.CustomIssue`, which Material resolves through `localizedMessage()`. Use
`composeResource` for application translations. A custom validator can also return a
`SettingsIssueResource` to reuse Material's built-in translations. Reading its `value` directly
returns the fixed fallback text.

For handwritten numeric items choose `NumberType.finiteInt`, `finiteLong`, `finiteFloat`,
`finiteDouble`, or the `input...` factories. Generated descriptions infer representation from the
property declaration. Numeric kind must be explicit because JS represents several Kotlin number
types as JavaScript numbers. Normalized slider values map through that descriptor.

Discrete stops must correspond to distinct, evenly spaced raw values on the target, with a maximum
of 4096 intervals. Selector/Wheel numeric hints currently render as a discrete Slider where valid,
or a NumberStepper otherwise, preserving model bounds and step validation.

Sources: [number validation](../modules/settings-page-core/src/commonMain/kotlin/SettingsNumbers.kt),
[slider mapping](../modules/settings-page-core/src/commonMain/kotlin/NumberSliderMapping.kt), and
[draft sessions](../modules/settings-page-compose/src/commonMain/kotlin/SettingsEditSession.kt).
Regressions: [numeric semantics](../modules/settings-page-core/src/commonTest/kotlin/SettingsNumbersTest.kt)
and [mapping](../modules/settings-page-core/src/commonTest/kotlin/NumberSliderMappingTest.kt).

## Own error presentation and recovery

UI adapters use `SettingsCommit.tryCommit()` and its draft/reset variants. Validation and local
write acceptance are distinct from durable saving. `SettingsPage`, `SettingsRow`, and public
editors report structured `SettingsPresentationError` values through `onError`; they do not display errors
automatically. With no callback those notifications are ignored.

Read/write failures retain `SettingsSource` and the original Throwable. Edit/configuration failures
identify the item. Persistence callbacks occur once per observed status transition; failed user
actions report per action. Retry a failed write with `error.source.persistence?.retrySave()`;
replace a host after a failed read as described in [persistence](persistence.md).

`localizedMessage()` is an optional composable helper for application-owned UI. It translates
validation text and excludes persistence exception messages. Built-in labels include English and
Simplified Chinese; override `SettingsPageLabels` to customize them.

```kotlin
var error by remember { mutableStateOf<SettingsPresentationError?>(null) }
Column {
    SettingsPage(describer, onError = { error = it })
    error?.let { Text(it.localizedMessage()) }
}
```

The reusable row, item editor, number/range editor, and stepper accept a root `Modifier`. Settings
pages, rows, and item editors also accept an overriding `itemOptions`. Action callbacks precede
optional arguments; use named arguments for callbacks and modifiers.

Sources: [structured errors](../modules/settings-page-compose/src/commonMain/kotlin/SettingsPresentationError.kt)
and [commit path](../modules/settings-page-core/src/commonMain/kotlin/SettingsCommit.kt).
Regressions: [commit validation](../modules/settings-page-core/src/commonTest/kotlin/SettingsCommitTest.kt)
and [Material editors](../modules/settings-page-material/src/composeTest/kotlin/SettingsPageInteractionTest.kt).

## Persistence adapter and custom renderers

Store-bound generated descriptors require an explicit dependency on `settings-page-datastore`.
The adapter maps `StoreStatus` to the settings-owned `SettingsPersistenceStatus` without launching
another collector. The settings model and Material renderer do not depend on DataStore.
Structured editor failures live in `settings-page-compose` as `SettingsPresentationError`; Material
localization remains a renderer extension. See [extension contracts](extension-contracts.md).

For generated settings without DataStore, use `@SettingsStore(bindDataStore = false)` and pass a
`SettingsModel<T>` implementation to the generated descriptor. The model supplies its current value
and atomic update function; the generated tree has no persistence status or retry binding. The
annotation defaults to the existing DataStore-bound generation path. This option does not change
local commit or default-reset semantics.
