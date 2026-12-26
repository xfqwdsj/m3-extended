package top.ltfan.m3x.backdrop.effects

import kotlin.math.sqrt
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.compose.shape.ContinuousBoundary
import top.ltfan.m3x.compose.shape.ContinuousBoundary.Corner
import top.ltfan.m3x.compose.shape.PathSegment.Cubic

/** Bind the unit cubics produced with the path. All dimensions outside a corner are in pixels. */
internal fun RuntimeShader.bindContinuousBoundary(boundary: ContinuousBoundary) {
    val size = boundary.size
    setFloatUniform("dimensions", size.width, size.height)
    when (boundary) {
        is ContinuousBoundary.Rectangle ->
            with(boundary) {
                val symmetric =
                    topLeft.radius == topRight.radius &&
                        topLeft.radius == bottomRight.radius &&
                        topLeft.radius == bottomLeft.radius
                val maximum =
                    maxOf(
                        maxOf(topLeft.radius, topRight.radius),
                        maxOf(bottomLeft.radius, bottomRight.radius),
                    )
                val stable = maximum * 1.5286651 <= size.minDimension * .5
                setFloatUniform("foldAll", if (symmetric || stable) 1f else 0f)
                setFloatUniform("capsuleMode", 0f)
                setFloatUniform(
                    "slopes",
                    bindCorner(0, topLeft),
                    bindCorner(1, topRight),
                    bindCorner(2, bottomRight),
                    bindCorner(3, bottomLeft),
                )
            }
        is ContinuousBoundary.Capsule -> {
            setFloatUniform("foldAll", 1f)
            setFloatUniform("capsuleMode", 1f)
            val end = Corner(size.minDimension * .5f, boundary.curve, boundary.curve, 1.0)
            repeat(4) { bindCorner(it, end) }
            setFloatUniform("slopes", 1f, 1f, 1f, 1f)
        }
    }
}

private val horizontalNames = Array(4) { "horizontal$it" }
private val verticalNames = Array(4) { "vertical$it" }
private val cornerNames = Array(4) { "corner$it" }

private fun RuntimeShader.bindCorner(index: Int, corner: Corner): Float {
    val horizontal = corner.horizontal
    bindPolynomial(horizontalNames[index], horizontal)
    bindPolynomial(verticalNames[index], corner.vertical)
    val origin = 1.0 - (1.0 - corner.arcRadius) / sqrt(2.0)
    setFloatUniform(
        cornerNames[index],
        corner.radius,
        origin.toFloat(),
        corner.arcRadius.toFloat(),
        horizontal.end.y.toFloat(),
    )
    return (horizontal.end.y / (horizontal.end.x - horizontal.control2.x)).toFloat()
}

// Inward distance from the short edge is 1 - x(t). The other coordinate is end.y * t³.
private fun RuntimeShader.bindPolynomial(name: String, curve: Cubic) {
    val x0 = 1.0 - curve.start.x
    val x1 = 1.0 - curve.control1.x
    val x2 = 1.0 - curve.control2.x
    val x3 = 1.0 - curve.end.x
    setFloatUniform(
        name,
        x0.toFloat(),
        (3 * (x1 - x0)).toFloat(),
        (3 * (x0 - 2 * x1 + x2)).toFloat(),
        (x3 - 3 * x2 + 3 * x1 - x0).toFloat(),
    )
}
