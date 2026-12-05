package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import top.ltfan.m3x.backdrop.highlight.HighlightProfile
import top.ltfan.m3x.backdrop.highlight.bevelHeight
import top.ltfan.m3x.backdrop.highlight.constantWidthHeightGradient
import top.ltfan.m3x.backdrop.highlight.derivative
import top.ltfan.m3x.backdrop.highlight.heightNormalZ

class HighlightOpticsTest {
    private val profile = HighlightProfile.Smoothstep

    @Test
    fun smoothstepRisesFromZeroToFullHeightAndHasZeroEndSlopes() {
        assertEquals(0f, bevelHeight(0f, 10f, 4f, profile), .0001f)
        assertEquals(2f, bevelHeight(5f, 10f, 4f, profile), .0001f)
        assertEquals(4f, bevelHeight(10f, 10f, 4f, profile), .0001f)
        assertEquals(0f, profileDerivativeAt(0f), .0001f)
        assertEquals(0f, profileDerivativeAt(1f), .0001f)
    }

    @Test
    fun defaultProfileStartsAtTheSilhouetteAndFlattensAtFullHeight() {
        val bevel = HighlightProfile.Default
        assertEquals(0f, bevelHeight(0f, 1.5f, 1.2f, bevel), .0001f)
        assertEquals(1.2f, bevelHeight(1.5f, 1.5f, 1.2f, bevel), .0001f)
        assertEquals(.954f, bevel.transform(.73f), .002f)
        assertEquals(0f, bevel.derivative(1f), .01f)
    }

    @Test
    fun narrowerBevelProducesAStifferNormalForTheSameDepthRatio() {
        val top = Offset(0f, -1f)
        val wide = constantWidthHeightGradient(10f, 20f, 4f, profile, top)
        val narrow = constantWidthHeightGradient(5f, 10f, 4f, profile, top)
        assertEquals(.3f, wide.y, .0001f)
        assertEquals(.6f, narrow.y, .0001f)
    }

    @Test
    fun normalZDecreasesWithThePhysicalSlope() {
        assertEquals(1f, heightNormalZ(Offset.Zero), .0001f)
        assertEquals(.70710677f, heightNormalZ(Offset(1f, 0f)), .0001f)
    }

    private fun profileDerivativeAt(input: Float): Float = profile.derivative(input)
}
