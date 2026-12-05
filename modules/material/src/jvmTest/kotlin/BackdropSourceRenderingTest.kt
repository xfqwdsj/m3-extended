package top.ltfan.m3x.material

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.BackdropBlur
import top.ltfan.m3x.backdrop.BackdropFill
import top.ltfan.m3x.backdrop.BackdropHost
import top.ltfan.m3x.backdrop.BackdropStyle
import top.ltfan.m3x.backdrop.ScreenAngle
import top.ltfan.m3x.backdrop.backdropSurface
import top.ltfan.m3x.backdrop.captureBackdrop
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightEnvironment
import top.ltfan.m3x.backdrop.highlight.HighlightLight
import top.ltfan.m3x.backdrop.highlight.HighlightProfile
import top.ltfan.m3x.backdrop.rememberBackdropLayer
import top.ltfan.m3x.backdrop.shadow.Shadow
import top.ltfan.m3x.material.backdrop.BackdropSurface
import top.ltfan.m3x.material.backdrop.theme.BackdropAdaptation
import top.ltfan.m3x.material.backdrop.theme.M3xBackdropMaterial
import top.ltfan.m3x.material.bundle.ProvideM3xMaterialRendering

class BackdropSourceRenderingTest {
    @Test
    fun pageBoundaryPolicyChangesExteriorSampling() = runComposeUiTest {
        var tileMode by mutableStateOf(TileMode.Clamp)
        setContent {
            ProvideM3xMaterialRendering {
                val source = rememberBackdropLayer(tileMode = tileMode)
                BackdropHost(source) {
                    Box(Modifier.size(96.dp, 48.dp).background(Color.Black).testTag("root")) {
                        Box(
                            Modifier.size(32.dp, 48.dp)
                                .captureBackdrop(source)
                                .background(Color.Red),
                        )
                        Box(
                            Modifier.offset(40.dp)
                                .size(40.dp, 48.dp)
                                .backdropSurface(
                                    shape = RectangleShape,
                                ),
                        )
                    }
                }
            }
        }

        val clamped = onNodeWithTag("root").captureToImage().toPixelMap()
        assertTrue(clamped[60, 24].red > 0.9f, "Clamp extends the red boundary texel")
        runOnIdle { tileMode = TileMode.Decal }
        val decal = onNodeWithTag("root").captureToImage().toPixelMap()
        assertTrue(decal[16, 24].red > 0.9f, "The recorded source stays red")
        assertTrue(decal[60, 24].red < 0.1f, "Decal leaves the exterior transparent")
    }

    @Test
    fun materialEnvironmentReflectionIsOptInWithInteractiveLightingEnabled() = runComposeUiTest {
        var enabled by mutableStateOf(false)
        setContent {
            ProvideM3xMaterialRendering {
                MaterialTheme {
                    val source = rememberBackdropLayer(Color.Red)
                    BackdropHost(source) {
                        Box(Modifier.size(96.dp).testTag("root")) {
                            Box(
                                Modifier.fillMaxSize()
                                    .background(Color.Red)
                                    .captureBackdrop(source),
                            )
                            BackdropSurface(
                                Modifier.offset(24.dp, 24.dp).size(48.dp),
                                shape = RectangleShape,
                                containerColor = Color.Black,
                                material =
                                    M3xBackdropMaterial(
                                        style =
                                            BackdropStyle.Default {
                                                fill = { BackdropFill(Color.Unspecified) }
                                                blur = { BackdropBlur.Uniform(0.dp) }
                                                shadow = { Shadow.None }
                                                highlight = {
                                                    Highlight(
                                                        width = 4.dp,
                                                        height = 4.dp,
                                                        profile = HighlightProfile.Smoothstep,
                                                        diffuseGain = 1f,
                                                        lights =
                                                            listOf(
                                                                HighlightLight(
                                                                    ScreenAngle.Top,
                                                                    Color.White.copy(
                                                                        alpha = .2f,
                                                                    ),
                                                                ),
                                                            ),
                                                        environment =
                                                            if (enabled) HighlightEnvironment.Plane
                                                            else HighlightEnvironment.None,
                                                    )
                                                }
                                            },
                                        tintAlpha = 1f,
                                        adaptation = BackdropAdaptation.Fixed,
                                        interactiveLighting = true,
                                    ),
                            ) {}
                        }
                    }
                }
            }
        }

        val plain = onNodeWithTag("root").captureToImage().toPixelMap()
        val neutral = (24..27).map { plain[48, it] }
        assertTrue(
            neutral.any { it.blue > .04f && abs(it.red - it.blue) < .02f },
            "The static rim is white: $neutral",
        )
        runOnIdle { enabled = true }
        val lit = onNodeWithTag("root").captureToImage().toPixelMap()
        val rim = (24..27).map { lit[48, it] }
        assertTrue(rim.any { it.red > it.blue + .1f }, "The reflected rim picks up the red source")
        assertTrue(lit[48, 48].red < 0.1f, "The interior retains its material tint")
        runOnIdle { enabled = false }
        val disabled = onNodeWithTag("root").captureToImage().toPixelMap()
        assertEquals(neutral, (24..27).map { disabled[48, it] })
    }
}
