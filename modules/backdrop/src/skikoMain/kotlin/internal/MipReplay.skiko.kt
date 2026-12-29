package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.asComposeShader
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.skiaCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Picture
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.Shader as SkShader
import org.jetbrains.skia.impl.use
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.asSkikoRuntimeShader
import top.ltfan.m3x.backdrop.effects.MipTile

internal actual fun ComposeCanvas.mipReplay(deferred: Boolean): MipReplay? {
    val target = skiaCanvas
    // A live GPU canvas exposes its context. Compose records layers into pictures before
    // a destination exists, so Skia chooses the device when replaying those commands.
    if (target.recordingContext != null) return SkiaMipReplay
    if (deferred && target.surface == null) return SkiaMipReplay
    return null
}

private object SkiaMipReplay : MipReplay {
    // Larger picture shaders can be silently rescaled to Skia's tile area budget.
    private const val MAX_TILE_PIXELS = 2048L * 2048L

    private inline fun picture(width: Int, height: Int, block: (Canvas) -> Unit): Picture =
        PictureRecorder().use { recorder ->
            block(recorder.beginRecording(Rect.makeWH(width.toFloat(), height.toFloat())))
            recorder.finishRecordingAsPicture()
        }

    private val shadowShader by lazy { RuntimeEffect.makeForShader(MipReplayShadowShader) }

    override fun drawShadow(target: ComposeCanvas, size: IntSize, draw: (ComposeCanvas) -> Unit) {
        // Sampling inside a runtime effect keeps the picture at its recorded resolution.
        // A canvas scale would also enlarge the rasterization requested by the picture shader.
        picture((size.width + 3) / 4, (size.height + 3) / 4) { canvas ->
                canvas.scale(.25f, .25f)
                draw(canvas.asComposeCanvas())
            }
            .use { mask ->
                RuntimeShaderBuilder(shadowShader).use { builder ->
                    mask.sampler(FilterMode.LINEAR).use { builder.child("mask", it) }
                    Paint().use { paint ->
                        builder.makeShader().use { paint.shader = it }
                        target.skiaCanvas.drawRect(
                            Rect.makeWH(size.width.toFloat(), size.height.toFloat()),
                            paint,
                        )
                    }
                }
            }
    }

    private val joinShader by lazy { RuntimeEffect.makeForShader(MipReplayJoinShader) }

    private fun Picture.sampler(
        filter: FilterMode,
        top: Int = 0,
        bottom: Int = cullRect.bottom.toInt(),
    ): SkShader {
        val width = cullRect.right.toInt()
        if (width.toLong() * (bottom - top) <= MAX_TILE_PIXELS) {
            if (top == 0 && bottom == cullRect.bottom.toInt())
                return makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, filter)
            // Each tile has its own zero-based recording. Restore its atlas origin when sampling.
            return picture(width, bottom - top) { canvas ->
                    canvas.translate(0f, -top.toFloat())
                    canvas.drawPicture(this)
                }
                .use {
                    it.makeShader(
                        FilterTileMode.CLAMP,
                        FilterTileMode.CLAMP,
                        filter,
                        Matrix33.makeTranslate(0f, top.toFloat()),
                    )
                }
        }
        val mid = (top + bottom) / 2
        // Bilinear gathers can straddle a split in a source level or the completed atlas.
        val extra = if (filter == FilterMode.LINEAR) 1 else 0
        return RuntimeShaderBuilder(joinShader).use { builder ->
            sampler(filter, top, mid + extra).use { builder.child("upper", it) }
            sampler(filter, mid - extra, bottom).use { builder.child("lower", it) }
            builder.uniform("boundary", mid.toFloat())
            builder.makeShader()
        }
    }

    override fun recordMatte(
        density: Density,
        direction: LayoutDirection,
        size: IntSize,
        draw: DrawScope.() -> Unit,
    ): RecordedMipMatte {
        val mask =
            picture(size.width, size.height) { canvas ->
                    CanvasDrawScope()
                        .draw(density, direction, canvas.asComposeCanvas(), size.toSize(), draw)
                }
                .use { it.sampler(FilterMode.LINEAR) }
        return RecordedMipMatte { it.asSkikoRuntimeShader().child("coverageMask", mask) }
    }

    override fun record(
        base: GraphicsLayer,
        density: Density,
        direction: LayoutDirection,
        chain: List<IntSize>,
        storedRects: List<MipTile>,
        firstLevel: Int,
        filters: List<RuntimeShader>,
        atlasSize: IntSize,
    ): RecordedMipAtlas {
        val atlasShader =
            picture(atlasSize.width, atlasSize.height) { atlas ->
                    fun pack(tile: MipTile, image: Picture) {
                        (val left, val top, val right, val bottom) = tile.bounds
                        atlas.save()
                        atlas.clipRect(
                            Rect.makeLTRB(
                                left.toFloat(),
                                top.toFloat(),
                                right.toFloat(),
                                bottom.toFloat(),
                            ),
                        )
                        atlas.translate(tile.level.left.toFloat(), tile.level.top.toFloat())
                        atlas.drawPicture(image)
                        atlas.restore()
                    }
                    var previous =
                        picture(base.size.width, base.size.height) { canvas ->
                            CanvasDrawScope().draw(
                                density,
                                direction,
                                canvas.asComposeCanvas(),
                                base.size.toSize(),
                            ) {
                                drawLayer(base)
                            }
                        }
                    try {
                        if (firstLevel == 0) pack(storedRects.first(), previous)
                        for ([index, filter] in filters.withIndex()) {
                            val level = index + 1
                            val size = chain[level]
                            val builder = filter.asSkikoRuntimeShader()
                            previous.sampler(FilterMode.LINEAR).use { builder.child("content", it) }
                            val next =
                                picture(size.width, size.height) { canvas ->
                                    Paint().use { paint ->
                                        builder.makeShader().use { paint.shader = it }
                                        canvas.drawRect(
                                            Rect.makeWH(
                                                size.width.toFloat(),
                                                size.height.toFloat(),
                                            ),
                                            paint,
                                        )
                                    }
                                }
                            previous.close()
                            previous = next
                            if (level < firstLevel) continue
                            pack(storedRects[level - firstLevel], next)
                        }
                    } finally {
                        previous.close()
                    }
                }
                .use { it.sampler(FilterMode.LINEAR) }
        return RecordedMipAtlas { shader ->
            val builder = shader.asSkikoRuntimeShader()
            builder.child("content", atlasShader)
            builder.makeShader().asComposeShader()
        }
    }
}
