package top.ltfan.m3x.backdrop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import top.ltfan.math.Angle
import top.ltfan.math.AngleArc
import top.ltfan.math.CubicBezier
import top.ltfan.math.degrees

class AngleProfileTest {
    @Test
    fun constantProfileCoversEveryAngle() {
        val profile = AngleProfile.constant(.75f)
        assertTrue(profile.isConstant)
        assertEquals(.75f, profile.maximumResponse)
        for (angle in 0..359) assertEquals(.75f, profile.evaluate(angle.degrees), .000001f)
    }

    @Test
    fun responsesAreAbsoluteAndLaterEntriesWin() {
        val profile = angleProfile {
            response(ScreenAngle.Left, ScreenAngle.Top, 1f)
            response(ScreenAngle.Top, ScreenAngle.Right, 2f)
            response(45.degrees, 45.degrees, 3f)
        }
        assertEquals(1f, profile.evaluate(ScreenAngle.Left))
        assertEquals(2f, profile.evaluate(ScreenAngle.Right))
        assertEquals(3f, profile.evaluate(45.degrees))
        assertEquals(0f, profile.evaluate(ScreenAngle.Bottom))
        assertEquals(3f, profile.maximumResponse)
        assertFalse(profile.isConstant)
    }

    @Test
    fun crossZeroResponseKeepsOneContinuousCurve() {
        val profile = angleProfile {
            response(350.degrees, 10.degrees, 0f, 1f)
        }
        assertEquals(0f, profile.evaluate(350.degrees), .000001f)
        assertEquals(.5f, profile.evaluate(0.degrees), .000001f)
        assertEquals(1f, profile.evaluate(10.degrees), .000001f)
        assertEquals(0f, profile.evaluate(20.degrees), .000001f)
    }

    @Test
    fun rotationMovesIntervalsWithoutChangingTheirShape() {
        val profile = angleProfile { response(0.degrees, 90.degrees, .2f, .8f) }
        val rotated = profile.rotated(180.degrees)
        assertEquals(profile.evaluate(45.degrees), rotated.evaluate(225.degrees), .000001f)
        assertEquals(0f, rotated.evaluate(45.degrees), .000001f)
    }

    @Test
    fun mirrorReversesIntervalsAndCurves() {
        val curve = CubicBezier.unit(.2f, .1f, .7f, .9f).asUnitCurve()
        val profile = angleProfile { response(0.degrees, 90.degrees, .2f, .8f, curve) }
        val mirrored = profile.mirrored()
        assertEquals(profile.evaluate(30.degrees), mirrored.evaluate(150.degrees), .000001f)
        assertEquals(profile.evaluate(60.degrees), mirrored.evaluate(120.degrees), .000001f)
        val restored = mirrored.mirrored()
        for (angle in 0..359) {
            assertEquals(
                profile.evaluate(angle.degrees),
                restored.evaluate(angle.degrees),
                .000001f,
            )
        }
    }

    @Test
    fun coveredResponsesDoNotEnlargeTheEffectiveProfile() {
        val fullOverride = angleProfile {
            response(AngleArc.Full, 1f, 2f)
            response(AngleArc.Full, .25f)
        }
        assertTrue(fullOverride.isConstant)
        assertEquals(.25f, fullOverride.maximumResponse)
        assertEquals(.25f, fullOverride.evaluate(350.degrees))
        val arc = AngleArc(15.degrees, 20.degrees)
        val sameArc = angleProfile {
            response(arc, 1f)
            response(arc, .2f)
        }
        assertEquals(.2f, sameArc.maximumResponse)
        assertEquals(.2f, sameArc.evaluate(25.degrees))
        assertEquals(0f, sameArc.evaluate(0.degrees))
    }

    @Test
    fun completeAndMultipleTurnsUseTheFirstOccurrence() {
        val oneTurn = angleProfile { response(AngleArc.Full, .25f, .75f) }
        assertEquals(.25f, oneTurn.evaluate(0.degrees))
        assertEquals(.25f, oneTurn.evaluate(360.degrees))
        assertEquals(.5f, oneTurn.evaluate(180.degrees))
        assertTrue(oneTurn.evaluate(359.degrees) > .74f)
        val twoTurns = angleProfile { response(AngleArc(30.degrees, (-720).degrees), 0f, 2f) }
        assertEquals(0f, twoTurns.evaluate(30.degrees))
        assertEquals(.25f, twoTurns.evaluate(300.degrees), .000001f)
    }

    @Test
    fun invalidResponsesAndUnrepresentableSweepsAreRejected() {
        assertFailsWith<IllegalArgumentException> { AngleProfile.constant(-1f) }
        assertFailsWith<IllegalArgumentException> { AngleProfile.constant(Float.NaN) }
        assertFailsWith<IllegalArgumentException> {
            angleProfile { response(AngleArc(Angle.Zero, Angle.fromRadians(1e50)), 0f, 1f) }
        }
        assertFailsWith<IllegalArgumentException> {
            angleProfile { response(ScreenAngle.Left, ScreenAngle.Top, Float.NaN) }
        }
    }
}
