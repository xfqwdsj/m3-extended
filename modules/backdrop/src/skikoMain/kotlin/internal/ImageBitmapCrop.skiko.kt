package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.IRect

internal actual fun cropImageBitmap(source: ImageBitmap, width: Int, height: Int): ImageBitmap {
    val subset = Bitmap()
    check(source.asSkiaBitmap().extractSubset(subset, IRect.makeXYWH(0, 0, width, height))) {
        "Unable to crop a materialized mip level"
    }
    return subset.makeClone().asComposeImageBitmap()
}
