package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asSkiaColorFilter
import androidx.compose.ui.graphics.skiaImageFilter
import kotlin.math.ceil
import kotlin.math.floor
import org.jetbrains.skia.ImageFilter
import org.jetbrains.skia.Rect as SkiaRect
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.asSkikoRuntimeShader

internal actual val requiresSampledEffectInputImage: Boolean = false

internal actual val nestedRenderEffectsMaterialize: Boolean = false

internal actual fun RenderEffect?.chain(other: RenderEffect): RenderEffect {
    return if (this != null) {
        ImageFilter.makeCompose(other.skiaImageFilter, this.skiaImageFilter).asComposeRenderEffect()
    } else {
        other
    }
}

internal actual fun createRuntimeShaderEffect(
    runtimeShader: RuntimeShader,
    uniformShaderName: String,
    inputBounds: Rect?,
    outputBounds: Rect?,
    exactBounds: Boolean,
): RenderEffect {
    val input = inputBounds?.let { runtimeShaderInputFilter(it, outputBounds, exactBounds) }
    return try {
        ImageFilter.makeRuntimeShader(
                runtimeShader.asSkikoRuntimeShader(),
                uniformShaderName,
                input,
            )
            .asComposeRenderEffect()
    } finally {
        input?.close()
    }
}

internal fun runtimeShaderInputFilter(
    bounds: Rect,
    outputBounds: Rect?,
    exactBounds: Boolean = false,
): ImageFilter {
    val rect =
        SkiaRect(
            floor(bounds.left),
            floor(bounds.top),
            ceil(bounds.right),
            ceil(bounds.bottom),
        )
    // Pixel-aligned source bounds retain complete input texels. The destination also covers
    // the output domain so a remapping can produce pixels outside its sampled input region.
    val output =
        if (exactBounds) {
            outputBounds?.let { (val left, val top, val right, val bottom) ->
                SkiaRect(floor(left), floor(top), ceil(right), ceil(bottom))
            } ?: rect
        } else {
            outputBounds?.let { (val left, val top, val right, val bottom) ->
                SkiaRect(
                    floor(minOf(bounds.left, left)),
                    floor(minOf(bounds.top, top)),
                    ceil(maxOf(bounds.right, right)),
                    ceil(maxOf(bounds.bottom, bottom)),
                )
            } ?: rect
        }
    return ImageFilter.makeTile(rect, output, null)
}

internal actual fun createColorFilterEffect(
    renderEffect: RenderEffect?,
    colorFilter: ColorFilter,
): RenderEffect {
    return ImageFilter.makeColorFilter(
            colorFilter.asSkiaColorFilter(),
            renderEffect?.skiaImageFilter,
            null,
        )
        .asComposeRenderEffect()
}
