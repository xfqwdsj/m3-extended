package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.unit.IntRect
import top.ltfan.m3x.backdrop.RuntimeShader

internal actual fun renderRuntimeShaderImage(
    source: ImageBitmap,
    shader: RuntimeShader,
    uniformName: String,
    region: IntRect,
    linearSampling: Boolean,
): ImageBitmap = error("Native Android mip consumers bind RenderEffect inputs directly")

internal actual fun ImageBitmap.matchesMipBase(source: ImageBitmap): Boolean = false

internal actual fun ImageBitmap.clampedSourceShader(): Shader = error("Android uses native filters")
