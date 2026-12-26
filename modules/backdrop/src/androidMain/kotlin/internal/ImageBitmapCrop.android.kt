package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.graphics.ImageBitmap

internal actual fun cropImageBitmap(source: ImageBitmap, width: Int, height: Int): ImageBitmap =
    error("Native Android mip levels do not require bitmap cropping")
