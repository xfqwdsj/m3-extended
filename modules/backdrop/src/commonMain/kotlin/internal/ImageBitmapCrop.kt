package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.graphics.ImageBitmap

internal expect fun cropImageBitmap(source: ImageBitmap, width: Int, height: Int): ImageBitmap
