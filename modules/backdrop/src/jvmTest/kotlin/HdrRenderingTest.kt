package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint as ComposePaint
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.skiaImageFilter
import androidx.compose.ui.graphics.skiaPaint
import androidx.compose.ui.graphics.toArgb
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.BlendMode as SkiaBlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorFilter as SkiaColorFilter
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint as SkiaPaint
import org.jetbrains.skia.Rect as SkiaRect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.Shader
import org.jetbrains.skia.Surface
import top.ltfan.m3x.backdrop.effects.GlassFaceShader
import top.ltfan.m3x.backdrop.effects.GlassStrokeSourceShader
import top.ltfan.m3x.backdrop.effects.colorFilter
import top.ltfan.m3x.backdrop.effects.vibrancy
import top.ltfan.m3x.backdrop.highlight.GlassColorSpaceShader
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.bindBevelSpecular
import top.ltfan.m3x.backdrop.highlight.bindHighlightColorSpace
import top.ltfan.m3x.backdrop.highlight.bindHighlightLuminance
import top.ltfan.m3x.backdrop.highlight.bindKeyFill
import top.ltfan.m3x.backdrop.highlight.keyFillShaderFunctions
import top.ltfan.m3x.backdrop.highlight.physicalHighlightTileShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.LightingShader
import top.ltfan.m3x.backdrop.internal.SourceBoundaryShader
import top.ltfan.m3x.backdrop.internal.TintShader
import top.ltfan.m3x.backdrop.internal.colorUniformComponents
import top.ltfan.m3x.backdrop.internal.setHdrColor

class HdrRenderingTest : PlatformGraphicsTest() {
    @Test
    fun keyFillKeepsExtendedWhiteAtBothPoles() {
        val shader =
            RuntimeShader(
                GlassColorSpaceShader +
                    keyFillShaderFunctions(0, true) +
                    """
            uniform float level;
            half4 main(float2 p) {
                float d = min(p.y, 16.0 - p.y);
                return half4(applyKeyFill(float4(float3(level), 1.0), float3(-d,0.0,p.y<8.0?-1.0:1.0)));
            }
        """,
            )
        shader.bindHighlightColorSpace()
        for (clear in listOf(false, true)) {
            shader.bindKeyFill(Highlight.KeyFill(includeDiffuse = true, clear = clear), 2.625f, 1f)
            for (level in listOf(.21586f, 1f, 2f, 4f, 8f)) {
                shader.setFloatUniform("level", level)
                val pixels =
                    renderShader(
                        shader.asSkikoRuntimeShader().makeShader(),
                        true,
                        ColorSpace.sRGBLinear,
                    )
                for (row in 0 until 16) {
                    val channel = pixels[row * 16 * 4]
                    assertTrue(
                        channel.isFinite() && channel >= level - .01f,
                        "clear=$clear row=$row level=$level red=$channel",
                    )
                }
                assertTrue(pixels[0] > level && pixels[15 * 16 * 4] > level)
            }
        }
    }

    @Test
    fun glassMatchesFaceTransferAndAttenuatesTheActualLinearBackdrop() {
        val shader =
            RuntimeShader(
                GlassColorSpaceShader +
                    GlassFaceShader +
                    GlassStrokeSourceShader +
                    """
                layout(color) uniform half4 gray;
                uniform float stroke;
                half4 main(float2 p) {
                  float4 face = float4(1.2, .4, 1.03, 0.0);
                  half4 fill = half4(1.0, 1.0, 1.0, .2);
                  if (stroke > 0.0) {
                    float4 layer = glassStrokeSource(float4(gray), float4(0.0), stroke, face, fill);
                    float4 background = p.y < 1.0 ? float4(4.0, 4.0, 4.0, 1.0) : float4(gray);
                    return half4(layer + background * (1.0 - layer.a));
                  }
                  return half4(faceColorOf(float4(gray), face, fill));
                }
            """,
            )
        shader.bindHighlightColorSpace()
        shader.setColorUniform("gray", Color(0xff808080))
        for (stroke in listOf(0f, .3f)) {
            shader.setFloatUniform("stroke", stroke)
            val program = shader.asSkikoRuntimeShader().makeShader()
            val srgb = renderShader(program)
            val linear = renderShader(program, space = ColorSpace.sRGBLinear)
            val expected = if (stroke == 0f) .773f else .412f
            assertEquals(expected, srgb[0], .002f)
            val converted =
                Color(expected, expected, expected, colorSpace = ColorSpaces.ExtendedSrgb)
                    .convert(ColorSpaces.LinearExtendedSrgb)
            val light =
                if (stroke == 0f) converted.red
                else .21586f * (1f - .3f * stroke * (3f - 2f * .502f))
            assertEquals(light, linear[0], .002f)
            assertEquals(1f, linear[3], .001f)
        }
        shader.setColorUniform("gray", Color.White)
        shader.setFloatUniform("stroke", .3f)
        val extended =
            renderShader(shader.asSkikoRuntimeShader().makeShader(), true, ColorSpace.sRGBLinear)
        assertEquals(4f * (1f - .3f * .3f), extended.first(), .004f)
    }

    @Test
    fun floatSurfacePreservesHdrBaseline() {
        assertPixel(floatArrayOf(2f, 2f, 2f, 1f), render(floatArrayOf(2f, 2f, 2f, 1f)) {})
    }

    @Test
    fun sourceBoundaryShaderPreservesExtendedPremultipliedChannels() {
        val shader = SourceBoundaryShader.create()
        shader.setFloatUniform("sourceBounds", 0f, 0f, 4f, 4f)
        shader.setFloatUniform("origin", -8f, -8f)
        shader.setIntUniform("tileMode", 0)
        val input = floatArrayOf(2f, 1.25f, -0.25f, 0.375f)
        val builder = shader.asSkikoRuntimeShader()
        builder.child("content", constantShader(input))
        assertPixel(input, renderShader(builder.makeShader()))
    }

    @Test
    fun contourHighlightPreservesExtendedColorGain() {
        val boundary = BoundaryGeometry(Outline.Rectangle(Rect(0f, 0f, 16f, 16f)))
        val shader =
            RuntimeShader(
                physicalHighlightTileShader(
                    boundary = boundary,
                    lightCapacity = 1,
                ),
            )
        boundary.configureShader(shader)
        shader.setFloatUniform("tileBounds", 0f, 0f, 16f, 16f)
        shader.setFloatUniform("width", 4f)
        shader.setFloatUniform("height", 4f)
        shader.bindHighlightLuminance(4f)
        shader.setFloatUniform("maximumBandWidth", 4f)
        shader.setFloatUniform("constantWidthResponse", 1f)
        shader.setFloatUniform("diffuseGain", 1f)
        shader.bindBevelSpecular(0f, 1f)
        shader.setIntUniform("activeLightCount", 1)
        shader.setFloatUniform("lightDirections", floatArrayOf(0f, -1f))
        shader.setFloatUniform("lightColors", floatArrayOf(4f, 4f, 4f, 1f))

        val pixels = renderTestShader(shader, 16, 16)
        val red = pixels[(8 * 4)]
        assertTrue(red > 1.2f, "F16 contour red=$red")
    }

    @Test
    fun vibrancyMatchesExistingMatrixInsideSdrRange() {
        val luminance = 0.213f * 0.4f + 0.715f * 0.3f + 0.072f * 0.2f
        assertPixel(
            floatArrayOf(
                luminance + (0.4f - luminance) * 1.5f,
                luminance + (0.3f - luminance) * 1.5f,
                luminance + (0.2f - luminance) * 1.5f,
                1f,
            ),
            render(floatArrayOf(0.4f, 0.3f, 0.2f, 1f)) { vibrancy() },
        )
    }

    @Test
    fun colorUniformConversionPreservesHdrAndOutOfGamutValues() {
        val hdr =
            colorUniformComponents(Color(4f, 4f, 4f, colorSpace = ColorSpaces.LinearExtendedSrgb))
        assertTrue(hdr.all { it > 1f })
        val p3 = colorUniformComponents(Color(0f, 1f, 0f, colorSpace = ColorSpaces.DisplayP3))
        assertTrue(p3[0] < 0f)
        assertTrue(p3[1] > 1f)
        assertTrue(p3[2] < 0f)
    }

    @Test
    fun colorUniformIsNotPremultipliedTwice() {
        val shader =
            RuntimeShader(
                """
            layout(color) uniform float4 color;
            float4 main(float2 coord) { return float4(color.rgb * color.a, color.a); }
        """,
            )
        shader.setColorUniform("color", Color(0.8f, 0.4f, 0.2f, 0.5f))
        assertPixel(
            floatArrayOf(0.4f, 0.2f, 0.1f, 0.5f),
            renderShader(shader.asSkikoRuntimeShader().makeShader()),
        )
    }

    @Test
    fun nativeSkikoImageFilterCurrentlyClampsHdrWithoutBackdrop() {
        val identity =
            RuntimeShaderBuilder(
                RuntimeEffect.makeForShader(
                    """
            uniform shader content;
            float4 main(float2 p) { return content.eval(p); }
        """,
                ),
            )
        val source = constantShader(floatArrayOf(2f, 2f, 2f, 1f))
        assertPixel(
            floatArrayOf(1f, 1f, 1f, 1f),
            renderShader(source) {
                imageFilter = ImageFilter.makeRuntimeShader(identity, "content", null)
            },
        )
    }

    @Test
    fun tintModesMatchNativeSkiaForSdrInputs() {
        val composeModes =
            listOf(
                BlendMode.Clear,
                BlendMode.Src,
                BlendMode.Dst,
                BlendMode.SrcOver,
                BlendMode.DstOver,
                BlendMode.SrcIn,
                BlendMode.DstIn,
                BlendMode.SrcOut,
                BlendMode.DstOut,
                BlendMode.SrcAtop,
                BlendMode.DstAtop,
                BlendMode.Xor,
                BlendMode.Plus,
                BlendMode.Modulate,
                BlendMode.Multiply,
                BlendMode.Screen,
            )
        val nativeModes =
            listOf(
                SkiaBlendMode.CLEAR,
                SkiaBlendMode.SRC,
                SkiaBlendMode.DST,
                SkiaBlendMode.SRC_OVER,
                SkiaBlendMode.DST_OVER,
                SkiaBlendMode.SRC_IN,
                SkiaBlendMode.DST_IN,
                SkiaBlendMode.SRC_OUT,
                SkiaBlendMode.DST_OUT,
                SkiaBlendMode.SRC_ATOP,
                SkiaBlendMode.DST_ATOP,
                SkiaBlendMode.XOR,
                SkiaBlendMode.PLUS,
                SkiaBlendMode.MODULATE,
                SkiaBlendMode.MULTIPLY,
                SkiaBlendMode.SCREEN,
            )
        val tint = Color(0.2f, 0.4f, 0.6f, 0.5f)
        val input = floatArrayOf(0.3f, 0.15f, 0.1f, 0.75f)
        composeModes.indices.forEach { i ->
            // Skia returns null for the identity Dst filter, so this matrix covers modes that
            // Compose can wrap in a ColorFilter.
            if (composeModes[i] == BlendMode.Dst) return@forEach
            val actual =
                renderCached(input, listOf("BackdropTint0" to TintShader.source)) {
                    colorFilter(ColorFilter.tint(tint, composeModes[i]))
                }
            SkiaColorFilter.makeBlend(tint.toArgb(), nativeModes[i]).use { filter ->
                val expected = renderShader(constantShader(input)) { colorFilter = filter }
                assertPixel(expected, actual)
            }
        }
    }

    @Test
    fun tintKeepsExtendedColorAndPremultipliesOnce() {
        val hdr = Color(2f, 2f, 2f, 0.5f, ColorSpaces.ExtendedSrgb)
        assertPixel(
            floatArrayOf(0.5f, 0.5f, 0.5f, 0.25f),
            renderCached(
                floatArrayOf(0.25f, 0.25f, 0.25f, 0.5f),
                listOf("BackdropTint0" to TintShader.source),
            ) {
                colorFilter(ColorFilter.tint(hdr))
            },
        )
    }

    @Test
    fun successiveTintsKeepSeparateUniformsAndHdrPlus() {
        assertPixel(
            floatArrayOf(5f, 5f, 5f, 1f),
            renderCached(
                floatArrayOf(2f, 2f, 2f, 1f),
                listOf("BackdropTint0" to TintShader.source, "BackdropTint1" to TintShader.source),
            ) {
                colorFilter(ColorFilter.tint(Color(1f, 1f, 1f), BlendMode.Plus))
                colorFilter(
                    ColorFilter.tint(
                        Color(2f, 2f, 2f, colorSpace = ColorSpaces.ExtendedSrgb),
                        BlendMode.Plus,
                    ),
                )
            },
        )
    }

    @Test
    fun lightingPreservesHdrAndSourceAlpha() {
        assertPixel(
            floatArrayOf(1.5f, 1.5f, 1.5f, 0.5f),
            renderCached(
                floatArrayOf(1f, 1f, 1f, 0.5f),
                listOf("BackdropLighting0" to LightingShader.source),
            ) {
                colorFilter(ColorFilter.lighting(Color.White, Color.White))
            },
        )
    }

    @Test
    fun plainPaintKeepsExtendedRgbAndAlphaAtRendererBoundary() {
        val paint = ComposePaint()
        paint.setHdrColor(Color(2f, 2f, 2f, 0.5f, ColorSpaces.ExtendedSrgb))
        val native = paint.skiaPaint.color4f
        assertEquals(2f, native.r, 0.004f)
        assertEquals(2f, native.g, 0.004f)
        assertEquals(2f, native.b, 0.004f)
        assertEquals(0.5f, native.a, 0.004f)
    }

    private fun renderCached(
        input: FloatArray,
        shaders: List<Pair<String, String>>,
        effects: BackdropEffectScope.() -> Unit,
    ): FloatArray {
        val scope =
            object : BackdropEffectScopeImpl() {
                override val shape: Shape = RectangleShape
            }
        scope.size = Size(16f, 16f)
        scope.resolveEffects(effects)
        var shader = constantShader(input)
        for ([index, entry] in shaders.withIndex()) {
            val [key, source] = entry
            val builder =
                scope.obtainStageRuntimeShader(index, "$key#$index", source).asSkikoRuntimeShader()
            builder.child("content", shader)
            shader = builder.makeShader()
        }
        return renderShader(shader)
    }

    // Sample the cached colorFilter() shaders directly to isolate their output from clamping in
    // Skiko's ImageFilter intermediates.
    private fun constantShader(input: FloatArray): Shader =
        RuntimeShaderBuilder(
                RuntimeEffect.makeForShader(
                    """
            uniform float4 color;
            float4 main(float2 coord) { return color; }
        """,
                ),
            )
            .apply { uniform("color", input) }
            .makeShader()

    private fun render(input: FloatArray, effects: BackdropEffectScope.() -> Unit): FloatArray {
        val scope =
            object : BackdropEffectScopeImpl() {
                override val shape: Shape = RectangleShape
            }
        scope.size = Size(16f, 16f)
        scope.resolveEffects(effects)
        val shader =
            RuntimeShaderBuilder(
                    RuntimeEffect.makeForShader(
                        """
            uniform float4 color;
            float4 main(float2 coord) { return color; }
        """,
                    ),
                )
                .apply { uniform("color", input) }
                .makeShader()
        return renderShader(shader) {
            imageFilter = scope.passes.singleOrNull()?.effect?.skiaImageFilter
        }
    }

    private fun renderShader(
        shader: Shader,
        wholeSurface: Boolean = false,
        space: ColorSpace = ColorSpace.sRGB,
        configure: SkiaPaint.() -> Unit = {},
    ): FloatArray {
        val info = ImageInfo(16, 16, ColorType.RGBA_F16, ColorAlphaType.PREMUL, space)
        Surface.makeRaster(info).use { surface ->
            SkiaPaint().use { paint ->
                paint.configure()
                surface.canvas.saveLayer(
                    Canvas.SaveLayerRec(
                        paint = paint,
                        saveLayerFlags =
                            Canvas.SaveLayerFlags(Canvas.SaveLayerFlagsSet.F16ColorType),
                    ),
                )
                SkiaPaint().use { sourcePaint ->
                    sourcePaint.shader = shader
                    surface.canvas.drawRect(SkiaRect.makeWH(16f, 16f), sourcePaint)
                }
                surface.canvas.restore()
            }
            Bitmap().use { bitmap ->
                // RGBA_F16 retains alpha in native readback. RGBA_F32 maps to RGB_F16F16F16x.
                val readWidth = if (wholeSurface) 16 else 1
                val readHeight = if (wholeSurface) 16 else 1
                val readX = if (wholeSurface) 0 else 8
                val readY = if (wholeSurface) 0 else 8
                assertTrue(
                    bitmap.allocPixels(
                        ImageInfo(
                            readWidth,
                            readHeight,
                            ColorType.RGBA_F16,
                            ColorAlphaType.PREMUL,
                            space,
                        ),
                    ),
                )
                assertTrue(surface.readPixels(bitmap, readX, readY))
                val bytes =
                    requireNotNull(
                        bitmap.readPixels(
                            ImageInfo(
                                readWidth,
                                readHeight,
                                ColorType.RGBA_F16,
                                ColorAlphaType.PREMUL,
                                space,
                            ),
                            readWidth * 8,
                        ),
                    )
                val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder())
                return FloatArray(readWidth * readHeight * 4) {
                    halfToFloat(buffer.short.toInt() and 0xffff)
                }
            }
        }
    }

    private fun halfToFloat(bits: Int): Float {
        val sign = if (bits and 0x8000 == 0) 1f else -1f
        val exponent = (bits ushr 10) and 31
        val mantissa = bits and 1023
        return sign *
            when (exponent) {
                0 -> Math.scalb(mantissa.toFloat(), -24)
                31 -> if (mantissa == 0) Float.POSITIVE_INFINITY else Float.NaN
                else -> Math.scalb(1f + mantissa / 1024f, exponent - 15)
            }
    }

    private fun assertPixel(expected: FloatArray, actual: FloatArray, label: String = "") {
        expected.indices.forEach { index ->
            val message = if (label.isEmpty()) "Channel $index" else "$label channel $index"
            assertEquals(expected[index], actual[index], 0.004f, message)
        }
    }
}
