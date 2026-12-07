package top.ltfan.m3x.backdrop

import top.ltfan.math.Angle
import top.ltfan.math.AngleArc

/** Physical screen directions, measured in positive turns from the left toward the top. */
public object ScreenAngle {
    /** Points toward the left edge at zero degrees. */
    public val Left: Angle = Angle.Zero

    /** Points toward the top edge at 90 degrees. */
    public val Top: Angle = Angle.QuarterTurn

    /** Points toward the right edge at 180 degrees. */
    public val Right: Angle = Angle.HalfTurn

    /** Points toward the bottom edge at 270 degrees. */
    public val Bottom: Angle = Angle.QuarterTurn * 3

    /** Reflects a screen angle about the vertical axis. */
    public fun mirror(angle: Angle): Angle = (Right - angle).normalized()
}

internal val NormalAngleTolerance: Angle = Angle.fromDegrees(.001)

internal fun AngleArc.writeShaderValues(values: FloatArray, offset: Int) {
    values[offset] = start.normalized().radians.toFloat()
    values[offset + 1] =
        sweep.radians.coerceIn(-Float.MAX_VALUE.toDouble(), Float.MAX_VALUE.toDouble()).toFloat()
}

internal fun Set<AngleArc>.shaderValues(): FloatArray =
    FloatArray(size * 2).also { values ->
        forEachIndexed { index, arc -> arc.writeShaderValues(values, index * 2) }
    }
