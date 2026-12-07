package top.ltfan.m3x.backdrop.highlight

import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.BuiltinRuntimeShader
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.internal.AnalyticBoundaryShaderFunctions
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.bindBoundary
import top.ltfan.m3x.backdrop.internal.shaderUniformCapacity

internal fun BoundaryGeometry.createSdfBakeShader(): RuntimeShader {
    if (isAnalytic) return AnalyticSdfBakeShader.create().also { configureShader(it) }

    val capacity = shaderUniformCapacity(segmentCount)
    val groupSize = segmentGroupSize(capacity)
    val boundaryShaderFunctions = shaderFunctions(capacity, groupSize)
    return RuntimeShader(
            sdfBakeShaderSource(
                boundaryShaderFunctions,
                "nearestBoundaryWithPosition(p, sdfRange, closest)",
            ),
        )
        .also { bindBoundary(it, capacity, groupSize) }
}

private val AnalyticSdfBakeShader by lazy {
    BuiltinRuntimeShader(
        sdfBakeShaderSource(
            AnalyticBoundaryShaderFunctions,
            "nearestBoundaryWithPosition(p, closest)",
        ),
    )
}

@Language("AGSL")
private fun sdfBakeShaderSource(
    @Language("AGSL") boundaryShaderFunctions: String,
    @Language("AGSL") nearestBoundaryShader: String,
): String =
    """
$boundaryShaderFunctions
uniform float sdfStep;
uniform float sdfRange;
half4 main(float2 coord) {
  float2 p = coord * sdfStep - origin;
  float2 closest;
  float3 sample = $nearestBoundaryShader;
  float distance = min(sample.x, sdfRange);
  if (containsPoint(p)) distance = -distance;
  float3 value = float3(distance / sdfRange, sample.yz);
  return half4((128.0 + clamp(value, -1.0, 1.0) * 127.0) / 255.0, 1.0);
}
"""
