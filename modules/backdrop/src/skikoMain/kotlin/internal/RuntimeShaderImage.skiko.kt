package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.asComposeShader
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntRect
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import org.jetbrains.skia.impl.use
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.asSkikoRuntimeShader

internal actual fun renderRuntimeShaderImage(
    source: ImageBitmap,
    shader: RuntimeShader,
    uniformName: String,
    region: IntRect,
    linearSampling: Boolean,
): ImageBitmap {
    val sourceBitmap = source.asSkiaBitmap()
    val builder = shader.asSkikoRuntimeShader()
    // Downsampling uses the same linear sampling as the image filter. Atlas lookup
    // handles interpolation in the optical shader and needs the original texels.
    val child =
        if (linearSampling)
            sourceBitmap.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR)
        else sourceBitmap.makeShader()
    child.use {
        builder.child(uniformName, it)
    }
    val imageInfo =
        ImageInfo(
            region.width,
            region.height,
            sourceBitmap.colorType,
            sourceBitmap.alphaType,
            sourceBitmap.colorSpace,
        )
    return Surface.makeRaster(imageInfo).use { surface ->
        val paint = Paint()
        paint.shader = builder.makeShader()
        paint.use {
            // Keep shader coordinates in atlas space while rasterizing a smaller target.
            surface.canvas.translate(-region.left.toFloat(), -region.top.toFloat())
            surface.canvas.drawRect(
                Rect(
                    region.left.toFloat(),
                    region.top.toFloat(),
                    region.right.toFloat(),
                    region.bottom.toFloat(),
                ),
                paint,
            )
            surface.makeImageSnapshot().toComposeImageBitmap()
        }
    }
}

internal actual fun ImageBitmap.matchesMipBase(source: ImageBitmap): Boolean {
    val atlas = asSkiaBitmap()
    val input = source.asSkiaBitmap()
    if (
        atlas.width != input.width ||
            atlas.height < input.height ||
            atlas.colorType != input.colorType ||
            atlas.alphaType != input.alphaType ||
            atlas.colorSpace != input.colorSpace ||
            atlas.rowBytes != input.rowBytes
    )
        return false
    val a = atlas.peekPixels() ?: return false
    a.use {
        val b = input.peekPixels() ?: return false
        b.use {
            a.buffer.use { pixels ->
                b.buffer.use { other ->
                    return pixels.makeSubset(0, other.size).use { it == other }
                }
            }
        }
    }
}

internal actual fun ImageBitmap.clampedSourceShader(): Shader =
    asSkiaBitmap()
        .makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR)
        .asComposeShader()
