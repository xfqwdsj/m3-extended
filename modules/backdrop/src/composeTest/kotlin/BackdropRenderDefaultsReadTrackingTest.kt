package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackdropRenderDefaultsReadTrackingTest {
    @Test
    fun explicitProducersSkipStyleReadsAndNullRestoresInheritedProducers() = runRenderTest {
        val version = mutableIntStateOf(0)
        val styleOverride = mutableStateOf<BackdropRenderDefaults?>(null)
        val useExplicitProducers = mutableStateOf(true)
        var inheritedEffectCalls = 0
        var inheritedInsetCalls = 0
        var explicitEffectCalls = 0
        var explicitInsetCalls = 0
        val explicitEffects: BackdropRenderScope.() -> Unit = { explicitEffectCalls++ }
        val explicitInsets: () -> BackdropInsets = {
            explicitInsetCalls++
            BackdropInsets.None
        }

        val inheritedStyle =
            BackdropRenderDefaults(
                render = {
                    inheritedEffectCalls++
                    version.intValue
                },
                insets = {
                    inheritedInsetCalls++
                    version.intValue
                    BackdropInsets.None
                },
            )
        val surface = Modifier.size(40.dp).testTag("surface")
        val explicit =
            surface.drawBackdrop(
                TestBackdrop,
                { RectangleShape },
                render = explicitEffects,
                insets = explicitInsets,
            )
        val inherited = surface.drawBackdrop(TestBackdrop, { RectangleShape })

        setContent {
            CompositionLocalProvider(
                LocalBackdropRenderDefaults provides (styleOverride.value ?: inheritedStyle),
            ) {
                Box(if (useExplicitProducers.value) explicit else inherited)
            }
        }
        onNodeWithTag("surface").assertExists()
        waitForIdle()
        assertEquals(1, explicitEffectCalls)
        assertEquals(1, explicitInsetCalls)
        assertEquals(0, inheritedEffectCalls)
        assertEquals(0, inheritedInsetCalls)

        runOnIdle {
            styleOverride.value =
                BackdropRenderDefaults(
                    render = { error("Explicit rendering must ignore the replacement style") },
                    insets = { error("Explicit insets must ignore the replacement style") },
                )
        }
        waitForIdle()
        runOnIdle {
            styleOverride.value = null
            version.intValue++
        }
        waitForIdle()
        assertEquals(1, explicitEffectCalls)
        assertEquals(1, explicitInsetCalls)
        assertEquals(0, inheritedEffectCalls, "Explicit effects should not subscribe to style")
        assertEquals(0, inheritedInsetCalls, "Explicit insets should not subscribe to style")

        runOnIdle { useExplicitProducers.value = false }
        waitForIdle()
        assertTrue(inheritedEffectCalls > 0, "Null effects should inherit the current style")
        assertTrue(inheritedInsetCalls > 0, "Null insets should inherit the current style")
        assertEquals(1, explicitEffectCalls)
        assertEquals(1, explicitInsetCalls)

        val inheritedEffectBaseline = inheritedEffectCalls
        val inheritedInsetBaseline = inheritedInsetCalls
        runOnIdle { version.intValue++ }
        waitForIdle()
        assertTrue(inheritedEffectCalls > inheritedEffectBaseline)
        assertTrue(inheritedInsetCalls > inheritedInsetBaseline)
    }
}

private val TestBackdrop =
    object : Backdrop {
        override val isCoordinatesDependent: Boolean = false

        override fun BackdropDrawScope.drawBackdrop(
            density: Density,
            coordinates: LayoutCoordinates?,
            layerBlock: (GraphicsLayerScope.() -> Unit)?,
        ) {
            drawRect(Color.Transparent)
        }
    }
