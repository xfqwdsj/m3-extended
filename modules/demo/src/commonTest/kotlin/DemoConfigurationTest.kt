package top.ltfan.m3x.demo

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import top.ltfan.m3x.backdrop.AngleProfile
import top.ltfan.m3x.backdrop.ProgressiveBlurMode
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightEnvironment
import top.ltfan.m3x.backdrop.highlight.HighlightReflectionSampling
import top.ltfan.m3x.backdrop.highlight.HighlightSdfBackend
import top.ltfan.m3x.backdrop.highlight.HighlightSdfMode
import top.ltfan.m3x.backdrop.highlight.HighlightSdfSettings
import top.ltfan.m3x.compose.ui.accessibility.AccessibilityPreference
import top.ltfan.m3x.compose.ui.accessibility.AccessibilityPreferences
import top.ltfan.m3x.datastore.compose.storeHost
import top.ltfan.m3x.material.backdrop.BackdropPresets
import top.ltfan.m3x.material.backdrop.theme.BackdropAdaptation
import top.ltfan.m3x.overlay.DefaultSharedElementTransitionsEnabled
import top.ltfan.m3x.settingspage.SettingsCommit
import top.ltfan.m3x.settingspage.SettingsCommitResult
import top.ltfan.m3x.settingspage.SettingsItem
import top.ltfan.math.degrees

@OptIn(ExperimentalCoroutinesApi::class)
class DemoConfigurationTest {
    @Test
    fun diffusionRoundTripsAndOnlyAffectsGlass() {
        val codec = DemoJsonCodec.create(DemoPreferences.serializer())
        val prefs = DemoPreferences()
        assertEquals(.5f, prefs.appearance.glassDiffusion)
        val custom = prefs.copy(appearance = prefs.appearance.copy(glassDiffusion = .23f))
        val restored = codec.decode(codec.encode(custom))
        assertEquals(custom, restored)
        assertEquals(.23f, restored.themeBackdrop().panel.style.blurFill!!.invoke().normal)
        assertSame(
            BackdropPresets.MaterialBlur,
            custom
                .copy(appearance = custom.appearance.copy(preset = MaterialPreset.Blur))
                .themeBackdrop(),
        )
    }

    @Test
    fun progressiveSettingsPreserveLegacyPreferencesAndRoundTripThroughTheExistingCodec() {
        val codec = DemoJsonCodec.create(DemoPreferences.serializer())
        val old = codec.decode("""{"effects":{"blur":false}}""".encodeToByteArray())
        assertFalse(old.effects.blur)
        assertEquals(ProgressiveBlurMode.Auto, old.effects.progressiveBlurMode())
        assertEquals(8, old.effects.layeredBlurLevels)
        val changed =
            old.copy(effects = old.effects.copy(progressiveBlur = DemoProgressiveBlurMode.Full))
        val restored = codec.decode(codec.encode(changed))
        assertEquals(changed, restored)
        assertEquals(ProgressiveBlurMode.Full, restored.effects.progressiveBlurMode())
        assertFalse(restored.effects.blur)
    }

    @Test
    fun generatedProgressiveSettingsCommitPersistAndRestoreDefaults() = runTest {
        val disk = mutableMapOf<String, String>()
        val file = DemoStoreFile(disk::get) { key, value -> disk[key] = value }
        val host = storeHost(backgroundScope, file)
        val store = host.mutable(DemoPreferencesStore)
        store.awaitInitialized()
        val category =
            store.settingsDescriber().items.first { it.id == "effects" } as SettingsItem.Category
        val mode =
            category.children.first { it.id == "effects.progressiveBlur" }
                as SettingsItem.Item.Selector<*>
        val levels =
            category.children.first { it.id == "effects.layeredBlurLevels" }
                as SettingsItem.Item.SingleNumber<*>
        assertEquals(DemoProgressiveBlurMode.entries, mode.options.map { it.value })
        assertEquals(
            SettingsCommitResult.AcceptedLocally,
            SettingsCommit.tryCommitDraft(
                mode,
                mode.options.single { it.value == DemoProgressiveBlurMode.Layered },
            ),
        )
        assertEquals(
            SettingsCommitResult.AcceptedLocally,
            SettingsCommit.tryCommitDraft(levels, 12),
        )
        runCurrent()
        assertEquals(ProgressiveBlurMode.Layered(12), store.value.effects.progressiveBlurMode())
        host.closeAndJoin()
        val reopened = storeHost(backgroundScope, file)
        val restored = reopened.mutable(DemoPreferencesStore)
        restored.awaitInitialized()
        assertEquals(ProgressiveBlurMode.Layered(12), restored.value.effects.progressiveBlurMode())
        val restoredCategory =
            restored.settingsDescriber().items.first { it.id == "effects" } as SettingsItem.Category
        for (id in listOf("effects.progressiveBlur", "effects.layeredBlurLevels")) {
            assertEquals(
                SettingsCommitResult.AcceptedLocally,
                SettingsCommit.tryRestoreDefault(
                    restoredCategory.children.first { it.id == id } as SettingsItem.Item<*>,
                ),
            )
        }
        runCurrent()
        assertEquals(ProgressiveBlurMode.Auto, restored.value.effects.progressiveBlurMode())
        assertEquals(8, restored.value.effects.layeredBlurLevels)
        reopened.closeAndJoin()
    }

    @Test
    fun contourSdfSettingsUseDefaultsForOldPreferencesAndPersistBothSelections() = runTest {
        val codec = DemoJsonCodec.create(DemoPreferences.serializer())
        val old = codec.decode("""{"effects":{"blur":false}}""".encodeToByteArray())
        assertEquals(HighlightSdfSettings(), old.effects.highlightSdfSettings())

        val disk = mutableMapOf<String, String>()
        val file = DemoStoreFile(disk::get) { key, value -> disk[key] = value }
        val host = storeHost(backgroundScope, file)
        val store = host.mutable(DemoPreferencesStore)
        store.awaitInitialized()
        val category =
            store.settingsDescriber().items.first { it.id == "effects" } as SettingsItem.Category
        val selections =
            mapOf<String, Any>(
                "effects.highlightSdfMode" to DemoHighlightSdfMode.Progressive,
                "effects.highlightSdfBackend" to DemoHighlightSdfBackend.Gpu,
            )
        for ([id, value] in selections) {
            val setting = category.children.first { it.id == id } as SettingsItem.Item.Selector<*>
            assertEquals(
                SettingsCommitResult.AcceptedLocally,
                SettingsCommit.tryCommitDraft(
                    setting,
                    setting.options.single { it.value == value },
                ),
            )
        }
        runCurrent()
        host.closeAndJoin()
        val reopened = storeHost(backgroundScope, file)
        try {
            val restored = reopened.mutable(DemoPreferencesStore)
            restored.awaitInitialized()
            assertEquals(
                HighlightSdfSettings(HighlightSdfMode.Progressive, HighlightSdfBackend.Gpu),
                restored.value.effects.highlightSdfSettings(),
            )
        } finally {
            reopened.closeAndJoin()
        }
    }

    @Test
    fun accessibilityChoicesDefaultToSystemAndMapAndSerializeAsThreeStates() {
        assertEquals(DemoPreferences.Accessibility(), DemoPreferences().accessibility)
        val prefs =
            DemoPreferences(
                accessibility =
                    DemoPreferences.Accessibility(
                        reduceTransparency = AccessibilityMode.System,
                        increaseContrast = AccessibilityMode.Enabled,
                        reduceMotion = AccessibilityMode.Disabled,
                    ),
            )
        assertEquals(
            AccessibilityPreferences(
                AccessibilityPreference.System,
                AccessibilityPreference.Enabled,
                AccessibilityPreference.Disabled,
            ),
            prefs.themeAccessibility(),
        )
        assertSame(BackdropPresets.liquidGlass(), prefs.themeBackdrop())
        for (mode in AccessibilityMode.entries) {
            assertEquals(mode, Json.decodeFromString(Json.encodeToString(mode)))
        }
    }

    @Test
    fun persistedBackgroundChoicesDecodeIntoTheTwoCurrentOptions() {
        for (value in listOf("Light", "Dark", "Text", "Theme")) {
            assertEquals(
                PreviewBackground.Theme,
                Json.decodeFromString<PreviewBackground>("\"$value\""),
            )
        }
        assertEquals(
            PreviewBackground.Artwork,
            Json.decodeFromString<PreviewBackground>("\"Artwork\""),
        )
        assertEquals(2, PreviewBackground.entries.size)
    }

    @Test
    fun themePreservesPresetHighlightsWithHdrInteractionLighting() {
        (val control, val panel, val inversePanel, val lighting) =
            DemoPreferences().themeBackdrop(interactionHdr = true)
        assertEquals(demoHdrWhite(DemoBackdropDefaults.HDR_WHITE_INTENSITY), lighting.color)
        for (material in listOf(control, panel, inversePanel)) {
            assertEquals(
                Highlight.KeyFill(includeDiffuse = true),
                material.style.highlight!!.invoke(),
            )
        }
    }

    @Test
    fun labHighlightUsesTheConfiguredLight() {
        val gain = .2f
        val edge = LabParameters.Edge(highlightLightIntensity = gain)
        val contour =
            LabParameters(edge = edge).material().style.highlight!!.invoke() as Highlight.Contour
        assertEquals(gain, contour.lights.first().color.alpha, .002f)
        val basic =
            LabParameters(edge = edge.copy(highlightType = DemoHighlightType.Basic))
                .material()
                .style
                .highlight!!
                .invoke() as Highlight.Basic
        assertEquals(gain, basic.colorGain)
    }

    @Test
    fun labEnvironmentAndSamplingSelectionsRoundTripAndMapToTheHighlightApi() {
        val codec = DemoJsonCodec.create(LabParameters.serializer())
        val old = codec.decode("""{"edge":{"highlightHeight":3.0}}""".encodeToByteArray())
        assertEquals(DemoHighlightEnvironment.None, old.edge.highlightEnvironment)
        assertEquals(DemoHighlightReflectionSampling.Projected, old.edge.highlightSampling)
        for ([environment, expectedEnvironment] in
            listOf(
                DemoHighlightEnvironment.None to HighlightEnvironment.None,
                DemoHighlightEnvironment.Plane to HighlightEnvironment.Plane,
                DemoHighlightEnvironment.ParallelLightBand to
                    HighlightEnvironment.ParallelLightBand,
            )) {
            for ([sampling, expectedSampling] in
                listOf(
                    DemoHighlightReflectionSampling.Projected to
                        HighlightReflectionSampling.Projected,
                    DemoHighlightReflectionSampling.Integrated to
                        HighlightReflectionSampling.Integrated,
                )) {
                val configured =
                    old.copy(
                        edge =
                            old.edge.copy(
                                highlightEnvironment = environment,
                                highlightSampling = sampling,
                            ),
                    )
                val restored = codec.decode(codec.encode(configured))
                assertEquals(configured, restored)
                val highlight = restored.material().style.highlight!!.invoke() as Highlight.Contour
                assertEquals(expectedEnvironment, highlight.environment)
                assertEquals(expectedSampling, highlight.sampling)
            }
        }
    }

    @Test
    fun defaultAppearancePreservesPresetAndAllEffectSwitches() {
        val prefs = DemoPreferences()
        assertSame(BackdropPresets.liquidGlass(), prefs.themeBackdrop())
        assertTrue(prefs.effects.blur && prefs.effects.lens && prefs.effects.vibrancy)
        assertTrue(prefs.effects.highlight && prefs.effects.shadow && prefs.effects.innerShadow)
        assertFalse(prefs.effects.adaptation)
        assertTrue(prefs.effects.interaction)
        assertEquals(
            DefaultSharedElementTransitionsEnabled,
            prefs.effects.sharedElementTransitions,
        )
        for ([preset, theme] in
            listOf(
                MaterialPreset.Blur to BackdropPresets.MaterialBlur,
            )) {
            assertSame(
                theme,
                prefs.copy(appearance = prefs.appearance.copy(preset = preset)).themeBackdrop(),
            )
        }
    }

    @Test
    fun labAdaptationIsFixedByDefaultAndCanBeEnabled() {
        val lab = LabParameters()
        assertEquals(BackdropAdaptation.Fixed, lab.material().adaptation)
        assertEquals(
            BackdropAdaptation.Background,
            lab.copy(optics = lab.optics.copy(adaptive = true)).material().adaptation,
        )
    }

    @Test
    fun explicitAdaptationUsesBackgroundSampling() {
        val prefs = DemoPreferences()
        (
            val adaptedControl = control,
            val adaptedPanel = panel,
            val adaptedSurface = surface,
            val adaptedInversePanel = inversePanel) =
            prefs.copy(effects = prefs.effects.copy(adaptation = true)).themeBackdrop()
        assertEquals(BackdropAdaptation.Background, adaptedControl.adaptation)
        assertEquals(BackdropAdaptation.Background, adaptedPanel.adaptation)
        assertEquals(BackdropAdaptation.Fixed, adaptedSurface.adaptation)
        assertEquals(BackdropAdaptation.Fixed, adaptedInversePanel.adaptation)
        assertFalse(adaptedControl.adaptiveContentColor)
        (
            val foregroundControl = control,
            val foregroundPanel = panel,
            val foregroundSurface = surface,
            val foregroundInversePanel = inversePanel) =
            prefs
                .copy(effects = prefs.effects.copy(adaptation = true, adaptiveContentColor = true))
                .themeBackdrop()
        assertTrue(foregroundControl.adaptiveContentColor)
        assertTrue(foregroundPanel.adaptiveContentColor)
        assertFalse(foregroundSurface.adaptiveContentColor)
        assertFalse(foregroundInversePanel.adaptiveContentColor)
        val gated =
            prefs.copy(effects = prefs.effects.copy(adaptiveContentColor = true)).themeBackdrop()
        assertFalse(gated.control.adaptiveContentColor)
    }

    @Test
    fun customBlurRadiiAreOptInAndOverrideThemeRoles() {
        val prefs = DemoPreferences()
        for ([preset, theme] in
            listOf(
                MaterialPreset.LiquidGlass to BackdropPresets.liquidGlass(),
                MaterialPreset.Blur to BackdropPresets.MaterialBlur,
            )) {
            val selected = prefs.copy(appearance = prefs.appearance.copy(preset = preset))
            assertSame(theme, selected.themeBackdrop())
            (val control, val panel, val surface, val inversePanel, val scrollEdge) =
                selected.copy(effects = selected.effects.copy(interaction = false)).themeBackdrop()
            for ([original, changed] in
                listOf(
                    theme.panel to panel,
                    theme.control to control,
                    theme.inversePanel to inversePanel,
                )) {
                assertEquals(original.style.lens!!.invoke(), changed.style.lens!!.invoke())
                assertEquals(
                    original.style.highlight!!.invoke(),
                    changed.style.highlight!!.invoke(),
                )
                assertEquals(original.style.vibrancy!!.invoke(), changed.style.vibrancy!!.invoke())
            }
            assertEquals(
                theme.control.style.blur!!.invoke().radius,
                control.style.blur!!.invoke().radius,
            )
            assertEquals(
                theme.panel.style.blur!!.invoke().radius,
                panel.style.blur!!.invoke().radius,
            )
            assertEquals(
                theme.surface.style.blur!!.invoke().radius,
                surface.style.blur!!.invoke().radius,
            )
            assertEquals(
                theme.scrollEdge.style.blur!!.invoke().radius,
                scrollEdge.style.blur!!.invoke().radius,
            )
        }
        (val control, val panel, val inversePanel, val scrollEdge) =
            prefs
                .copy(
                    effects =
                        prefs.effects.copy(
                            customBlurRadii = true,
                            controlBlurRadiusDp = 7f,
                            panelBlurRadiusDp = 21f,
                            scrollEdgeBlurRadiusDp = 11f,
                        ),
                )
                .themeBackdrop()
        assertEquals(7.dp, control.style.blur!!.invoke().radius)
        assertEquals(21.dp, panel.style.blur!!.invoke().radius)
        assertEquals(21.dp, inversePanel.style.blur!!.invoke().radius)
        assertEquals(11.dp, scrollEdge.style.blur!!.invoke().radius)
    }

    @Test
    fun generatedVisualSettingsPersistAndLabRemainsIndependent() = runTest {
        val disk = mutableMapOf<String, String>()
        val file = DemoStoreFile(disk::get) { key, value -> disk[key] = value }
        val host = storeHost(backgroundScope, file)
        val appearance = host.mutable(DemoPreferencesStore)
        val lab = host.mutable(LabParametersStore)
        appearance.awaitInitialized()
        lab.awaitInitialized()
        val category =
            appearance.settingsDescriber().items.first { it.id == "effects" }
                as SettingsItem.Category
        val adaptation =
            category.children.first { it.id == "effects.adaptation" } as SettingsItem.Item.Switch
        val adaptiveContentColor =
            category.children.first { it.id == "effects.adaptiveContentColor" }
                as SettingsItem.Item.Switch
        val customBlurRadii =
            category.children.first { it.id == "effects.customBlurRadii" }
                as SettingsItem.Item.Switch
        val controlBlurRadius =
            category.children.first { it.id == "effects.controlBlurRadiusDp" }
                as SettingsItem.Item.SingleNumber<*>
        val panelBlurRadius =
            category.children.first { it.id == "effects.panelBlurRadiusDp" }
                as SettingsItem.Item.SingleNumber<*>
        val scrollEdgeBlurRadius =
            category.children.first { it.id == "effects.scrollEdgeBlurRadiusDp" }
                as SettingsItem.Item.SingleNumber<*>
        assertFalse(adaptiveContentColor.enabled)
        assertFalse(controlBlurRadius.enabled)
        assertFalse(panelBlurRadius.enabled)
        assertFalse(scrollEdgeBlurRadius.enabled)
        SettingsCommit.tryCommit(adaptation, true)
        runCurrent()
        assertTrue(adaptiveContentColor.enabled)
        SettingsCommit.tryCommit(adaptiveContentColor, true)
        SettingsCommit.tryCommit(customBlurRadii, true)
        runCurrent()
        assertTrue(controlBlurRadius.enabled)
        assertTrue(panelBlurRadius.enabled)
        assertTrue(scrollEdgeBlurRadius.enabled)
        SettingsCommit.tryCommitDraft(controlBlurRadius, 7f)
        SettingsCommit.tryCommitDraft(panelBlurRadius, 21f)
        SettingsCommit.tryCommitDraft(scrollEdgeBlurRadius, 11f)
        runCurrent()
        (
            val committedControl = control,
            val committedPanel = panel,
            val committedInversePanel = inversePanel,
            val committedScrollEdge = scrollEdge) =
            appearance.value.themeBackdrop()
        assertEquals(BackdropAdaptation.Background, committedControl.adaptation)
        assertTrue(committedControl.adaptiveContentColor)
        assertEquals(7.dp, committedControl.style.blur!!.invoke().radius)
        assertEquals(21.dp, committedPanel.style.blur!!.invoke().radius)
        assertEquals(21.dp, committedInversePanel.style.blur!!.invoke().radius)
        assertEquals(11.dp, committedScrollEdge.style.blur!!.invoke().radius)
        val interaction =
            category.children.first { it.id == "effects.interaction" } as SettingsItem.Item.Switch
        SettingsCommit.tryCommit(interaction, false)
        runCurrent()
        assertFalse(appearance.value.themeBackdrop().lighting.enabled)
        assertEquals(LabParameters(), lab.value)
        assertEquals(90f, lab.value.edge.highlightAngle)
        assertEquals(
            DemoBackdropDefaults.highlight.reflectionDistance.value,
            lab.value.edge.highlightReflectionDistance,
        )
        assertEquals(
            DemoBackdropDefaults.primaryLightIntensity,
            lab.value.edge.highlightLightIntensity,
        )
        assertEquals(
            DemoBackdropDefaults.highlight.environmentGain,
            lab.value.edge.highlightEnvironmentGain,
        )
        assertEquals(DemoMaterialHighlightType.Auto, appearance.value.effects.highlightType)
        assertEquals(DemoHighlightType.Contour, lab.value.edge.highlightType)
        assertEquals(1f, lab.value.edge.highlightWidthFrom)
        assertEquals(1f, lab.value.edge.highlightWidthTo)
        assertFalse(lab.value.edge.customHighlightWidthCurve)
        val defaultHighlight = lab.value.material().style.highlight!!.invoke() as Highlight.Contour
        assertEquals(AngleProfile.constant(1f), defaultHighlight.widthProfile)
        assertEquals(HighlightEnvironment.None, defaultHighlight.environment)
        assertEquals(HighlightReflectionSampling.Projected, defaultHighlight.sampling)
        assertEquals(DemoBackdropDefaults.highlight.roughness, defaultHighlight.roughness)
        assertEquals(DemoBackdropDefaults.highlight.diffuseGain, defaultHighlight.diffuseGain)
        lab.write(
            lab.value.copy(
                optics = lab.value.optics.copy(blurRadius = 32f),
                edge =
                    lab.value.edge.copy(
                        highlight = true,
                        highlightHeight = 3f,
                        highlightReflectionDistance = 18f,
                        highlightLightIntensity = .18f,
                        highlightEnvironmentGain = 1.4f,
                        highlightEnvironment = DemoHighlightEnvironment.ParallelLightBand,
                        highlightSampling = DemoHighlightReflectionSampling.Integrated,
                        highlightRoughness = .6f,
                        highlightDiffuseGain = .12f,
                        highlightMaximumLuminanceGain = .25f,
                        highlightWidthFrom = 0.45f,
                        highlightWidthTo = 1.25f,
                        customHighlightWidthCurve = true,
                        highlightWidthFalloff = 2f,
                    ),
            ),
        )
        runCurrent()
        host.closeAndJoin()
        val reopened = storeHost(backgroundScope, file)
        val restored = reopened.mutable(DemoPreferencesStore)
        val restoredLab = reopened.mutable(LabParametersStore)
        restored.awaitInitialized()
        restoredLab.awaitInitialized()
        assertFalse(restored.value.effects.interaction)
        (
            val restoredControl = control,
            val restoredPanel = panel,
            val restoredInversePanel = inversePanel,
            val restoredScrollEdge = scrollEdge) =
            restored.value.themeBackdrop()
        assertEquals(BackdropAdaptation.Background, restoredControl.adaptation)
        assertTrue(restoredControl.adaptiveContentColor)
        assertEquals(7.dp, restoredControl.style.blur!!.invoke().radius)
        assertEquals(21.dp, restoredPanel.style.blur!!.invoke().radius)
        assertEquals(21.dp, restoredInversePanel.style.blur!!.invoke().radius)
        assertEquals(11.dp, restoredScrollEdge.style.blur!!.invoke().radius)
        assertEquals(32f, restoredLab.value.optics.blurRadius)
        assertEquals(
            SettingsCommitResult.AcceptedLocally,
            SettingsCommit.tryRestoreDefault(
                (restored.settingsDescriber().items.first { it.id == "effects" }
                        as SettingsItem.Category)
                    .children
                    .first {
                        it.id == "effects.controlBlurRadiusDp"
                    } as SettingsItem.Item.SingleNumber<*>,
            ),
        )
        runCurrent()
        assertEquals(5.dp, restored.value.themeBackdrop().control.style.blur!!.invoke().radius)
        val restoredAdaptation =
            (restored.settingsDescriber().items.first { it.id == "effects" }
                    as SettingsItem.Category)
                .children
                .first {
                    it.id == "effects.adaptation"
                } as SettingsItem.Item.Switch
        assertEquals(
            SettingsCommitResult.AcceptedLocally,
            SettingsCommit.tryRestoreDefault(restoredAdaptation),
        )
        runCurrent()
        assertEquals(BackdropAdaptation.Fixed, restored.value.themeBackdrop().control.adaptation)
        val highlight = restoredLab.value.material().style.highlight!!.invoke() as Highlight.Contour
        assertEquals(18.dp, highlight.reflectionDistance)
        assertEquals(3.dp, highlight.height)
        assertEquals(.18f, highlight.lights.first().color.alpha, .002f)
        assertEquals(1.4f, highlight.environmentGain)
        assertEquals(HighlightEnvironment.ParallelLightBand, highlight.environment)
        assertEquals(HighlightReflectionSampling.Integrated, highlight.sampling)
        assertEquals(.6f, highlight.roughness)
        assertEquals(.12f, highlight.diffuseGain)
        assertEquals(.25f, highlight.maximumLuminanceGain)
        assertEquals(.45f, highlight.widthProfile.evaluate(0.degrees), .001f)
        assertEquals(1.25f, highlight.widthProfile.evaluate(90.degrees), .001f)
        assertEquals(
            .45f + .8f * highlightWidthCurve(2f).transform(.5f),
            highlight.widthProfile.evaluate(225.degrees),
            .001f,
        )
        reopened.closeAndJoin()
    }

    @Test
    fun generatedAccessibilitySelectorCommitsPersistsAndRestoresSystem() = runTest {
        val disk = mutableMapOf<String, String>()
        val file = DemoStoreFile(disk::get) { key, value -> disk[key] = value }
        val host = storeHost(backgroundScope, file)
        val store = host.mutable(DemoPreferencesStore)
        store.awaitInitialized()
        val category =
            store.settingsDescriber().items.first { it.id == "accessibility" }
                as SettingsItem.Category
        val reduceMotion =
            category.children.first { it.id == "accessibility.reduceMotion" }
                as SettingsItem.Item.Selector<*>
        assertEquals(AccessibilityMode.System, reduceMotion.value.value)
        assertEquals(AccessibilityMode.entries, reduceMotion.options.map { it.value })
        SettingsCommit.tryCommitDraft(
            reduceMotion,
            reduceMotion.options.single { it.value == AccessibilityMode.Enabled },
        )
        runCurrent()
        assertEquals(AccessibilityMode.Enabled, store.value.accessibility.reduceMotion)
        host.closeAndJoin()

        val reopened = storeHost(backgroundScope, file)
        val restored = reopened.mutable(DemoPreferencesStore)
        restored.awaitInitialized()
        assertEquals(AccessibilityMode.Enabled, restored.value.accessibility.reduceMotion)
        val restoredItem =
            (restored.settingsDescriber().items.first { it.id == "accessibility" }
                    as SettingsItem.Category)
                .children
                .first { it.id == "accessibility.reduceMotion" } as SettingsItem.Item.Selector<*>
        assertEquals(
            SettingsCommitResult.AcceptedLocally,
            SettingsCommit.tryRestoreDefault(restoredItem),
        )
        runCurrent()
        assertEquals(AccessibilityMode.System, restored.value.accessibility.reduceMotion)
        reopened.closeAndJoin()
    }
}
