package top.ltfan.m3x.backdrop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.effects.GlassPrograms
import top.ltfan.m3x.backdrop.effects.LensDirectionShader
import top.ltfan.m3x.backdrop.effects.bindMipPathField
import top.ltfan.m3x.backdrop.effects.blurFill
import top.ltfan.m3x.backdrop.effects.buildMipPathField
import top.ltfan.m3x.backdrop.effects.edgeBleed
import top.ltfan.m3x.backdrop.effects.mipAtlasSamplingShader
import top.ltfan.m3x.backdrop.effects.mipOptics
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.highlight
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry

class MipOpticsRenderingTest {
    @Test
    fun pathFieldPreservesHolesAcrossChunkBoundaries() {
        val cache = RuntimeShaderCacheImpl()
        val probe =
            RuntimeShader(
                """
            uniform shader pathField;
            float4 main(float2 p) {
                float d = pathField.eval(float2(p.x * 20.0, 20.0)).x;
                return float4(0.5 + d / 40.0, 0.0, 0.0, 1.0);
            }
        """,
            )
        for (count in listOf(2048, 1024, 510, 380, 250, 50)) {
            val path =
                Path().apply {
                    fillType = PathFillType.EvenOdd
                    moveTo(0f, 0f)
                    for (i in 1..count) lineTo(i.toFloat(), (i % 2).toFloat())
                    lineTo(count.toFloat(), 40f)
                    lineTo(0f, 40f)
                    close()
                    addRect(Rect(24f, 10f, 36f, 30f))
                }
            val geometry = BoundaryGeometry(Outline.Generic(path))
            assertTrue(geometry.segmentCount >= count)
            probe.bindMipPathField(
                "pathField",
                buildMipPathField(geometry, cache::obtainRuntimeShader),
            )
            val pixels = renderTestShader(probe, 3, 1, premultiplied = false)
            repeat(3) { i ->
                val d = geometry.nearestBoundary(Offset(i * 20f + 10f, 20f)).signedDistance
                assertEquals(.5f + d / 40f, pixels[i * 4], .01f)
            }
        }
    }

    @Test
    fun pathFieldPreservesSubpixelEndpointsAtLargeCoordinates() {
        val path = Path().apply { addRect(Rect(12000.25f, -5.75f, 12090.25f, 90.25f)) }
        val geometry = BoundaryGeometry(Outline.Generic(path))
        val probe =
            RuntimeShader(
                """
            uniform shader pathField;
            float4 main(float2 p) {
                float3 field = pathField.eval(p + float2(12001.0, 1.0)).xyz;
                return float4(-field.x * .5, -field.y, field.z, 1.0);
            }
            """,
            )
        val cache = RuntimeShaderCacheImpl()
        probe.bindMipPathField("pathField", buildMipPathField(geometry, cache::obtainRuntimeShader))
        val pixels = renderTestShader(probe, 1, 1, premultiplied = false)
        assertEquals(.625f, pixels[0], .001f)
        assertEquals(1f, pixels[1], .001f)
        assertEquals(0f, pixels[2], .001f)
    }

    @Test
    fun glassProgramsAvoidGlslSampleQualifier() {
        // Skia preserves struct field names when emitting GLSL ES 3.20.
        val reserved = Regex("""\bsample\b""")
        for (program in
            listOf(
                GlassPrograms.analytic,
                GlassPrograms.path,
                GlassPrograms.singlePath,
                GlassPrograms.cachedField,
                GlassPrograms.pathField,
                GlassPrograms.pagedField,
                GlassPrograms.pageSearch,
                GlassPrograms.opticalBake,
                GlassPrograms.mergeFields,
            )) {
            assertTrue(!reserved.containsMatchIn(program.source))
        }
    }

    @Test
    fun normalMixChangesDirectionIndependentlyOfAdditiveDepth() {
        val shader =
            RuntimeShader(
                LensDirectionShader +
                    """
                    half4 main(float2 coord) {
                        float2 direction = lensDirectionOf(float2(100.0, 50.0), float2(100.0, 50.0), float2(1.0, 0.0), 0.0);
                        return half4(direction, 0.0, 1.0);
                    }
                    """
                        .trimIndent(),
            )
        shader.setFloatUniform("normalMix", 0f)
        assertEquals(1f, renderTestShader(shader, 1, 1, premultiplied = false)[0], .01f)
        shader.setFloatUniform("normalMix", .5f)
        val result = renderTestShader(shader, 1, 1, premultiplied = false)
        assertEquals(.92388f, result[0], .01f)
        assertEquals(.38268f, result[1], .01f)
    }

    @Test
    fun sampledSourcePreservesCoordinatesAcrossOddExtentsAndScaleChanges() = runRenderTest {
        val revision = mutableIntStateOf(0)
        val policies =
            listOf(
                BackdropDownsample.Full,
                BackdropDownsample.Fixed(.25f),
                BackdropDownsample.Adaptive,
            )
        setContent {
            val source = rememberCanvasBackdrop {
                drawRect(Color.Blue, samplingBounds.topLeft, samplingBounds.size)
                drawRect(Color.Red, Offset(0f, 0f), Size(size.width / 3f, size.height))
            }
            Box(
                Modifier.size(103.dp, 79.dp).testTag("odd").drawBackdrop(
                    source,
                    { RectangleShape },
                ) {
                    mipOptics(
                        current,
                        3f,
                        lens = BackdropLens.None,
                        blurFill = BackdropBlurFill.None,
                        edgeBleed = BackdropEdgeBleed.None,
                        face = BackdropFace.None,
                        downsample = policies[revision.intValue],
                    )
                },
            )
        }
        for (index in policies.indices) {
            revision.intValue = index
            val image = onNodeWithTag("odd").captureToImage().toPixelMap()
            assertTrue(image[15, 40].red > .95f)
            assertTrue(image[48, 40].blue > .95f)
            assertTrue(image[98, 40].blue > .95f)
        }
    }

    @Test
    fun imageMipAtlasSamplingHonorsDecalAtTheSourceEdge() {
        val source =
            RuntimeShader(
                """
                half4 main(float2 coord) { return half4(1.0, 0.0, 0.0, 1.0); }
                """
                    .trimIndent(),
            )
        fun sample(edgeTreatment: Int, clampOnly: Boolean = false): FloatArray {
            val shader =
                RuntimeShader(
                    "uniform shader content;\n" +
                        mipAtlasSamplingShader(1, clampOnly) +
                        """
                        half4 main(float2 coord) {
                          float2 position = coord.x < 1.0 ? float2(-1.0, 4.0) : float2(4.0, 4.0);
                          return half4(atlasSample(position, 0.0));
                        }
                        """
                            .trimIndent(),
                )
            shader.bindTestInput("content", source)
            shader.setFloatUniform("atlasBaseSize", 8f, 8f)
            shader.setFloatUniform("atlasRect0", 0f, 0f, 8f, 8f)
            shader.setFloatUniform("atlasLastLevel", 0f)
            shader.setFloatUniform("sourceTexels", 0f, 0f, 8f, 8f)
            if (!clampOnly) shader.setIntUniform("edgeTreatment", edgeTreatment)
            return renderTestShader(shader, 2, 1, premultiplied = false)
        }
        val clamp = sample(0)
        assertContentEquals(clamp, sample(0, clampOnly = true))
        val decal = sample(3)
        assertTrue(clamp[3] > .9f, "Clamp retains the edge texel")
        assertTrue(decal[3] < .01f, "Decal exposes transparent exterior")
        assertTrue(decal[7] > .9f, "Decal still samples inside the source")
    }

    @Test
    fun consumersOfOneSourceShareOnePyramidBuildPerFrame() = runRenderTest {
        lateinit var renderer: BackdropRenderer
        var maximumFrameBuilds = 0
        setContent {
            val native = LocalGraphicsContext.current
            val graphics = remember(native) { native }
            renderer = remember(graphics) { BackdropRenderer { graphics } }
            Canvas(Modifier.size(96.dp, 64.dp).testTag("shared-mip")) {
                val graph =
                    BackdropRenderScope(this, Size(96f, 64f), RectangleShape, layoutDirection)
                val source = graph.input
                val first = graph.image {
                    replace(source)
                    mipOptics(
                        input = current,
                        blurRadius = 8f,
                        lens = BackdropLens.None,
                        blurFill = BackdropBlurFill.None,
                        edgeBleed = BackdropEdgeBleed.None,
                        face = BackdropFace.None,
                    )
                    clipSurface()
                }
                val second = graph.image {
                    replace(source)
                    mipOptics(
                        input = current,
                        blurRadius = 32f,
                        lens = BackdropLens.None,
                        blurFill = BackdropBlurFill.None,
                        edgeBleed = BackdropEdgeBleed.None,
                        face = BackdropFace.None,
                    )
                    clipSurface()
                }
                graph.draw(first)
                graph.draw(second)
                renderer.resolve(graph, Rect(0f, 0f, 96f, 64f))
                renderer.beginFrame()
                val before = renderer.mipPyramidBuildCount
                renderer.draw(this) { bounds -> drawRect(Color.Red, bounds.topLeft, bounds.size) }
                maximumFrameBuilds =
                    maxOf(maximumFrameBuilds, renderer.mipPyramidBuildCount - before)
            }
        }
        val image = onNodeWithTag("shared-mip").captureToImage().toPixelMap()
        assertTrue(image[48, 32].red > .9f)
        assertEquals(1, maximumFrameBuilds)
        assertEquals(1, renderer.mipPyramidEntryCount)
        runOnIdle { renderer.close() }
        assertEquals(0, renderer.mipPyramidEntryCount)
    }

    @Test
    fun mipOpticsCompilesAtOddSizeAndKeepsCoverageAtTheSurface() = runRenderTest {
        setContent {
            val source = rememberCanvasBackdrop {
                drawRect(Color(0xFF235F8C))
                drawRect(
                    Color(0xFFE7B34A),
                    Offset(12f, 0f),
                    Size(12f, size.height),
                )
                drawRect(
                    Color(0xFFDDE8EF),
                    Offset(48f, 0f),
                    Size(8f, size.height),
                )
            }
            Box(
                Modifier.size(95.dp, 73.dp).testTag("mip").drawBackdrop(
                    source,
                    { RoundedCornerShape(20.dp) },
                ) {
                    val original = current
                    mipOptics(
                        input = original,
                        blurRadius = 5f,
                        lens = BackdropLens(0.dp, 0.dp, profile = BackdropLens.Profile.Regular),
                        blurFill =
                            BackdropBlurFill(
                                radius = 8.dp,
                                lighten = .9f,
                                normal = .5f,
                            ),
                        edgeBleed =
                            BackdropEdgeBleed(
                                height = 0.dp,
                                amount = 0.dp,
                                blurRadius = 0.dp,
                                face =
                                    BackdropFace(
                                        saturation = 1.2f,
                                        black = .4f,
                                        white = 1.03f,
                                        fill = Color.White.copy(alpha = .2f),
                                    ),
                                profile = BackdropEdgeBleed.Profile.Regular,
                            ),
                        face =
                            BackdropFace(
                                saturation = 1.2f,
                                black = .4f,
                                white = 1.03f,
                                fill = Color.White.copy(alpha = .2f),
                            ),
                    )
                    clipSurface()
                },
            )
        }
        val pixels = onNodeWithTag("mip").captureToImage().toPixelMap()
        assertTrue(pixels[47, 36].alpha > .99f, "The material covers its center")
        assertTrue(pixels[0, 0].alpha < .02f, "The rounded silhouette clips the optical output")
    }

    @Test
    fun keyFillSharpAndDiffuseUseThePostMaterialDestination() = runRenderTest {
        setContent {
            val source = rememberCanvasBackdrop {}
            Column {
                Box(
                    Modifier.size(64.dp).testTag("key-fill").drawBackdrop(
                        source,
                        { RoundedCornerShape(0.dp) },
                    ) {
                        fill(Color.Black)
                        highlight(Highlight.KeyFill())
                    },
                )
                Box(
                    Modifier.size(64.dp).testTag("key-fill-tail").drawBackdrop(
                        source,
                        { RoundedCornerShape(0.dp) },
                    ) {
                        fill(Color.Black)
                        highlight(Highlight.KeyFill(includeDiffuse = true))
                    },
                )
                Box(
                    Modifier.size(64.dp).testTag("key-fill-clear").drawBackdrop(
                        source,
                        { RoundedCornerShape(0.dp) },
                    ) {
                        fill(Color.Black)
                        highlight(Highlight.KeyFill(clear = true))
                    },
                )
            }
        }
        val sharp = onNodeWithTag("key-fill").captureToImage().toPixelMap()
        val diffuse = onNodeWithTag("key-fill-tail").captureToImage().toPixelMap()
        val clear = onNodeWithTag("key-fill-clear").captureToImage().toPixelMap()
        assertTrue(
            sharp[32, 0].red > .02f,
            "Sharp key fill lights the edge: top=${sharp[32, 0]} inner=${sharp[32, 1]} tail=${diffuse[32, 5]} center=${sharp[32, 32]}",
        )
        assertTrue(
            diffuse[32, 5].red > sharp[32, 5].red + .002f,
            "Diffuse key fill extends inward: sharp=${sharp[32, 5]} diffuse=${diffuse[32, 5]}",
        )
        assertTrue(sharp[32, 32].red < .02f, "The highlight stays on the contour")
        assertTrue(
            clear[32, 0].red > sharp[32, 0].red + .02f,
            "The Clear matrix produces its own vibrant result: regular=${sharp[32, 0]} clear=${clear[32, 0]}",
        )
    }

    @Test
    fun regularFaceKeepsPageColorIdentity() = runRenderTest {
        setContent {
            val blueSource = rememberCanvasBackdrop { drawRect(Color.Blue) }
            val redSource = rememberCanvasBackdrop { drawRect(Color.Red) }
            Column {
                for ([tag, source] in listOf("blue" to blueSource, "red" to redSource)) {
                    Box(
                        Modifier.size(64.dp).testTag("regular-color-$tag").drawBackdrop(
                            source,
                            { RoundedCornerShape(16.dp) },
                        ) {
                            mipOptics(
                                input = current,
                                blurRadius = 5f,
                                lens =
                                    BackdropLens(
                                        0.dp,
                                        0.dp,
                                        profile = BackdropLens.Profile.Regular,
                                    ),
                                blurFill =
                                    BackdropBlurFill(
                                        radius = 8.dp,
                                        lighten = .9f,
                                        normal = .5f,
                                    ),
                                edgeBleed =
                                    BackdropEdgeBleed(
                                        height = 0.dp,
                                        amount = 0.dp,
                                        blurRadius = 0.dp,
                                        face = regularFace,
                                        profile = BackdropEdgeBleed.Profile.Regular,
                                    ),
                                face = regularFace,
                            )
                            clipSurface()
                        },
                    )
                }
            }
        }
        val blue = onNodeWithTag("regular-color-blue").captureToImage().toPixelMap()[32, 32]
        val redResult = onNodeWithTag("regular-color-red").captureToImage().toPixelMap()[32, 32]
        assertTrue(
            blue.blue > redResult.blue && redResult.red > blue.red,
            "The material must retain the sampled page hue: blue=$blue red=$redResult",
        )
    }

    @Test
    fun customEdgeAndInteriorShareTheFaceResponseOnUniformInput() = runRenderTest {
        val face = BackdropFace(saturation = 1.3f, luminanceRollOff = .65f)
        setContent {
            val source = rememberCanvasBackdrop {
                drawRect(Color(0xFF8CAED2), samplingBounds.topLeft, samplingBounds.size)
            }
            Box(
                Modifier.size(96.dp).testTag("edge-face").drawBackdrop(source, { RectangleShape }) {
                    mipOptics(
                        input = current,
                        blurRadius = 0f,
                        lens = BackdropLens.None,
                        blurFill = BackdropBlurFill.None,
                        edgeBleed =
                            BackdropEdgeBleed(
                                height = 24.dp,
                                amount = 0.dp,
                                blurRadius = 0.dp,
                                face = face,
                                useDarkenBlending = false,
                            ),
                        face = face,
                    )
                    clipSurface()
                },
            )
        }
        val pixels = onNodeWithTag("edge-face").captureToImage().toPixelMap()
        val edge = pixels[48, 2]
        val center = pixels[48, 48]
        assertTrue(center.alpha > .99f && center.blue > center.red)
        assertEquals(center.blue, edge.blue, 1.01f / 255f)
    }

    @Test
    fun darkRegularRollOffSwitchesAbove128Dp() = runRenderTest {
        val face =
            BackdropFace(
                saturation = 1.3f,
                black = .125f,
                white = 1.125f,
                luminanceRollOff = .4f,
                largeLuminanceRollOff = .65f,
            )
        setContent {
            val source = rememberCanvasBackdrop { drawRect(Color(.6f, .6f, .6f)) }
            Column {
                Box(
                    Modifier.size(128.dp).testTag("dark-small").drawBackdrop(
                        source,
                        { RectangleShape },
                    ) {
                        mipOptics(
                            input = current,
                            blurRadius = 0f,
                            lens = BackdropLens.None,
                            blurFill = BackdropBlurFill.None,
                            edgeBleed = BackdropEdgeBleed.None,
                            face = face,
                        )
                        clipSurface()
                    },
                )
                Box(
                    Modifier.size(129.dp).testTag("dark-large").drawBackdrop(
                        source,
                        { RectangleShape },
                    ) {
                        mipOptics(
                            input = current,
                            blurRadius = 0f,
                            lens = BackdropLens.None,
                            blurFill = BackdropBlurFill.None,
                            edgeBleed = BackdropEdgeBleed.None,
                            face = face,
                        )
                        clipSurface()
                    },
                )
            }
        }
        val small = onNodeWithTag("dark-small").captureToImage().toPixelMap()[32, 32]
        val large = onNodeWithTag("dark-large").captureToImage().toPixelMap()[52, 52]
        assertTrue(
            small.red > large.red + .04f,
            "Dark roll-off must reach its panel endpoint above 128 dp: small=$small large=$large",
        )
    }

    private val regularFace =
        BackdropFace(
            saturation = 1.2f,
            black = .4f,
            white = 1.03f,
            fill = Color.White.copy(alpha = .2f),
        )

    @Test
    fun standaloneBlurFillAndEdgeBleedUseTheOriginalSource() = runRenderTest {
        setContent {
            val fillSource = rememberCanvasBackdrop {
                drawRect(Color.Red)
                var x = 0f
                while (x < size.width) {
                    drawRect(Color.Blue, Offset(x, 0f), Size(1f, size.height))
                    x += 2f
                }
            }
            val edgeSource = rememberCanvasBackdrop {
                drawRect(Color.White)
                drawRect(Color.Black, Offset(32f, 0f), Size(32f, size.height))
            }
            Column {
                Box(
                    Modifier.size(64.dp, 32.dp).testTag("fill-control").drawBackdrop(
                        fillSource,
                        { RectangleShape },
                    ) {
                        clipSurface()
                    },
                )
                Box(
                    Modifier.size(64.dp, 32.dp).testTag("fill-only").drawBackdrop(
                        fillSource,
                        { RectangleShape },
                    ) {
                        blurFill(current, BackdropBlurFill(radius = 24.dp, normal = 1f))
                        clipSurface()
                    },
                )
                Box(
                    Modifier.size(64.dp, 32.dp).testTag("bleed-control").drawBackdrop(
                        edgeSource,
                        { RectangleShape },
                    ) {
                        clipSurface()
                    },
                )
                Box(
                    Modifier.size(64.dp, 32.dp).testTag("bleed-only").drawBackdrop(
                        edgeSource,
                        { RectangleShape },
                    ) {
                        edgeBleed(
                            current,
                            BackdropEdgeBleed(
                                height = 12.dp,
                                amount = 40.dp,
                                blurRadius = 0.dp,
                                opacity = .75f,
                            ),
                        )
                        clipSurface()
                    },
                )
            }
        }
        val fillControl = onNodeWithTag("fill-control").captureToImage().toPixelMap()
        val fillOnly = onNodeWithTag("fill-only").captureToImage().toPixelMap()
        assertTrue(
            fillOnly[17, 16].red < fillControl[17, 16].red - .05f,
            "Blur fill reads the larger-radius source: control=${fillControl[17, 16]} fill=${fillOnly[17, 16]}",
        )
        val bleedControl = onNodeWithTag("bleed-control").captureToImage().toPixelMap()
        val bleedOnly = onNodeWithTag("bleed-only").captureToImage().toPixelMap()
        assertTrue(
            bleedOnly[1, 16].red < bleedControl[1, 16].red - .05f,
            "Edge bleed samples the displaced source: control=${bleedControl[1, 16]} bleed=${bleedOnly[1, 16]}",
        )
    }

    @Test
    fun outerRefractionUsesPremultipliedSourceAlpha() = runRenderTest {
        setContent {
            val source = rememberCanvasBackdrop { drawRect(Color.Red.copy(alpha = .4f)) }
            Column {
                Box(
                    Modifier.size(64.dp).testTag("identity-alpha").drawBackdrop(
                        source,
                        { RectangleShape },
                    ) {
                        mipOptics(
                            input = current,
                            blurRadius = 0f,
                            lens = BackdropLens.None,
                            blurFill = BackdropBlurFill.None,
                            edgeBleed = BackdropEdgeBleed.None,
                            face = BackdropFace.None,
                        )
                        clipSurface()
                    },
                )
                Box(
                    Modifier.size(64.dp).testTag("outer-alpha").drawBackdrop(
                        source,
                        { RectangleShape },
                    ) {
                        mipOptics(
                            input = current,
                            blurRadius = 0f,
                            lens =
                                BackdropLens(
                                    refractionHeight = 0.dp,
                                    refractionAmount = 0.dp,
                                    outerRefractionHeight = 8.dp,
                                    outerRefractionAmount = 8.dp,
                                    refractionOpacity = 1f,
                                ),
                            blurFill = BackdropBlurFill.None,
                            edgeBleed = BackdropEdgeBleed.None,
                            face = BackdropFace.None,
                        )
                        clipSurface()
                    },
                )
            }
        }
        val identity = onNodeWithTag("identity-alpha").captureToImage().toPixelMap()
        val pixels = onNodeWithTag("outer-alpha").captureToImage().toPixelMap()
        assertTrue(
            identity[32, 32].alpha > .99f,
            "The mip optic face covers transparent source pixels: ${identity[32, 32]}",
        )
        assertTrue(
            pixels[0, 32].alpha < .9f,
            "The outer sample retains premultiplied source alpha at the boundary: ${pixels[0, 32]}",
        )
        assertTrue(
            pixels[32, 32].alpha > .99f,
            "The inner material face remains covered away from the blend: ${pixels[32, 32]}",
        )
    }

    @Test
    fun chromaticAberrationCompilesAgainstTheMipSource() = runRenderTest {
        setContent {
            val source = rememberCanvasBackdrop {
                drawRect(Color.Black)
                for (y in 0 until 64 step 8) {
                    for (x in 0 until 64 step 8) {
                        val color =
                            when ((x / 8 + y / 8) % 3) {
                                0 -> Color.Red
                                1 -> Color.Green
                                else -> Color.Blue
                            }
                        drawRect(
                            color,
                            Offset(x.toFloat(), y.toFloat()),
                            Size(8f, 8f),
                        )
                    }
                }
            }
            Column {
                Box(
                    Modifier.size(64.dp).testTag("chromatic-control").drawBackdrop(
                        source,
                        { RectangleShape },
                    ) {
                        mipOptics(
                            input = current,
                            blurRadius = 0f,
                            lens =
                                BackdropLens(
                                    refractionHeight = 12.dp,
                                    refractionAmount = 24.dp,
                                    chromaticAberrationAmount = 16.dp,
                                ),
                            blurFill = BackdropBlurFill.None,
                            edgeBleed = BackdropEdgeBleed.None,
                            face = BackdropFace.None,
                        )
                        clipSurface()
                    },
                )
                Box(
                    Modifier.size(64.dp).testTag("chromatic").drawBackdrop(
                        source,
                        { RectangleShape },
                    ) {
                        mipOptics(
                            input = current,
                            blurRadius = 0f,
                            lens =
                                BackdropLens(
                                    refractionHeight = 12.dp,
                                    refractionAmount = 24.dp,
                                    chromaticAberration = true,
                                    chromaticAberrationAmount = 16.dp,
                                ),
                            blurFill = BackdropBlurFill.None,
                            edgeBleed = BackdropEdgeBleed.None,
                            face = BackdropFace.None,
                        )
                        clipSurface()
                    },
                )
            }
        }
        val control = onNodeWithTag("chromatic-control").captureToImage().toPixelMap()
        val pixels = onNodeWithTag("chromatic").captureToImage().toPixelMap()
        assertTrue(pixels[32, 32].alpha > .99f, "Chromatic refraction covers the interior")
        val differs =
            (0 until pixels.width).any { x ->
                (0 until pixels.height).any { y -> pixels[x, y] != control[x, y] }
            }
        assertTrue(
            differs,
            "The spectral path differs from scalar refraction",
        )
    }

    @Test
    fun pureL0SkipsAtlasLayersAndReleasesThemWhenBlurReturns() = runRenderTest {
        val revision = mutableIntStateOf(0)
        val active = mutableSetOf<GraphicsLayer>()
        lateinit var renderer: BackdropRenderer
        setContent {
            val native = LocalGraphicsContext.current
            val graphics =
                remember(native) {
                    object : GraphicsContext by native {
                        override fun createGraphicsLayer() =
                            native.createGraphicsLayer().also(active::add)

                        override fun releaseGraphicsLayer(layer: GraphicsLayer) {
                            assertTrue(active.remove(layer))
                            native.releaseGraphicsLayer(layer)
                        }
                    }
                }
            renderer = remember(graphics) { BackdropRenderer { graphics } }
            DisposableEffect(renderer) { onDispose { renderer.close() } }
            Canvas(Modifier.size(31.dp, 33.dp).testTag("pure-l0")) {
                val graph =
                    BackdropRenderScope(this, Size(31f, 33f), RectangleShape, layoutDirection)
                val source = graph.current
                val output = graph.image {
                    replace(source)
                    mipOptics(
                        input = source,
                        blurRadius = revision.intValue.toFloat(),
                        lens = BackdropLens.None,
                        blurFill = BackdropBlurFill.None,
                        edgeBleed = BackdropEdgeBleed.None,
                        face = BackdropFace.None,
                    )
                }
                graph.replace(output)
                renderer.resolve(graph, Rect(0f, 0f, 31f, 33f))
                renderer.beginFrame()
                renderer.draw(this) { bounds -> drawRect(Color.Red, bounds.topLeft, bounds.size) }
            }
        }
        val node = onNodeWithTag("pure-l0")
        val direct = node.captureToImage().toPixelMap()
        assertTrue(direct[16, 16].red > .99f)
        val directLayers = active.size

        runOnIdle { revision.intValue = 8 }
        node.captureToImage()
        assertTrue(active.size > directLayers, "A blur consumes pyramid levels")

        runOnIdle { revision.intValue = 0 }
        node.captureToImage()
        assertEquals(active.size, directLayers, "Returning to pure L0 releases pyramid levels")
    }
}
