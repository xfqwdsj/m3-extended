package top.ltfan.m3x.backdrop

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import top.ltfan.m3x.backdrop.highlight.HighlightProfile
import top.ltfan.math.AngleArc
import top.ltfan.math.CubicBezier
import top.ltfan.math.UnitCurve

class BackdropCurveTest {
    @Test
    fun cubicCurveKeepsExactEndpointsAndMatchesItsControls() {
        val curve = CubicBezier.unit(1f / 3f, 0f, 2f / 3f, 0f).asUnitCurve()
        assertEquals(0f, curve.transform(0f))
        assertEquals(1f, curve.transform(1f))
        assertEquals(0.125f, curve.transform(0.5f), 0.0001f)
        assertEquals(0.015625f, curve.transform(0.25f), 0.0001f)
        assertEquals(0.354f, curve.transform(0.7071f), 0.002f)
    }

    @Test
    fun linearAndDegenerateCubicAreIdentity() {
        assertEquals(0.37f, UnitCurve.Linear.transform(0.37f))
        val diagonal = CubicBezier.unit(0f, 0f, 1f, 1f).asUnitCurve()
        assertEquals(0.37f, diagonal.transform(0.37f), 0.0001f)
    }

    @Test
    fun customResponsesRemainUsableForCpuRamps() {
        val custom = UnitCurve { input ->
            val x = input.coerceIn(0.0, 1.0)
            x * x
        }
        val ramp = BackdropRamp(curve = custom, stops = 5)
        assertEquals(.25f, ramp.intensityAt(.5f))
        assertEquals(listOf(0f, .0625f, .25f, .5625f, 1f), ramp.intensities().toList())
        assertEquals(ramp, BackdropBlur.LayeredProgressive(8.dp, BackdropEdge.Top, ramp).ramp)
    }

    @Test
    fun shaderOnlyConfigurationsRejectAnUnsupportedResponse() {
        val custom = UnitCurve { input -> input.coerceIn(0.0, 1.0) }
        assertFailsWith<IllegalArgumentException> {
            BackdropBlur.Progressive(8.dp, BackdropEdge.Top, BackdropRamp(curve = custom))
        }
        assertFailsWith<IllegalArgumentException> { HighlightProfile.Curve(custom) }
        assertFailsWith<IllegalArgumentException> {
            angleProfile { response(AngleArc.Full, 0f, 1f, custom) }
        }
        assertEquals(
            .5f,
            angleProfile { response(AngleArc.Full, .5f, curve = custom) }.maximumResponse,
        )
    }

    @Test
    fun controlsMustBeFiniteAndTheCurveMustStayBounded() {
        assertEquals(.5f, CubicBezier.unit(.8f, 0f, .2f, 1f).asUnitCurve().transform(.5f), .0001f)
        assertEquals(.5f, CubicBezier.unit(0f, .8f, 1f, .2f).asUnitCurve().transform(.5f), .0001f)
        assertFailsWith<IllegalArgumentException> {
            CubicBezier.unit(0f, 2f, 1f, 1f).asUnitCurve()
        }
        assertFailsWith<IllegalArgumentException> {
            CubicBezier.unit(Float.NaN, 0f, 1f, 1f).asUnitCurve()
        }
    }
}
