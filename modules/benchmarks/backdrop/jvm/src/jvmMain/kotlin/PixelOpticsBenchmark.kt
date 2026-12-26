package top.ltfan.m3x.backdrop.benchmark

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.Mode
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import top.ltfan.m3x.backdrop.Backdrop
import top.ltfan.m3x.backdrop.BackdropBlur
import top.ltfan.m3x.backdrop.BackdropBlurFill
import top.ltfan.m3x.backdrop.BackdropDrawScope
import top.ltfan.m3x.backdrop.BackdropEdgeBleed
import top.ltfan.m3x.backdrop.BackdropFace
import top.ltfan.m3x.backdrop.BackdropLens
import top.ltfan.m3x.backdrop.BackdropStyle
import top.ltfan.m3x.backdrop.drawBackdrop
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.styledSurface

/** End-to-end offscreen raster frame for the legacy and mip-backed optical compositions. */
@Suppress("unused")
@State(Scope.Benchmark)
@BenchmarkMode(Mode.SampleTime)
open class PixelOpticsBenchmark {
    @Param("legacy", "mip", "mip-static", "mip-l0", "mip-chromatic") var strategy: String = "legacy"
    private val tick = mutableLongStateOf(0L)
    private val shape = RoundedCornerShape(24.dp)
    private val source = BenchmarkSource { if (strategy == "mip-static") 0L else tick.longValue }
    private lateinit var style: BackdropStyle
    private lateinit var scene: ImageComposeScene
    private var frame = 0L

    @OptIn(InternalComposeUiApi::class)
    @Setup
    fun setup() {
        registerSkikoComposeImplementation()
        style = style(strategy)
        scene =
            ImageComposeScene(width = 512, height = 384) {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.size(512.dp, 384.dp).drawBackdrop(source, shape = { shape }) {
                            styledSurface(style)
                        },
                    )
                }
            }
        repeat(8) { renderFrame() }
    }

    @Benchmark fun frame(): Long = renderFrame()

    @TearDown
    fun teardown() {
        scene.close()
    }

    private fun renderFrame(): Long {
        val next = ++frame
        tick.longValue = next
        Snapshot.sendApplyNotifications()
        scene.render(next * FRAME_NANOS).close()
        return next
    }

    private fun style(strategy: String): BackdropStyle =
        if (strategy == "legacy") {
            BackdropStyle.NoEffects {
                blur = { BackdropBlur.Uniform(5.dp) }
                vibrancy = { 1.5f }
                lens = { BackdropLens(10.dp, 20.dp) }
                highlight = { Highlight.Contour() }
            }
        } else {
            val l0 = strategy == "mip-l0"
            val regularFace =
                BackdropFace(
                    saturation = 1.2f,
                    black = .4f,
                    white = 1.03f,
                    fill = Color.White.copy(alpha = .2f),
                )
            BackdropStyle.NoEffects {
                blur = { BackdropBlur.Uniform(if (l0) 0.dp else 5.dp) }
                vibrancy = { 1f }
                lens = {
                    BackdropLens(
                        0.dp,
                        0.dp,
                        chromaticAberration = strategy == "mip-chromatic",
                        chromaticAberrationAmount = 4.dp,
                        profile = BackdropLens.Profile.Regular,
                    )
                }
                blurFill = {
                    if (l0) BackdropBlurFill.None
                    else BackdropBlurFill(8.dp, lighten = .9f, normal = .5f)
                }
                edgeBleed = {
                    if (l0) BackdropEdgeBleed.None
                    else
                        BackdropEdgeBleed(
                            0.dp,
                            0.dp,
                            0.dp,
                            face = regularFace,
                            profile = BackdropEdgeBleed.Profile.Regular,
                        )
                }
                face = { regularFace }
                highlight = { Highlight.KeyFill(includeDiffuse = true) }
            }
        }

    private class BenchmarkSource(private val tick: () -> Long) : Backdrop {
        override val isCoordinatesDependent: Boolean = false

        override fun BackdropDrawScope.drawBackdrop(
            density: Density,
            coordinates: LayoutCoordinates?,
            layerBlock: (GraphicsLayerScope.() -> Unit)?,
        ) {
            drawRect(Color(0xFF24577A))
            val phase = (tick() % 64L).toFloat()
            for (index in -1..12) {
                val x = samplingBounds.left + index * 48f + phase
                drawRect(
                    Color(0xFFE2A94B),
                    Offset(x, samplingBounds.top),
                    Size(18f, samplingBounds.height),
                )
            }
        }
    }

    private companion object {
        const val FRAME_NANOS = 16_666_667L
    }
}
