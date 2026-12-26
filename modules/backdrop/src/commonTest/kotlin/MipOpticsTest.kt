package top.ltfan.m3x.backdrop

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import top.ltfan.m3x.backdrop.effects.MipOpticsResolution
import top.ltfan.m3x.backdrop.effects.mipMainBlurDistanceDp
import top.ltfan.m3x.backdrop.effects.sampledSize

class MipOpticsTest {
    @Test
    fun adaptiveSamplingUsesTheLogicalLimitingSide() {
        val auto = BackdropDownsample.Adaptive
        assertEquals(.5f, auto.scaleFor(48f))
        assertEquals(.4f, auto.scaleFor(125f))
        assertEquals(.25f, auto.scaleFor(320f))
        assertEquals(IntSize(251, 1), IntSize(1001, 1).sampledSize(.25f))
        assertEquals(1f, BackdropDownsample.Full.scaleFor(320f))
        assertEquals(.3f, BackdropDownsample.Fixed(.3f).scaleFor(44f))
        for (scale in listOf(0f, -1f, Float.NaN, 1.1f, Float.POSITIVE_INFINITY)) assertFailsWith<
            IllegalArgumentException,
        > {
            BackdropDownsample.Fixed(scale)
        }
    }

    @Test
    fun regularPanelKeepsTheSameFrostAcrossTheInnerRay() {
        (val mainBlurAlpha0, val mainBlurAlpha1) =
            MipOpticsResolution.resolve(
                BackdropLens(0.dp, 0.dp, profile = BackdropLens.Profile.Regular),
                null,
                null,
                200f,
                2.625f,
            )
        assertEquals(.8f, mainBlurAlpha0)
        assertEquals(mainBlurAlpha0, mainBlurAlpha1)
    }

    @Test
    fun clearKeepsItsInnerRayAtEverySize() {
        for (extent in listOf(44f, 160f, 320f)) {
            (val innerHeight, val innerAmount, val refractionOpacity) =
                MipOpticsResolution.resolve(
                    BackdropLens(0.dp, 0.dp, profile = BackdropLens.Profile.Clear),
                    null,
                    null,
                    extent,
                    2f,
                )
            assertEquals(36f, innerHeight)
            assertEquals(65f, innerAmount)
            assertEquals(0f, refractionOpacity)
        }
    }

    @Test
    fun mainBlurDistanceUsesTheShaderDpDomain() {
        assertEquals(-160f, mipMainBlurDistanceDp(320f))
        assertEquals(-28f, mipMainBlurDistanceDp(56f))
        val densityOne =
            MipOpticsResolution.resolve(
                lens = BackdropLens.None,
                blurFill = null,
                edgeBleed = null,
                minimumDimensionDp = 320f,
                density = 1f,
            )
        val densityTwo =
            MipOpticsResolution.resolve(
                lens = BackdropLens.None,
                blurFill = null,
                edgeBleed = null,
                minimumDimensionDp = 320f,
                density = 2.625f,
            )
        assertEquals(-160f, densityOne.mainBlurDistance)
        assertEquals(densityOne.mainBlurDistance, densityTwo.mainBlurDistance)
    }
}
