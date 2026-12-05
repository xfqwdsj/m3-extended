package top.ltfan.m3x.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.impl.use
import top.ltfan.m3x.backdrop.backdrops.layerBackdrop
import top.ltfan.m3x.backdrop.backdrops.rememberLayerBackdrop
import top.ltfan.m3x.backdrop.highlight.HighlightSdfMode
import top.ltfan.m3x.backdrop.highlight.HighlightSdfSettings
import top.ltfan.m3x.backdrop.highlight.LocalHighlightSdfSettings
import top.ltfan.m3x.backdrop.highlight.highlight

class HighlightTileFrameTest {
    @Test
    fun tiledHighlightReadsTheMaterialFromTheSameFrame() {
        val shape = GenericShape { size, _ ->
            addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(8f)))
        }
        assertHighlightReadsCurrentFrame(shape)
        assertHighlightReadsCurrentFrame(RoundedCornerShape(8.dp))
    }

    private fun assertHighlightReadsCurrentFrame(shape: Shape) {
        val colors =
            listOf(Color(0xff882222), Color(0xff228822), Color(0xff222288), Color(0xff888822))
        val marker = mutableIntStateOf(0)
        val scene =
            ImageComposeScene(width = 96, height = 96) {
                CompositionLocalProvider(
                    LocalHighlightSdfSettings provides
                        HighlightSdfSettings(mode = HighlightSdfMode.Off),
                ) {
                    val backdrop = rememberLayerBackdrop()
                    Box(Modifier.size(96.dp)) {
                        Box(
                            Modifier.size(96.dp).layerBackdrop(backdrop).drawBehind {
                                drawRect(colors[marker.intValue])
                            },
                        )
                        Box(
                            Modifier.offset(16.dp, 16.dp).size(64.dp).drawBackdrop(
                                backdrop,
                                { shape },
                            ) {
                                replace(image { source() })
                                highlight {
                                    width = 8.dp
                                    height = 12.dp
                                }
                            },
                        )
                    }
                }
            }
        try {
            var time = 0L
            fun sample(): Pair<Color, List<Color>> {
                time += 8_333_333L
                return scene.render(time).use { image ->
                    val pixels = image.toComposeImageBitmap().toPixelMap()
                    pixels[8, 48] to
                        buildList {
                            for (y in 16..28) for (x in 20..76) add(pixels[x, y])
                        }
                }
            }

            val reference =
                colors.indices.map { index ->
                    marker.intValue = index
                    repeat(3) { sample() }
                    sample()
                }
            assertEquals(colors, reference.map { it.first })
            assertEquals(colors.size, reference.map { it.second }.distinct().size)
            for ((base, rim) in reference) {
                assertTrue(rim.any { it.red > base.red + .01f })
            }
            repeat(12) { frame ->
                val index = frame % colors.size
                marker.intValue = index
                assertEquals(reference[index], sample(), "frame=$frame")
            }
        } finally {
            scene.close()
        }
    }
}
