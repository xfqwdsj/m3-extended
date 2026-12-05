package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.colorspace.Illuminant
import androidx.compose.ui.graphics.colorspace.Rgb
import androidx.compose.ui.graphics.colorspace.adapt
import top.ltfan.math.decodeExtendedSrgb
import top.ltfan.math.multiplyMatrix3x3

internal data class LinearExtendedSrgbColor(
    val red: Float,
    val green: Float,
    val blue: Float,
    val alpha: Float,
)

/**
 * Converts known sRGB transfer functions without passing extended values through a clamping path.
 */
internal fun Color.toLinearExtendedSrgb(): LinearExtendedSrgbColor {
    val space = colorSpace
    if (space === ColorSpaces.LinearExtendedSrgb || space === ColorSpaces.LinearSrgb) {
        return LinearExtendedSrgbColor(red, green, blue, alpha)
    }
    if (space === ColorSpaces.ExtendedSrgb || space === ColorSpaces.Srgb) {
        return LinearExtendedSrgbColor(
            red = decodeExtendedSrgb(red),
            green = decodeExtendedSrgb(green),
            blue = decodeExtendedSrgb(blue),
            alpha = alpha,
        )
    }
    val xyz =
        if (space is Rgb) {
            val adapted = space.adapt(Illuminant.D65) as Rgb
            val matrix = adapted.getTransform()
            val linearRed = space.eotf(red.toDouble()).toFloat()
            val linearGreen = space.eotf(green.toDouble()).toFloat()
            val linearBlue = space.eotf(blue.toDouble()).toFloat()
            multiplyMatrix3x3(matrix, linearRed, linearGreen, linearBlue)
        } else {
            space.toXyz(floatArrayOf(red, green, blue))
        }
    val target = ColorSpaces.LinearExtendedSrgb
    val targetInverse =
        if (space is Rgb) target.getInverseTransform()
        else target.adapt(Illuminant.D50).let { (it as Rgb).getInverseTransform() }
    val converted = multiplyMatrix3x3(targetInverse, xyz[0], xyz[1], xyz[2])
    return LinearExtendedSrgbColor(converted[0], converted[1], converted[2], alpha)
}
