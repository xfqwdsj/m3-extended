package top.ltfan.m3x.backdrop.effects

import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.impl.use
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.asSkikoRuntimeShader

internal actual fun RuntimeShader.bindMipPathField(name: String, field: RuntimeShader) {
    field.asSkikoRuntimeShader().makeShader().use { asSkikoRuntimeShader().child(name, it) }
}

internal actual fun RuntimeShader.bindSegmentTexture(width: Int, height: Int, pixels: ByteArray) {
    val info = ImageInfo(width, height, ColorType.RGBA_F16, ColorAlphaType.PREMUL)
    Image.makeRaster(info, pixels, width * 8).use { image ->
        image.makeShader().use { asSkikoRuntimeShader().child("segData", it) }
    }
}
