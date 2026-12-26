package top.ltfan.m3x.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.BackdropHost
import top.ltfan.m3x.backdrop.captureBackdrop
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.rememberBackdropLayer
import top.ltfan.m3x.material.FloatingBottomBar
import top.ltfan.m3x.material.MaterialSurfaceRole
import top.ltfan.m3x.material.backdrop.BackdropPresets
import top.ltfan.m3x.material.backdrop.BackdropSurface
import top.ltfan.m3x.material.bundle.M3xMaterialTheme
import top.ltfan.m3x.material.item
import top.ltfan.m3x.material.overlay.OverlayDialog
import top.ltfan.m3x.material.overlay.OverlayDialogProperties
import top.ltfan.m3x.overlay.OverlayHost
import top.ltfan.m3x.overlay.OverlayHostState

class RegularMaterialRenderingTest {
    @Test
    fun hostedGlassDialogScrimHonorsAppearanceAndExplicitColor() = runComposeUiTest {
        val dark = mutableStateOf(false)
        val override = mutableStateOf(Color.Unspecified)
        setContent {
            M3xMaterialTheme(
                colorScheme = if (dark.value) darkColorScheme() else lightColorScheme(),
                backdrop = BackdropPresets.liquidGlass(),
            ) {
                val source = rememberBackdropLayer()
                Box(Modifier.size(400.dp).background(Color.White).testTag("root")) {
                    BackdropHost(source) {
                        OverlayHost(remember { OverlayHostState() }) {
                            Box(
                                Modifier.fillMaxSize()
                                    .captureBackdrop(source)
                                    .background(Color.White),
                            )
                            OverlayDialog(
                                onDismissRequest = {},
                                properties =
                                    OverlayDialogProperties(
                                        scrimColor = override.value,
                                        animateTransition = false,
                                    ),
                                containerColor = Color.White,
                            ) {
                                Box(Modifier.size(90.dp))
                            }
                        }
                    }
                }
            }
        }
        fun outside() = onNodeWithTag("root").captureToImage().toPixelMap()[5, 5].red
        assertEquals(.92f, outside(), .01f)
        runOnIdle { dark.value = true }
        assertEquals(.8f, outside(), .01f)
        runOnIdle { override.value = Color.Black.copy(alpha = .45f) }
        assertEquals(.55f, outside(), .01f)
    }

    @Test
    fun regularPanelEdgeProfile() = runComposeUiTest {
        val dark = mutableStateOf(false)
        val path = mutableStateOf(false)
        val polygon = GenericShape { size, _ ->
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width * .9f, size.height)
            lineTo(size.width * .1f, size.height)
            close()
        }
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2.625f)) {
                M3xMaterialTheme(
                    colorScheme = if (dark.value) darkColorScheme() else lightColorScheme(),
                    backdrop = BackdropPresets.liquidGlass(),
                ) {
                    val source = rememberBackdropLayer()
                    Box(
                        Modifier.size(200.dp, 220.dp).testTag("scene"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.fillMaxSize()
                                .captureBackdrop(source)
                                .background(Color(0xff808080)),
                        )
                        BackdropHost(source) {
                            BackdropSurface(
                                Modifier.size(180.dp),
                                if (path.value) polygon else RoundedCornerShape(24.dp),
                                role = MaterialSurfaceRole.Panel,
                            ) {}
                        }
                    }
                }
            }
        }
        for (generic in listOf(false, true)) for (isDark in listOf(false, true)) {
            runOnIdle {
                dark.value = isDark
                path.value = generic
            }
            val image = onNodeWithTag("scene").captureToImage().toPixelMap()
            val row = (image.height - 473 + 1) / 2
            val actual = (-2..26).map { (image[image.width / 2, row + it].red * 255).roundToInt() }
            // Center column of a flat top edge over 50% gray, starting two pixels outside.
            val reference =
                if (isDark)
                    listOf(
                        121,
                        123,
                        162,
                        147,
                        133,
                        125,
                        124,
                        122,
                        122,
                        121,
                        120,
                        120,
                        119,
                        119,
                        118,
                        118,
                        118,
                        117,
                        117,
                        117,
                        117,
                        116,
                        116,
                        116,
                        116,
                        116,
                        116,
                        116,
                        116,
                    )
                else
                    listOf(
                        113,
                        101,
                        229,
                        218,
                        208,
                        202,
                        201,
                        200,
                        199,
                        198,
                        198,
                        197,
                        197,
                        196,
                        196,
                        196,
                        195,
                        195,
                        195,
                        194,
                        194,
                        194,
                        194,
                        194,
                        194,
                        194,
                        193,
                        193,
                        193,
                    )
            for (i in reference.indices) {
                val tolerance = if (i < 2) 5 else 1
                assertTrue(
                    abs(actual[i] - reference[i]) <= tolerance,
                    "dark=$isDark path=$generic offset=${i-2} pixels=$actual",
                )
            }
        }
    }

    @Test
    fun lightGlassMatchesNeutralFaceTransferAndSoftExteriorShadow() = runComposeUiTest {
        val level = mutableStateOf(255)
        val diffusion = mutableStateOf(.5f)
        setContent {
            M3xMaterialTheme(
                colorScheme = lightColorScheme(),
                backdrop = BackdropPresets.liquidGlass(diffusion.value),
            ) {
                val source = rememberBackdropLayer()
                Box(Modifier.size(360.dp).testTag("scene"), contentAlignment = Alignment.Center) {
                    val v = level.value
                    Box(Modifier.fillMaxSize().captureBackdrop(source).background(Color(v, v, v)))
                    BackdropHost(source) {
                        BackdropSurface(Modifier.size(200.dp), RoundedCornerShape(24.dp)) {}
                    }
                }
            }
        }
        for (d in listOf(.5f, 0f, 1f)) {
            for (v in listOf(128, 224, 240, 248, 255)) {
                runOnIdle {
                    level.value = v
                    diffusion.value = d
                }
                val image = onNodeWithTag("scene").captureToImage().toPixelMap()
                val center = image[image.width / 2, image.height / 2].red
                val shadow = image[image.width / 2, image.height * 29 / 36].red
                println("diffusion=$d input=$v center=$center shadow=$shadow")
                if (v == 255) assertTrue(shadow in 0.89f..0.95f, "Exterior shadow: $shadow")
                val fill = if (d == 0f) 0f else if (d == .5f) .2f else .5f
                val expected = (.4f + .63f * v / 255f) * (1f - fill) + fill
                assertEquals(expected.coerceAtMost(1f), center, 1.1f / 255f)
            }
        }
    }

    @Test
    fun diffusionReducesStripeContrastOnTheFloatingBarAndPanel() = runComposeUiTest {
        val diffusion = mutableStateOf(.5f)
        val bar = mutableStateOf(true)
        val width = mutableStateOf(4)
        setContent {
            M3xMaterialTheme(
                colorScheme = lightColorScheme(),
                backdrop = BackdropPresets.liquidGlass(diffusion.value),
            ) {
                val source = rememberBackdropLayer()
                Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.fillMaxSize().captureBackdrop(source).drawBehind {
                            val stripe = width.value.dp.toPx()
                            repeat(80) { index ->
                                drawRect(
                                    if (index % 2 == 0) Color(0xff444444) else Color(0xffaaaaaa),
                                    Offset(index * stripe, 0f),
                                    Size(stripe, size.height),
                                )
                            }
                        },
                    )
                    BackdropHost(source) {
                        if (bar.value)
                            FloatingBottomBar(-1, {}, Modifier.testTag("glass")) {
                                repeat(4) { item { Box(Modifier.size(16.dp)) } }
                            }
                        else
                            BackdropSurface(
                                Modifier.size(280.dp, 200.dp).testTag("glass"),
                                RoundedCornerShape(24.dp),
                            ) {}
                    }
                }
            }
        }
        fun contrast(value: Float): Float {
            runOnIdle { diffusion.value = value }
            val pixels = onNodeWithTag("glass").captureToImage().toPixelMap()
            val row =
                (pixels.width / 4 until pixels.width * 3 / 4).map {
                    pixels[it, pixels.height / 2].red
                }
            return row.max() - row.min()
        }
        for (stripe in listOf(4, 24)) for (isBar in listOf(true, false)) {
            runOnIdle {
                bar.value = isBar
                width.value = stripe
            }
            val values = listOf(0f, .5f, 1f).map { contrast(it) }
            val message = "Bar=$isBar width=$stripe contrast=$values"
            println(message)
            if (stripe == 4 && !isBar) assertTrue(values.all { it <= 1f / 255f }, message)
            else assertTrue(values[0] > values[1] && values[1] > values[2], message)
        }
    }

    @Test
    fun darkPanelAppliesTheSameFaceThroughoutTheRefractionBand() = runComposeUiTest {
        setContent {
            M3xMaterialTheme(
                colorScheme = darkColorScheme(),
                backdrop =
                    BackdropPresets.liquidGlass().let { glass ->
                        glass.copy(
                            panel =
                                glass.panel.copy(
                                    style = glass.panel.style { highlight = { Highlight.None } },
                                ),
                        )
                    },
            ) {
                val source = rememberBackdropLayer()
                Box(Modifier.size(300.dp)) {
                    Box(
                        Modifier.fillMaxSize()
                            .captureBackdrop(source)
                            .background(Color(0xFF8CAED2)),
                    )
                    BackdropHost(source) {
                        BackdropSurface(
                            Modifier.size(200.dp).testTag("panel"),
                            RoundedCornerShape(24.dp),
                            role = MaterialSurfaceRole.Panel,
                        ) {}
                    }
                }
            }
        }
        val pixels = onNodeWithTag("panel").captureToImage().toPixelMap()
        val center = pixels[100, 100]
        assertTrue(center.blue > center.red + .15f, "Preserve source chroma: $center")
        for (y in 2..24) {
            val edge = pixels[100, y]
            assertEquals(center.red, edge.red, 1.01f / 255f)
            assertEquals(center.green, edge.green, 1.01f / 255f)
            assertEquals(center.blue, edge.blue, 1.01f / 255f)
        }
    }

    @Test
    fun regularRendersGlassOpticsAndKeyFill() = runComposeUiTest {
        setContent {
            M3xMaterialTheme(
                colorScheme = lightColorScheme(surface = Color.Transparent),
                backdrop = BackdropPresets.liquidGlass(),
            ) {
                val source = rememberBackdropLayer()
                Box(Modifier.size(200.dp, 100.dp)) {
                    Box(
                        Modifier.fillMaxSize()
                            .captureBackdrop(source)
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF163E61), Color(0xFFE9B74D)),
                                ),
                            ),
                    )
                    BackdropHost(source) {
                        BackdropSurface(
                            Modifier.size(96.dp).testTag("regular"),
                            RoundedCornerShape(24.dp),
                            role = MaterialSurfaceRole.Panel,
                        ) {}
                    }
                }
            }
        }
        val pixels = onNodeWithTag("regular").captureToImage().toPixelMap()
        val center = pixels[pixels.width / 2, pixels.height / 2]
        val edgeDifference =
            (1 until 24).maxOf { y ->
                val edge = pixels[pixels.width / 2, y]
                abs(center.red - edge.red) +
                    abs(center.green - edge.green) +
                    abs(center.blue - edge.blue)
            }
        assertTrue(center.alpha > .99f, "Regular material covers its center: $center")
        assertTrue(
            edgeDifference > .01f,
            "The glass refraction and key/fill response changes the contour: delta=$edgeDifference",
        )
    }
}
