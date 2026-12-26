package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.skiaImageFilter
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect as SkiaRect
import org.jetbrains.skia.Surface
import top.ltfan.m3x.backdrop.highlight.HighlightContourSingleTilePixelBudget
import top.ltfan.m3x.backdrop.highlight.HighlightSdfBakeShaderCache
import top.ltfan.m3x.backdrop.highlight.HighlightSdfField
import top.ltfan.m3x.backdrop.highlight.HighlightSdfLayout
import top.ltfan.m3x.backdrop.highlight.HighlightTiles
import top.ltfan.m3x.backdrop.highlight.bakeHighlightCpuSdf
import top.ltfan.m3x.backdrop.highlight.bakeHighlightGpuSdf
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.capsule.ContinuousCapsule

internal class HighlightSdfBandTest {
    @Test
    fun constantWidthAtlasReservesFewerProbeTexels() {
        val output = listOf(IntRect(0, 0, 64, 16))
        val constant = HighlightSdfLayout(output, 2, 8f, variableWidth = false)
        val varying = HighlightSdfLayout(output, 2, 8f, variableWidth = true)
        assertTrue(constant.bandTexels < varying.bandTexels)
        assertEquals(varying.range, constant.range)
    }

    @Test
    fun tilePaddingEnclosesStorageSubsamplesProbesAndLinearFiltering() {
        for (divisor in listOf(1, 2, 3, 4)) {
            for (width in 1..13) for (height in 1..13) {
                val output = IntRect(23, 37, 23 + width, 37 + height)
                val layout = HighlightSdfLayout(listOf(output), divisor, 8f)
                val tile = layout.tiles.single()
                val padding =
                    when (divisor) {
                        1 -> 4
                        2 -> 3
                        else -> 2
                    }
                assertEquals(output.left - padding * divisor.toFloat(), tile.origin.x)
                assertEquals(output.top - padding * divisor.toFloat(), tile.origin.y)
                assertCoverage(output.left, output.right, tile.origin.x, tile.size.width, divisor)
                assertCoverage(output.top, output.bottom, tile.origin.y, tile.size.height, divisor)
            }
        }
    }

    @Test
    fun packedTilesAndBudgetIncludeTheWholeProbePadding() {
        val outputs =
            listOf(IntRect(40, 0, 72, 8), IntRect(8, 24, 16, 32), IntRect(112, 24, 120, 32))
        for (divisor in listOf(1, 2, 3, 4)) {
            val layout = HighlightSdfLayout(outputs, divisor, 8f)
            val tiles = layout.tiles
            assertEquals(tiles[1].offset.y, tiles[2].offset.y)
            assertEquals(tiles[1].offset.x + tiles[1].size.width, tiles[2].offset.x)
            assertTrue(tiles[0].offset.y + tiles[0].size.height <= tiles[1].offset.y)
            assertEquals(
                tiles.sumOf { it.size.width.toLong() * it.size.height },
                layout.bandTexels,
            )
            for (tile in tiles) {
                assertTrue(tile.offset.x + tile.size.width <= layout.size.width)
                assertTrue(tile.offset.y + tile.size.height <= layout.size.height)
            }
        }
        val overBudget = HighlightSdfLayout(listOf(IntRect(0, 0, 2038, 2038)), 2, 8f)
        assertEquals(IntSize(1025, 1025), overBudget.size)
        assertFalse(overBudget.fitsBudget)
    }

    @Test
    fun culledCpuFieldKeepsBilinearSupportForPaddedProbes() = runBlocking {
        val size = Size(360f, 96f)
        val geometry =
            BoundaryGeometry(
                requireNotNull(
                    ContinuousCapsule.createContour(size, LayoutDirection.Ltr, Density(1f)),
                ),
            )
        val tiles =
            HighlightTiles().apply {
                prepare(
                    IntSize(360, 96),
                    HighlightContourSingleTilePixelBudget,
                    geometry.contourFreeBounds,
                    8f,
                )
            }
        var checked = 0
        for (divisor in listOf(1, 2, 3, 4)) {
            val layout = HighlightSdfLayout(List(tiles.count) { tiles[it] }, divisor, 8f)
            val culled = bakeHighlightCpuSdf(layout, geometry)
            for (tile in layout.tiles) {
                (val left, val top, val right, val bottom) = tile.output
                val xs =
                    listOf(
                        left - 3.49f,
                        (left + right) * .5f,
                        right + 3.49f,
                    )
                val ys =
                    listOf(
                        top - 3.49f,
                        (top + bottom) * .5f,
                        bottom + 3.49f,
                    )
                for (x in xs) for (y in ys) {
                    if (geometry.nearestBoundary(Offset(x, y)).distance > 8.75f) continue
                    val sx = floor((x - tile.origin.x) / divisor - .5f).toInt()
                    val sy = floor((y - tile.origin.y) / divisor - .5f).toInt()
                    assertTrue(sx >= 0 && sx + 1 < tile.size.width)
                    assertTrue(sy >= 0 && sy + 1 < tile.size.height)
                    for (dy in 0..1) for (dx in 0..1) {
                        val i =
                            (tile.offset.y + sy + dy) * layout.size.width + tile.offset.x + sx + dx
                        assertTrue(culled[i] != 0, "divisor=$divisor point=($x,$y)")
                    }
                    checked++
                }
            }
        }
        assertTrue(checked > 0)
    }

    @Test
    fun recordedFieldsSurviveBuilderReuseAndRelease() = runBlocking {
        initializeTestGraphics()
        val layout = HighlightSdfLayout(listOf(IntRect(0, 0, 64, 64)), 1, 16f)
        val first = BoundaryGeometry(Outline.Rectangle(Rect(0f, 0f, 24f, 24f)))
        val second = BoundaryGeometry(Outline.Rectangle(Rect(0f, 0f, 48f, 48f)))
        val probe = Offset(30.5f, 12.5f)
        HighlightSdfBakeShaderCache().use { cache ->
            requireNotNull(bakeHighlightGpuSdf(layout, first, cache)).use { a ->
                requireNotNull(bakeHighlightGpuSdf(layout, second, cache)).use { b ->
                    cache.close()
                    val outside = sampleReplayField(a, 0, Offset.Zero, probe) ushr 16 and 255
                    val inside = sampleReplayField(b, 0, Offset.Zero, probe) ushr 16 and 255
                    assertTrue(outside > 128, "outside=$outside")
                    assertTrue(inside < 128, "inside=$inside")
                }
            }
        }
    }

    @Test
    fun replayFieldRetainsProbeSamplesAtPackedTileEdges() = runBlocking {
        initializeTestGraphics()
        val geometry = BoundaryGeometry(Outline.Rectangle(Rect(0f, 0f, 128f, 128f)))
        val outputs =
            listOf(IntRect(40, 0, 72, 8), IntRect(8, 24, 16, 32), IntRect(112, 24, 120, 32))
        val probes =
            listOf(
                listOf(Offset(56f, 11f), Offset(56f, 11.49f)),
                listOf(
                    Offset(19f, 28f),
                    Offset(19.49f, 28f),
                    Offset(12f, 21f),
                    Offset(12f, 20.51f),
                ),
                listOf(Offset(109f, 28f), Offset(108.51f, 28f)),
            )
        for (divisor in listOf(2, 4)) {
            val packed = HighlightSdfLayout(outputs, divisor, 100f)
            val reference = HighlightSdfLayout(listOf(IntRect(0, 0, 128, 128)), divisor, 100f)
            requireNotNull(bakeHighlightGpuSdf(packed, geometry)).use { field ->
                for (index in outputs.indices) {
                    (val left, val top, val right, val bottom) = outputs[index]
                    val origin =
                        Offset(
                            16f - (left + right) * .5f,
                            16f - (top + bottom) * .5f,
                        )
                    // Replay fields retain their first transform, so bind each reference at the
                    // same layer origin as the corresponding packed tile.
                    requireNotNull(bakeHighlightGpuSdf(reference, geometry)).use { full ->
                        for (point in probes[index]) {
                            val actual = sampleReplayField(field, index, origin, point)
                            val expected = sampleReplayField(full, 0, origin, point)
                            assertTrue((actual ushr 24) > 250, "divisor=$divisor point=$point")
                            for (shift in listOf(0, 8, 16, 24)) {
                                val error =
                                    abs(
                                        ((actual ushr shift) and 255) -
                                            ((expected ushr shift) and 255),
                                    )
                                assertTrue(
                                    error <= 3,
                                    "divisor=$divisor tile=$index point=$point channel=$shift error=$error",
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun sampleReplayField(
        field: HighlightSdfField,
        index: Int,
        origin: Offset,
        point: Offset,
    ): Int {
        val shader =
            RuntimeShader(
                """
                uniform shader sdfField;
                uniform float4 sdfMap;
                uniform float2 point;
                half4 main(float2 coord) { return sdfField.eval(point * sdfMap.z + sdfMap.xy); }
                """,
            )
        shader.setFloatUniform("point", point.x, point.y)
        val effect = checkNotNull(field.bind(shader, index, origin, null))
        val info = ImageInfo(32, 32, ColorType.RGBA_8888, ColorAlphaType.PREMUL)
        Surface.makeRaster(info).use { surface ->
            surface.canvas.clear(0)
            Paint().use { effectPaint ->
                effectPaint.imageFilter = effect.skiaImageFilter
                surface.canvas.saveLayer(Canvas.SaveLayerRec(paint = effectPaint))
                Paint().use { source ->
                    source.color = Color.WHITE
                    surface.canvas.drawRect(SkiaRect.makeWH(32f, 32f), source)
                }
                surface.canvas.restore()
            }
            Bitmap().use { bitmap ->
                assertTrue(bitmap.allocPixels(info))
                assertTrue(surface.readPixels(bitmap, 0, 0))
                return bitmap.getColor(16, 16)
            }
        }
    }

    private fun assertCoverage(start: Int, end: Int, origin: Float, extent: Int, divisor: Int) {
        val firstCenter = origin + divisor * .5f
        val lastCenter = origin + (extent - .5f) * divisor
        assertTrue(firstCenter <= start - 3.5f)
        assertTrue(firstCenter + divisor > start - 3.5f)
        assertTrue(lastCenter >= end + 3.5f)
        assertTrue(lastCenter - divisor <= end + 3.5f)
        for (point in listOf(start - 3.5f, end + 3.5f)) {
            val index = floor((point - origin) / divisor - .5f).toInt()
            assertTrue(index >= 0 && index + 1 < extent)
        }
    }

    @Test
    fun conservativeSegmentBoxesSkipOnlySaturatedSamples() = runBlocking {
        for ([width, height] in listOf(360 to 96, 945 to 252, 560 to 360, 1600 to 1000)) {
            val size = Size(width.toFloat(), height.toFloat())
            val geometry =
                BoundaryGeometry(
                    requireNotNull(
                        ContinuousCapsule.createContour(size, LayoutDirection.Ltr, Density(1f)),
                    ),
                )
            val visibleWidth = 8f
            val tiles =
                HighlightTiles().apply {
                    prepare(
                        IntSize(width, height),
                        HighlightContourSingleTilePixelBudget,
                        geometry.contourFreeBounds,
                        visibleWidth,
                    )
                }
            val layout = HighlightSdfLayout(List(tiles.count) { tiles[it] }, 2, visibleWidth)
            val complete = bakeHighlightCpuSdf(layout, geometry, cullFarSamples = false)
            val culled = bakeHighlightCpuSdf(layout, geometry, cullFarSamples = true)
            var omitted = 0
            for (tile in layout.tiles) {
                for (y in 0 until tile.size.height) {
                    for (x in 0 until tile.size.width) {
                        val i = (tile.offset.y + y) * layout.size.width + tile.offset.x + x
                        if (culled[i] != 0) assertEquals(complete[i], culled[i])
                        else {
                            omitted++
                            val distance = abs(((complete[i] ushr 16) and 255) - 128)
                            assertEquals(127, distance, "Unsaturated $i")
                        }
                    }
                }
                if (omitted == 0) continue
                for (y in tile.output.top until tile.output.bottom) {
                    for (x in tile.output.left until tile.output.right) {
                        val sx = floor((x + .5f - tile.origin.x) / layout.divisor - .5f).toInt()
                        val sy = floor((y + .5f - tile.origin.y) / layout.divisor - .5f).toInt()
                        val i = (tile.offset.y + sy) * layout.size.width + tile.offset.x + sx
                        val indices =
                            intArrayOf(i, i + 1, i + layout.size.width, i + layout.size.width + 1)
                        if (indices.any { culled[it] == 0 }) {
                            assertTrue(
                                geometry.nearestBoundary(Offset(x + .5f, y + .5f)).distance >
                                    visibleWidth + .5f,
                            )
                        }
                    }
                }
            }

            assertTrue(omitted > 0)
        }
    }
}
