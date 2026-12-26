package top.ltfan.m3x.backdrop.effects

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import java.nio.ByteBuffer
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.asAndroidRuntimeShader

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal actual fun RuntimeShader.bindMipPathField(name: String, field: RuntimeShader) {
    asAndroidRuntimeShader().setInputShader(name, field.asAndroidRuntimeShader())
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal actual fun RuntimeShader.bindSegmentTexture(width: Int, height: Int, pixels: ByteArray) {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGBA_F16)
    bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(pixels))
    val data = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    data.filterMode = BitmapShader.FILTER_MODE_NEAREST
    asAndroidRuntimeShader().setInputBuffer("segData", data)
}
