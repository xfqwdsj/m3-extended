package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.IntRect
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.bindBevelSpecular
import top.ltfan.m3x.backdrop.highlight.bindHighlightLuminance
import top.ltfan.m3x.backdrop.highlight.keyFillHighlightTileShader
import top.ltfan.m3x.backdrop.highlight.physicalHighlightTileShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.bindBoundary
import top.ltfan.m3x.backdrop.internal.shaderUniformCapacity

class PhysicalHighlightShaderTest : PlatformGraphicsTest() {
    @Test
    fun keyFillCompilesWithBothSdfEncodings() {
        val path =
            Path().apply {
                moveTo(0f, 0f)
                lineTo(40f, 0f)
                lineTo(20f, 12f)
                lineTo(40f, 24f)
                lineTo(0f, 24f)
                close()
            }
        val boundary = BoundaryGeometry(Outline.Generic(path))
        val capacity = shaderUniformCapacity(boundary.segmentCount)
        for (validityMask in listOf(false, true)) {
            RuntimeShader(
                keyFillHighlightTileShader(
                    boundary = boundary,
                    segmentCapacity = capacity,
                    segmentGroupSize = boundary.segmentGroupSize(capacity),
                    certifiedNormalsOnly = false,
                    useSdf = true,
                    usesSdfValidityMask = validityMask,
                    exclusionCount = 1,
                    includeDiffuse = true,
                ),
            )
        }
    }

    @Test
    fun scalarDiffuseAndRoughnessAreIndependentOfBoundaryOrientation() {
        val boundary = BoundaryGeometry(Outline.Rectangle(Rect(0f, 0f, 5f, 1f)))
        val source =
            physicalHighlightTileShader(boundary)
                .replace(
                    "return shadeAt(coord);",
                    """
                    float2 outward = coord.x < 1.0 ? float2(0.0, -1.0) :
                        (coord.x < 2.0 ? float2(1.0, 0.0) :
                        (coord.x < 3.0 ? float2(0.0, 1.0) :
                        (coord.x < 4.0 ? float2(-1.0, 0.0) : float2(0.707106781, -0.707106781))));
                    float3 normal = float3(outward, 1.0) * 0.707106781;
                    return half4(diffuseGain, specularParameters.x / 32.0,
                        directionalLampResponse(dot(normal.xy, outward), normal.z), 1.0);
                    """
                        .trimIndent(),
                )
        for (roughness in listOf(0f, .4f, 1f)) {
            for (diffuseGain in listOf(0f, .08f, .3f)) {
                val config =
                    Highlight(roughness = roughness, diffuseGain = diffuseGain, specularGain = .5f)
                val shader = RuntimeShader(source)
                boundary.configureShader(shader)
                shader.setFloatUniform("tileBounds", 0f, 0f, 5f, 1f)
                shader.setFloatUniform("diffuseGain", config.diffuseGain)
                shader.bindBevelSpecular(config.roughness, config.specularGain)
                val exponent = 32f / (1f + 7f * roughness * roughness)
                val expected =
                    .70710677f * (diffuseGain + config.specularGain * (exponent + 2f) / 34f)
                val pixels = renderTestShader(shader, 5, 1)
                for (index in 0 until 5) {
                    assertTrue(abs(pixels[index * 4] - diffuseGain) < .001f)
                    assertTrue(abs(pixels[index * 4 + 1] - exponent / 32f) < .001f)
                    val actual = pixels[index * 4 + 2]
                    assertTrue(
                        abs(actual - expected) < .001f,
                        "roughness=$roughness diffuseGain=$diffuseGain orientation=$index actual=$actual expected=$expected",
                    )
                }
            }
        }
    }

    @Test
    fun certifiedSignedNearestMatchesContainment() {
        val paths =
            listOf(
                Path().apply {
                    moveTo(15f, 10f)
                    lineTo(125f, 10f)
                    lineTo(125f, 70f)
                    lineTo(15f, 70f)
                    close()
                },
                Path().apply { addOval(Rect(15f, 10f, 125f, 70f)) },
                Path().apply {
                    moveTo(15f, 10f)
                    lineTo(125f, 10f)
                    lineTo(125f, 70f)
                    lineTo(80f, 70f)
                    lineTo(80f, 30f)
                    lineTo(60f, 30f)
                    lineTo(60f, 70f)
                    lineTo(15f, 70f)
                    close()
                },
                Path().apply {
                    moveTo(10f, 10f)
                    lineTo(60f, 10f)
                    lineTo(60f, 65f)
                    lineTo(10f, 65f)
                    close()
                    moveTo(80f, 15f)
                    lineTo(125f, 15f)
                    lineTo(125f, 70f)
                    lineTo(80f, 70f)
                    close()
                },
            )
        var certifiedCount = 0
        for (path in paths) {
            val boundary = BoundaryGeometry(Outline.Generic(path))
            val certified = boundary.certifiesNormalsFor(Size(125f, 70f))
            if (certified) certifiedCount++
            val capacity = shaderUniformCapacity(boundary.segmentCount)
            val group = boundary.segmentGroupSize(capacity)
            val source =
                physicalHighlightTileShader(
                        boundary = boundary,
                        segmentCapacity = capacity,
                        segmentGroupSize = group,
                        certifiedNormalsOnly = certified,
                    )
                    .replace(
                        "return shadeAt(coord);",
                        "float4 boundarySample = signedNearestBoundaryForHighlight(p); return half4(boundarySample.x >= 0.0 ? 1.0 : 0.0, 0.0, 0.0, 1.0);",
                    )
            val shader = RuntimeShader(source)
            boundary.bindBoundary(shader, capacity, group)
            shader.setFloatUniform("maximumBandWidth", 200f)
            shader.setFloatUniform("tileBounds", 0f, 0f, 140f, 80f)
            val pixels = renderTestShader(shader, 140, 80)
            for (y in 0 until 70) for (x in 0 until 125) {
                val point = Offset(x + .5f, y + .5f)
                if (boundary.nearestBoundary(point).distance < .01f) continue
                val actual = pixels[(y * 140 + x) * 4] > .5f
                assertEquals(actual, boundary.contains(point), "point=$point actual=$actual")
            }
        }
        assertTrue(certifiedCount >= 2)
    }

    @Test
    fun configuredSampleCountsReachNarrowAndWideBevels() {
        val boundary = BoundaryGeometry(Outline.Rectangle(Rect(0f, 0f, 24f, 24f)))

        fun alpha(width: Float, edgeSamples: Int, interiorSamples: Int): Float {
            val shader =
                RuntimeShader(
                    physicalHighlightTileShader(
                        boundary,
                        edgeSamples = edgeSamples,
                        interiorSamples = interiorSamples,
                    ),
                )
            boundary.bindBoundary(shader, capacity = 0, groupSize = 0)
            shader.setFloatUniform("tileBounds", 0f, 0f, 24f, 24f)
            shader.setFloatUniform("width", width)
            shader.setFloatUniform("height", width * .25f)
            shader.setFloatUniform("maximumBandWidth", width)
            shader.setFloatUniform("constantWidthResponse", 1f)
            shader.setFloatUniform("diffuseGain", 1f)
            shader.bindBevelSpecular(0f, 0f)
            shader.bindHighlightLuminance(.18f)
            shader.setIntUniform("activeLightCount", 1)
            shader.setFloatUniform("lightDirections", 0f, -1f)
            shader.setFloatUniform("lightColors", 1f, 1f, 1f, 1f)
            return renderTestShader(shader, 24, 24)[10 * 4 + 3]
        }

        val narrowDefault = alpha(.8f, edgeSamples = 1, interiorSamples = 1)
        val narrowRefined = alpha(.8f, edgeSamples = 16, interiorSamples = 1)
        assertTrue(abs(narrowDefault - narrowRefined) > .001f, "$narrowDefault vs $narrowRefined")
        val wideDefault = alpha(4f, edgeSamples = 4, interiorSamples = 1)
        val wideRefined = alpha(4f, edgeSamples = 4, interiorSamples = 16)
        assertTrue(abs(wideDefault - wideRefined) > .0002f, "$wideDefault vs $wideRefined")
    }

    @Test
    fun boundarySubdivisionUsesTheRequestedFlatness() {
        val shape =
            Outline.Generic(
                Path().apply {
                    moveTo(0f, 50f)
                    cubicTo(0f, 0f, 100f, 0f, 100f, 50f)
                    lineTo(100f, 60f)
                    lineTo(0f, 60f)
                    close()
                },
            )
        val coarse = BoundaryGeometry(shape, flatness = .2f)
        val fine = BoundaryGeometry(shape, flatness = .05f)
        assertTrue(fine.segmentCount > coarse.segmentCount)
    }

    @Test
    fun diagonalThinBevelUsesProjectedPixelCoverage() {
        val path =
            Path().apply {
                moveTo(20f, 0f)
                lineTo(80f, 60f)
                lineTo(0f, 60f)
                close()
            }
        val boundary = BoundaryGeometry(Outline.Generic(path))
        val capacity = shaderUniformCapacity(boundary.segmentCount)
        val group = boundary.segmentGroupSize(capacity)
        val shader =
            RuntimeShader(
                physicalHighlightTileShader(
                    boundary = boundary,
                    segmentCapacity = capacity,
                    segmentGroupSize = group,
                    lightCapacity = 1,
                    smoothstepProfile = false,
                ),
            )
        boundary.bindBoundary(shader, capacity, group)
        shader.setFloatUniform("tileBounds", 0f, 0f, 80f, 60f)
        shader.setFloatUniform("constantWidthResponse", 1f)
        shader.setFloatUniform("profileCurve", 0f, 0f, 1f, 1f)
        shader.setFloatUniform("diffuseGain", 1f)
        shader.bindBevelSpecular(0f, 0f)
        shader.bindHighlightLuminance(.18f)
        shader.setIntUniform("activeLightCount", 1)
        shader.setFloatUniform("lightDirections", .70710677f, -.70710677f)
        shader.setFloatUniform("lightColors", 1f, 1f, 1f, 1f)
        fun alpha(width: Float): Float {
            shader.setFloatUniform("width", width)
            shader.setFloatUniform("height", width)
            shader.setFloatUniform("maximumBandWidth", width)
            return renderTestShader(shader, 80, 60, tiles = listOf(IntRect(30, 10, 31, 11)))[
                (10 * 80 + 30) * 4 + 3]
        }
        val full = alpha(4f)
        val narrow = alpha(.2f)
        val expected = 1f - (1f - .2f * sqrt(2f)) * (1f - .2f * sqrt(2f))
        assertTrue(full > .01f)
        assertTrue(
            abs(narrow / full - expected) < .005f,
            "ratio=${narrow / full} expected=$expected",
        )
    }
}
