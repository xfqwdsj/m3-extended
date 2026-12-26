package top.ltfan.m3x.backdrop.effects

import kotlin.math.abs
import top.ltfan.m3x.backdrop.BuiltinRuntimeShader
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry
import top.ltfan.m3x.backdrop.internal.writeHalf

internal expect fun RuntimeShader.bindMipPathField(name: String, field: RuntimeShader)

internal expect fun RuntimeShader.bindSegmentTexture(width: Int, height: Int, pixels: ByteArray)

internal const val MaxFieldPages = 64
private const val Groups = PresetSegmentCapacity / PresetSegmentGroup
private const val MaxIndependentFields = 3

/**
 * Each page stores endpoint vectors and their rounding residuals in two adjacent F16 rows. Large
 * paths also store group boxes and packed normal signs in the same texture.
 */
private class SegmentTexture(pages: Int, paged: Boolean) {
    val width =
        if (paged) PresetSegmentCapacity + Groups + PresetSegmentCapacity / 4
        else PresetSegmentCapacity
    val height = pages * 2
    val pixels = ByteArray(width * height * 8)

    fun write(page: Int, column: Int, value: Float) {
        val offset = page * width * 16 + column * 2
        // Round to the ten explicit mantissa bits of the first texel.
        val bits = value.toBits()
        val high =
            if (abs(value) < 6.1035156E-5f) 0f
            else Float.fromBits((bits + 0xfff + ((bits ushr 13) and 1)) and -8192)
        pixels.writeHalf(offset, high)
        pixels.writeHalf(offset + width * 8, value - high)
    }

    fun sign(page: Int, member: Int, value: Float) {
        pixels.writeHalf(
            (page * 2 + 1) * width * 8 + (PresetSegmentCapacity + Groups) * 8 + member * 2,
            value,
        )
    }
}

/**
 * Keep each compiled loop within the Android runtime shader budget. Large contours share a sampler
 * across pages so fragment uniform and sampler use stays bounded per batch.
 */
internal fun buildMipPathField(
    geometry: BoundaryGeometry,
    obtain: (String, BuiltinRuntimeShader) -> RuntimeShader,
): RuntimeShader {
    geometry.continuousBoundary?.let { boundary ->
        return obtain("MipContinuousField", GlassPrograms.continuousField).apply {
            bindContinuousBoundary(boundary)
        }
    }
    require(geometry.segmentCount > 0 && geometry.coordinateScale.isFinite())
    val size = PresetSegmentCapacity
    val chunks = (geometry.segmentCount + size - 1) / size
    val capacity = chunks * size
    val segments = geometry.paddedSegments(capacity)
    val signs = geometry.paddedNormalSigns(capacity)
    val bounds = geometry.segmentGroupBounds(capacity, PresetSegmentGroup)
    val paged = chunks > MaxIndependentFields
    val batch = if (paged) MaxFieldPages else 1
    var scale = 1f
    while (geometry.coordinateScale / scale > 65504f) scale *= 2f

    fun field(first: Int): RuntimeShader {
        val start = first * batch
        val pages = minOf(chunks - start, batch)
        val texture = SegmentTexture(pages, paged)
        val boxes = if (paged) FloatArray(MaxFieldPages * 4) else null
        for (page in 0 until pages) {
            val base = (start + page) * size
            for (i in 0 until size * 4) texture.write(page, i, segments[base * 4 + i] / scale)
            if (boxes == null) continue
            for (i in 0 until size) texture.sign(page, i, signs[base + i])
            for (i in 0 until Groups * 4) {
                val value = bounds[(start + page) * Groups * 4 + i]
                texture.write(page, size * 4 + i, value / scale)
                val index = page * 4 + i % 4
                boxes[index] =
                    when {
                        i < 4 -> value
                        i % 4 < 2 -> minOf(boxes[index], value)
                        else -> maxOf(boxes[index], value)
                    }
            }
        }
        val program = if (paged) GlassPrograms.pagedField else GlassPrograms.pathField
        val shader = obtain("MipPathField.$first", program)
        geometry.configureShader(shader)
        shader.setIntUniform(
            "activeSegmentCount",
            minOf(pages * size, geometry.segmentCount - start * size),
        )
        shader.setFloatUniform("segmentScale", scale)
        shader.bindSegmentTexture(texture.width, texture.height, texture.pixels)
        if (boxes == null) {
            shader.setFloatUniform(
                "segmentNormalSigns",
                if (chunks == 1) signs else signs.copyOfRange(start * size, (start + 1) * size),
            )
            shader.setFloatUniform(
                "segmentGroupBounds",
                if (chunks == 1) bounds
                else bounds.copyOfRange(start * Groups * 4, (start + 1) * Groups * 4),
            )
            return shader
        }
        return obtain("MipPageSearch.$first", GlassPrograms.pageSearch).apply {
            setIntUniform("count", pages)
            setFloatUniform("boxes", boxes)
            bindMipPathField("query", shader)
        }
    }
    fun build(first: Int, end: Int): RuntimeShader {
        if (end - first == 1) return field(first)
        val middle = (first + end) / 2
        return obtain("MipPathMerge.$middle", GlassPrograms.mergeFields).apply {
            bindMipPathField("leftField", build(first, middle))
            bindMipPathField("rightField", build(middle, end))
        }
    }
    return build(0, (chunks + batch - 1) / batch)
}
