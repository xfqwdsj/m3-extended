package top.ltfan.m3x.backdrop.internal

import android.graphics.BlurMaskFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.nativePaint
import kotlin.math.ceil
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.asAndroidRuntimeShader

internal actual fun Paint.blur(radius: Float) {
    this.nativePaint.maskFilter =
        if (radius.isFinite() && radius > 0f) BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
        else null
}

internal actual fun maskBlurSigma(radius: Float): Float =
    if (radius.isFinite() && radius > 0f) 0.57735f * radius + 0.5f else 0f

internal actual fun maskBlurSupport(radius: Float): Float {
    val sigma = maskBlurSigma(radius)
    return ceil(3f * sigma + 0.5f)
}

internal actual fun Paint.setRuntimeShader(runtimeShader: RuntimeShader?) {
    this.nativePaint.shader = runtimeShader?.asAndroidRuntimeShader()
}

internal actual fun Paint.setHdrColor(color: Color) {
    this.color = color
}
