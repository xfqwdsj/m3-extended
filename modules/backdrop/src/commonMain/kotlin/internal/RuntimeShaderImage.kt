package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.unit.IntRect
import top.ltfan.m3x.backdrop.RuntimeShader

internal expect fun renderRuntimeShaderImage(
    source: ImageBitmap,
    shader: RuntimeShader,
    uniformName: String,
    region: IntRect,
    linearSampling: Boolean,
): ImageBitmap

internal expect fun ImageBitmap.matchesMipBase(source: ImageBitmap): Boolean

internal expect fun ImageBitmap.clampedSourceShader(): Shader
