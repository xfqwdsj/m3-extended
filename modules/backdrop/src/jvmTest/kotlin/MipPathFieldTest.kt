package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.effects.BackdropGlassFinish
import top.ltfan.m3x.backdrop.effects.GlassPrograms
import top.ltfan.m3x.backdrop.effects.bindMipPathField
import top.ltfan.m3x.backdrop.effects.buildMipPathField
import top.ltfan.m3x.backdrop.effects.mipOptics
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightPrecision
import top.ltfan.m3x.backdrop.highlight.HighlightSdfBackend
import top.ltfan.m3x.backdrop.highlight.HighlightSdfLayout
import top.ltfan.m3x.backdrop.highlight.HighlightSdfMode
import top.ltfan.m3x.backdrop.highlight.HighlightSdfSettings
import top.ltfan.m3x.backdrop.highlight.LocalHighlightPrecision
import top.ltfan.m3x.backdrop.highlight.LocalHighlightSdfSettings
import top.ltfan.m3x.backdrop.highlight.bakeOpticalCpuSdf
import top.ltfan.m3x.backdrop.highlight.createSdfBakeShader
import top.ltfan.m3x.backdrop.highlight.opticalSdfLayout
import top.ltfan.m3x.backdrop.highlight.uploadOpticalSdf
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry

internal class MipPathFieldTest {
    @Test
    fun disablingOpticalCacheRestoresDirectRendering() = runRenderTest {
        val mode = mutableStateOf(HighlightSdfMode.Off)
        val shape = GenericShape { size, _ -> addOval(Rect(Offset.Zero, size)) }
        setContent {
            val backdrop = rememberCanvasBackdrop { drawRect(Color(.15f, .3f, .6f)) }
            CompositionLocalProvider(
                LocalHighlightSdfSettings provides
                    HighlightSdfSettings(mode.value, HighlightSdfBackend.Cpu),
                // Make the texture distinguishable from direct evaluation at the curved edge.
                LocalHighlightPrecision provides HighlightPrecision(sdfResolutionDivisor = 4),
            ) {
                Box(
                    Modifier.size(80.dp, 60.dp).testTag("glass").drawBackdrop(backdrop, { shape }) {
                        mipOptics(
                            current,
                            0f,
                            lens = BackdropLens(8.dp, 3.dp),
                            blurFill = BackdropBlurFill.None,
                            edgeBleed = BackdropEdgeBleed.None,
                            face = BackdropFace.None,
                            finish =
                                BackdropGlassFinish(
                                    highlight = Highlight.KeyFill(includeDiffuse = true),
                                ),
                        )
                    },
                )
            }
        }
        fun frame(): IntArray {
            val map = onNodeWithTag("glass").captureToImage().toPixelMap()
            return IntArray(map.width * map.height) { map[it % map.width, it / map.width].toArgb() }
        }
        val direct = frame()
        runOnIdle { mode.value = HighlightSdfMode.On }
        waitUntil(timeoutMillis = 5000) { !direct.contentEquals(frame()) }
        runOnIdle { mode.value = HighlightSdfMode.Off }
        waitForIdle()
        assertTrue(direct.contentEquals(frame()))
    }

    @Test
    fun signedTexturePreservesLensAndShiftedRingQueries() = runBlocking {
        initializeTestGraphics()
        val path =
            Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(2f, 1f, 62f, 47f))
                addRect(Rect(18f, 14f, 44f, 34f))
            }
        val geometry = BoundaryGeometry(Outline.Generic(path))
        val layout =
            HighlightSdfLayout(listOf(IntRect(-3, -19, 67, 51)), 1, 0f, false, optics = true)
        val pixels = bakeOpticalCpuSdf(layout, geometry)
        val cache = RuntimeShaderCacheImpl()
        val direct = buildMipPathField(geometry, cache::obtainRuntimeShader)
        val cached = GlassPrograms.cachedField.create()
        val texture = uploadOpticalSdf(layout, pixels)
        texture.bind(cached, 0, Offset.Zero, null)
        fun render(field: RuntimeShader): FloatArray {
            val probe =
                RuntimeShader(
                    """
                uniform shader pathField;
                uniform shader ringField;
                float4 main(float2 p) {
                    float3 a = pathField.eval(p).xyz;
                    float d = ringField.eval(p - float2(0.0, 16.0)).x;
                    return float4(.5 + a.x / 64.0, .5 + a.yz * .25, .5 + d / 64.0);
                }
            """,
                )
            probe.bindMipPathField("pathField", field)
            probe.bindMipPathField("ringField", field)
            return renderTestShader(probe, 64, 48, premultiplied = true)
        }
        val expected = render(direct)
        val actual = render(cached)
        texture.close()
        assertTrue(actual[(10 * 64 + 10) * 4] < .5f)
        assertTrue(actual[(20 * 64 + 26) * 4] > .5f)
        assertTrue(actual[(10 * 64 + 10) * 4 + 3] > .5f)
        for (i in expected.indices) assertTrue(
            abs(expected[i] - actual[i]) < .01f,
            "channel $i: ${expected[i]} vs ${actual[i]}",
        )
        val bake = geometry.createSdfBakeShader(optics = true)
        val tile = layout.tiles.single()
        bake.setFloatUniform("origin", -tile.origin.x, -tile.origin.y)
        bake.setFloatUniform("sdfStep", 1f)
        bake.setFloatUniform("sdfRange", layout.range)
        val gpuSource =
            renderTestShader(bake, layout.size.width, layout.size.height, premultiplied = true)
        for (i in gpuSource.indices) {
            val bits =
                (pixels[i * 2].toInt() and 255) or ((pixels[i * 2 + 1].toInt() and 255) shl 8)
            val cpu = testHalfToFloat(bits)
            // Integer edges put every texel center at least half a pixel from the contour.
            // Such distances must survive backends that flush F16 subnormals to zero.
            if (i % 4 == 0) assertTrue(abs(cpu) >= 1f / 16384f, "Distance at channel $i: $cpu")
            // CPU and shader rounding can land on adjacent F16 distances.
            val tolerance =
                if (i % 4 == 0) {
                    val f16Ulp = abs(testHalfToFloat(bits + 1) - cpu)
                    maxOf(.01f / layout.range, f16Ulp)
                } else .001f
            assertEquals(cpu, gpuSource[i], tolerance, "bake $i")
        }
    }

    @Test
    fun automaticResolutionRespectsBothBudgetsAndExplicitSettings() {
        val area = IntRect(-4, -28, 900, 504)
        assertEquals(1, opticalSdfLayout(area, 2, HighlightSdfMode.Auto, 128).divisor)
        assertEquals(2, opticalSdfLayout(area, 2, HighlightSdfMode.Auto, 512).divisor)
        assertEquals(
            2,
            opticalSdfLayout(area.copy(bottom = 1500), 2, HighlightSdfMode.Auto, 32).divisor,
        )
        assertEquals(2, opticalSdfLayout(area, 2, HighlightSdfMode.On, 128).divisor)
        assertEquals(4, opticalSdfLayout(area, 4, HighlightSdfMode.Auto, 128).divisor)
    }
}
