package top.ltfan.m3x.backdrop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.HighlightEnvironment
import top.ltfan.m3x.backdrop.highlight.HighlightLight
import top.ltfan.m3x.backdrop.highlight.HighlightProfile
import top.ltfan.m3x.backdrop.highlight.HighlightReflectionSampling
import top.ltfan.math.Angle
import top.ltfan.math.AngleArc
import top.ltfan.math.degrees

class HighlightConfigurationTest {
    @Test
    fun basicAndContourHaveIndependentDefaults() {
        val basic = Highlight.Basic()
        val contour = Highlight.Contour()
        assertEquals(1.dp, basic.width)
        assertEquals(1.dp, contour.width)
        assertEquals(2.8.dp, contour.height)
        assertEquals(16.dp, contour.reflectionDistance)
        assertEquals(1.8f, contour.environmentGain)
        assertEquals(.95f, contour.reflectionTint)
        assertEquals(1f, contour.specularGain)
        assertEquals(.18f, contour.maximumLuminanceGain)
        assertEquals(.08f, contour.diffuseGain)
        assertEquals(.4f, contour.roughness)
        assertEquals(HighlightEnvironment.None, contour.environment)
        assertEquals(HighlightReflectionSampling.Projected, contour.sampling)
        assertEquals(AngleProfile.constant(1f), contour.widthProfile)
        assertEquals(HighlightProfile.Default, contour.profile)
        assertEquals(
            listOf(90f, 270f, 0f, 180f),
            contour.lights.map { it.sourceAngle.degrees.toFloat() },
        )
        for ((light, intensity) in contour.lights.zip(listOf(.5f, .5f, .15f, .15f))) {
            assertEquals(intensity, light.color.alpha, .001f)
        }
        assertEquals(contour, Highlight.Default)
        assertEquals(contour, Highlight())
        assertEquals(contour, Highlight {})
        val custom = Highlight.Basic(width = 3.dp)
        assertEquals(custom.width, custom.copy(opacity = .5f).width)
    }

    @Test
    fun equalContourParametersHashTheSameAcrossSignedZero() {
        val positive = Highlight.Default.copy(opacity = 0f, diffuseGain = 0f)
        val negative = positive.copy(opacity = -0f, diffuseGain = -0f)
        assertEquals(positive, negative)
        assertEquals(positive.hashCode(), negative.hashCode())
        assertTrue(negative in hashSetOf(positive))
    }

    @Test
    fun contourRejectsInvalidPhysicalConfiguration() {
        assertFailsWith<IllegalArgumentException> { Highlight.Basic(width = Float.NaN.dp) }
        assertFailsWith<IllegalArgumentException> { Highlight(width = Float.NaN.dp) }
        assertFailsWith<IllegalArgumentException> { Highlight(width = (-1).dp) }
        assertFailsWith<IllegalArgumentException> { Highlight(height = Float.NaN.dp) }
        assertFailsWith<IllegalArgumentException> { Highlight(height = (-1).dp) }
        assertFailsWith<IllegalArgumentException> {
            Highlight(reflectionDistance = Float.NaN.dp)
        }
        assertFailsWith<IllegalArgumentException> {
            Highlight(reflectionDistance = (-1).dp)
        }
        assertFailsWith<IllegalArgumentException> {
            Highlight(environmentGain = Float.POSITIVE_INFINITY)
        }
        assertFailsWith<IllegalArgumentException> { Highlight(environmentGain = -0.1f) }
        assertFailsWith<IllegalArgumentException> { Highlight(specularGain = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { Highlight(specularGain = -.1f) }
        assertFailsWith<IllegalArgumentException> { Highlight(reflectionTint = 1.1f) }
        assertFailsWith<IllegalArgumentException> { Highlight(opacity = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { Highlight(opacity = 1.01f) }
        assertFailsWith<IllegalArgumentException> {
            Highlight(lights = listOf(HighlightLight(Angle.fromDegrees(Float.NaN))))
        }
        assertFailsWith<IllegalArgumentException> {
            Highlight(lights = listOf(HighlightLight(ScreenAngle.Left, Color.Unspecified)))
        }
    }

    @Test
    fun roughnessRequiresAFiniteScalarWithinZeroAndOne() {
        for (value in
            listOf(-.1f, 1.01f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException> { Highlight.Contour(roughness = value) }
            assertFailsWith<IllegalArgumentException> { Highlight(roughness = value) }
            assertFailsWith<IllegalArgumentException> { Highlight.Default.copy(roughness = value) }
            assertFailsWith<IllegalArgumentException> { Highlight { roughness = value } }
        }
        for (value in listOf(0f, .4f, 1f)) {
            assertEquals(value, Highlight.Contour(roughness = value).roughness)
            assertEquals(value, Highlight(roughness = value).roughness)
            assertEquals(value, Highlight.Default.copy(roughness = value).roughness)
            assertEquals(value, Highlight { roughness = value }.roughness)
        }
    }

    @Test
    fun diffuseGainRequiresAFiniteNonnegativeScalar() {
        for (value in listOf(-.1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY)) {
            assertFailsWith<IllegalArgumentException> { Highlight.Contour(diffuseGain = value) }
            assertFailsWith<IllegalArgumentException> { Highlight(diffuseGain = value) }
            assertFailsWith<IllegalArgumentException> {
                Highlight.Default.copy(diffuseGain = value)
            }
            assertFailsWith<IllegalArgumentException> { Highlight { diffuseGain = value } }
        }
        for (value in listOf(0f, .08f, 2f, Float.MAX_VALUE)) {
            assertEquals(value, Highlight.Contour(diffuseGain = value).diffuseGain)
            assertEquals(value, Highlight(diffuseGain = value).diffuseGain)
            assertEquals(value, Highlight.Default.copy(diffuseGain = value).diffuseGain)
            assertEquals(value, Highlight { diffuseGain = value }.diffuseGain)
        }
    }

    @Test
    fun environmentSamplingAndScalarInputsParticipateInCopyAndEquality() {
        val roughness = .7f
        val diffuse = .12f
        for (environmentMode in HighlightEnvironment.entries) {
            for (samplingMode in HighlightReflectionSampling.entries) {
                val contour = Highlight {
                    environment = environmentMode
                    sampling = samplingMode
                    this.roughness = roughness
                    diffuseGain = diffuse
                }
                val expected =
                    Highlight(
                        environment = environmentMode,
                        sampling = samplingMode,
                        roughness = roughness,
                        diffuseGain = diffuse,
                    )
                assertEquals(expected, contour)
                assertEquals(expected.hashCode(), contour.hashCode())
                assertEquals(contour, contour.copy())
                assertEquals(environmentMode, contour.component10())
                assertEquals(samplingMode, contour.component11())
                assertEquals(roughness, contour.component12())
                assertEquals(diffuse, contour.component13())
                assertTrue(contour.toString().contains("environment=$environmentMode"))
                assertTrue(contour.toString().contains("sampling=$samplingMode"))
            }
        }
        val contour = Highlight.Default
        assertNotEquals(contour, contour.copy(environment = HighlightEnvironment.Plane))
        assertNotEquals(contour, contour.copy(environment = HighlightEnvironment.ParallelLightBand))
        assertNotEquals(contour, contour.copy(sampling = HighlightReflectionSampling.Integrated))
        assertNotEquals(contour, contour.copy(roughness = roughness))
        assertNotEquals(contour, contour.copy(diffuseGain = diffuse))
    }

    @Test
    fun builderAndCopyRetainPhysicalInputsAndSnapshotCollections() {
        val customWidth = 3.dp
        val customHeight = 2.dp
        val layers = mutableListOf(HighlightLight(25.degrees, Color.Red.copy(alpha = .25f)))
        val angles = mutableSetOf(AngleArc.positiveBetween(ScreenAngle.Bottom, ScreenAngle.Bottom))
        val contour = Highlight {
            width = customWidth
            height = customHeight
            lights = layers
            disabledNormalAngles = angles
            specularGain = .5f
            reflectionTint = .8f
        }
        layers.clear()
        angles.clear()
        assertEquals(customWidth, contour.width)
        assertEquals(customHeight, contour.height)
        assertEquals(1, contour.lights.size)
        assertEquals(
            setOf(AngleArc.positiveBetween(ScreenAngle.Bottom, ScreenAngle.Bottom)),
            contour.disabledNormalAngles,
        )
        assertEquals(
            Highlight(
                width = customWidth,
                height = customHeight,
                lights = contour.lights,
                disabledNormalAngles = contour.disabledNormalAngles,
                opacity = .5f,
                specularGain = .5f,
                reflectionTint = .8f,
            ),
            contour.copy(opacity = .5f),
        )
        assertEquals(HighlightProfile.Default, contour.profile)
    }

    @Test
    fun disabledNormalAnglesParticipateInCopyDestructuringAndEquality() {
        val ranges =
            setOf(
                AngleArc.positiveBetween(20.degrees, 30.degrees),
                AngleArc.positiveBetween(ScreenAngle.Bottom, ScreenAngle.Bottom),
            )
        val contour = Highlight { disabledNormalAngles = ranges }
        val expected = Highlight.Contour(disabledNormalAngles = ranges)
        assertEquals(expected, contour)
        assertEquals(expected.hashCode(), contour.hashCode())
        assertEquals(expected.toString(), contour.toString())
        assertEquals(contour, contour.copy())
        assertEquals(ranges, contour.component8())
        assertEquals(contour.opacity, contour.component9())
        assertTrue(contour.toString().contains("disabledNormalAngles=$ranges"))
        assertNotEquals(contour, contour.copy(disabledNormalAngles = emptySet()))
    }
}
