package top.ltfan.m3x.backdrop.highlight

import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.BuiltinRuntimeShader
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.RuntimeShaderCacheImpl
import top.ltfan.m3x.backdrop.effects.GlassPrograms
import top.ltfan.m3x.backdrop.effects.bindMipPathField
import top.ltfan.m3x.backdrop.effects.buildMipPathField
import top.ltfan.m3x.backdrop.internal.AnalyticBoundaryShaderFunctions
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.BoundaryShaderKind
import top.ltfan.m3x.backdrop.internal.bindBoundary
import top.ltfan.m3x.backdrop.internal.shaderUniformCapacity

/** One mutable builder, checked out exclusively while the backend records a field. */
internal class HighlightSdfBakeShaderCache : AutoCloseable {
    private data class Key(
        val kind: BoundaryShaderKind,
        val capacity: Int,
        val groupSize: Int,
    )

    private val opticalShaders = RuntimeShaderCacheImpl()
    private var key: Key? = null
    private var shader: RuntimeShader? = null

    fun obtain(geometry: BoundaryGeometry, optics: Boolean = false): RuntimeShader {
        if (optics) return geometry.opticalBakeShader(opticalShaders)
        val capacity =
            if (geometry.isAnalytic) 0 else shaderUniformCapacity(geometry.segmentCount, 1)
        val groupSize = geometry.segmentGroupSize(capacity)
        val next = Key(geometry.shaderKind(groupSize), capacity, groupSize)
        if (next == key) {
            return checkNotNull(shader).also { geometry.bindBoundary(it, capacity, groupSize) }
        }
        close()
        return geometry.createSdfBakeShader().also {
            shader = it
            key = next
        }
    }

    override fun close() {
        opticalShaders.clear()
        shader?.releaseSdfBakeShader()
        shader = null
        key = null
    }
}

internal expect fun RuntimeShader.releaseSdfBakeShader()

internal fun BoundaryGeometry.createSdfBakeShader(optics: Boolean = false): RuntimeShader {
    if (optics) return opticalBakeShader(RuntimeShaderCacheImpl())
    if (isAnalytic) return AnalyticSdfBakeShader.create().also { configureShader(it) }

    val capacity = shaderUniformCapacity(segmentCount, 1)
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

private fun BoundaryGeometry.opticalBakeShader(cache: RuntimeShaderCacheImpl): RuntimeShader =
    cache.obtainRuntimeShader("OpticalBake", GlassPrograms.opticalBake).apply {
        bindMipPathField(
            "pathField",
            buildMipPathField(this@opticalBakeShader, cache::obtainRuntimeShader),
        )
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
  float3 boundarySample = $nearestBoundaryShader;
  float distance = min(boundarySample.x, sdfRange);
  if (containsPoint(p)) distance = -distance;
  float3 value = float3(distance / sdfRange, boundarySample.yz);
  return half4((128.0 + clamp(value, -1.0, 1.0) * 127.0) / 255.0, 1.0);
}
"""
