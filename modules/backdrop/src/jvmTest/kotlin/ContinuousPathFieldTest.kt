package top.ltfan.m3x.backdrop

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.effects.GlassPrograms
import top.ltfan.m3x.backdrop.effects.bindMipPathField
import top.ltfan.m3x.backdrop.effects.buildMipPathField
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.BoundaryGeometryCache
import top.ltfan.m3x.capsule.ContinuousCapsule
import top.ltfan.m3x.capsule.ContinuousRoundedRectangle
import top.ltfan.m3x.capsule.continuities.G2Continuity
import top.ltfan.m3x.capsule.continuities.G2ContinuityProfile
import top.ltfan.m3x.compose.shape.ContinuousBoundary

internal class ContinuousPathFieldTest {
    @Test
    fun shadowFieldUsesOffsetAndReducedPixelCenters() {
        initializeTestGraphics()
        val contour =
            requireNotNull(
                G2Continuity().createRoundedRectangleContour(Size(101f, 81f), 30f, 11f, 23f, 0f),
            )
        val cache = RuntimeShaderCacheImpl()
        val child = buildMipPathField(BoundaryGeometry(contour), cache::obtainRuntimeShader)
        val mask = GlassPrograms.shadowField.create()
        mask.bindMipPathField("field", child)
        mask.setFloatUniform("shift", -11.25f, -13.5f)
        val pixels = renderTestShader(mask, 65, 55, premultiplied = true)
        val reference = BoundaryGeometry(contour, .005f)
        for (y in 0 until 55) for (x in 0 until 65) {
            val point = Offset(2 * x + 1f - 11.25f, 2 * y + 1f - 13.5f)
            val distance = reference.nearestBoundary(point).signedDistance
            val coverage = (.5f - distance * .5f).coerceIn(0f, 1f)
            assertEquals(coverage, pixels[(y * 65 + x) * 4 + 3], .05f, "$point")
        }
    }

    @Test
    fun physicalCornersAndProfileControlDispatch() {
        initializeTestGraphics()
        val cache = BoundaryGeometryCache()
        val size = Size(120f, 100f)
        val shape =
            ContinuousRoundedRectangle(
                CornerSize(45f),
                CornerSize(21f),
                CornerSize(0f),
                CornerSize(5f),
            )
        val geometry = cache.geometry(shape, size, LayoutDirection.Rtl, Density(1f))
        (val topLeft, val topRight, val bottomRight, val bottomLeft) =
            assertIs<ContinuousBoundary.Rectangle>(geometry.continuousBoundary)
        assertEquals(21f, topLeft.radius)
        assertEquals(45f, topRight.radius)
        assertEquals(5f, bottomRight.radius)
        assertEquals(0f, bottomLeft.radius)
        val custom =
            shape.copy(
                continuity =
                    G2Continuity(
                        profile = G2ContinuityProfile.RoundedRectangle.copy(extendedFraction = .4),
                    ),
            )
        assertNull(
            cache.geometry(custom, size, LayoutDirection.Rtl, Density(1f)).continuousBoundary,
        )
        assertTrue(
            cache
                .geometry(ContinuousCapsule, Size(100f, 100f), LayoutDirection.Ltr, Density(1f))
                .isAnalytic,
        )
    }

    @Test
    fun fieldTracksResizesAndAsymmetricCornersWithoutSegmentUploads() {
        initializeTestGraphics()
        val cache = RuntimeShaderCacheImpl()
        val probe =
            RuntimeShader(
                """
            uniform shader field;
            float4 main(float2 p) {
              float3 d = field.eval(p * 4.0 - 8.0).xyz;
              return float4(d.x, d.yz, 1.0);
            }
        """,
            )
        val g2 = G2Continuity()
        for ([size, radii] in
            listOf(
                Size(200f, 100f) to listOf(25f, 25f, 25f, 25f),
                Size(115f, 100f) to listOf(49f, 38f, 20f, 47f),
                Size(100f, 100f) to listOf(50f, 50f, 50f, 25f),
                Size(200f, 100f) to listOf(50f, 0f, 30f, 10f),
                Size(200f, 100f) to List(4) { 50f },
                Size(100f, 200f) to List(4) { 50f },
                Size(101f, 100f) to List(4) { 50f },
            )) {
            val contour =
                requireNotNull(
                    g2.createRoundedRectangleContour(size, radii[0], radii[1], radii[2], radii[3]),
                )
            val geometry = BoundaryGeometry(contour)
            val field =
                buildMipPathField(geometry) { key, program ->
                    assertEquals("MipContinuousField", key)
                    cache.obtainRuntimeShader(key, program)
                }
            probe.bindMipPathField("field", field)
            val w = size.width.toInt() / 4 + 4
            val h = size.height.toInt() / 4 + 4
            val pixels = renderTestShader(probe, w, h, premultiplied = false)
            val reference = BoundaryGeometry(contour, .005f)
            for (y in 0 until h) for (x in 0 until w) {
                val p = Offset(x * 4f - 6f, y * 4f - 6f)
                (val distance, val outwardNormal, val signedDistance) = reference.nearestBoundary(p)
                val i = (y * w + x) * 4
                assertEquals(signedDistance, pixels[i], .09f, "$size $radii $p")
                if (radii.min() > 0 && distance < 4f) {
                    assertEquals(outwardNormal.x, pixels[i + 1], .06f, "$size $p")
                    assertEquals(outwardNormal.y, pixels[i + 2], .06f, "$size $p")
                }
            }
        }
    }
}
