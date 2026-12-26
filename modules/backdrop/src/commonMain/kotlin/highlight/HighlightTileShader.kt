package top.ltfan.m3x.backdrop.highlight

import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.AngleShader
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.angleProfileShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry

internal fun RuntimeShader.bindBevelSpecular(roughness: Float, gain: Float) {
    val exponent = 32f / (1f + 7f * roughness * roughness)
    setFloatUniform("specularParameters", exponent, gain * ((exponent + 2f) / 34f))
}

/** Shades a three-dimensional bevel from its directional lights. */
@Language("AGSL")
internal fun physicalHighlightTileShader(
    boundary: BoundaryGeometry,
    segmentCapacity: Int = boundary.segmentCount,
    segmentGroupSize: Int = 0,
    certifiedNormalsOnly: Boolean = false,
    hasDestination: Boolean = false,
    angleProfileCapacity: Int = 0,
    exclusionCount: Int = 0,
    lightCapacity: Int = 1,
    variableWidth: Boolean = false,
    useSdf: Boolean = false,
    usesSdfValidityMask: Boolean = false,
    smoothstepProfile: Boolean = true,
    edgeSamples: Int = HighlightPrecision.Default.edgeSamples,
    interiorSamples: Int = HighlightPrecision.Default.interiorSamples,
    reflection: HighlightReflectionShader? = null,
    defaultProfileAbscissas: Boolean = false,
): String {
    require(lightCapacity >= 1)
    val geometryShaderFunctions =
        boundary.shaderFunctions(segmentCapacity, segmentGroupSize, certifiedNormalsOnly)
    val sdfGeometryShaderFunctions = if (useSdf) sdfGeometryShader(usesSdfValidityMask) else ""
    val nearestBoundaryShader =
        when {
            useSdf -> "return sampleSdfNearest(p);"
            boundary.isAnalytic ->
                """
                float2 closest;
                float3 boundarySample = nearestBoundaryWithPosition(p, closest);
                return float4(boundarySample.x, boundarySample.yz, 1.0);
                """
                    .trimIndent()
            else ->
                """
                float2 closest;
                float3 boundarySample = nearestBoundaryWithPosition(p, maximumBandWidth + 1.5, closest);
                return float4(boundarySample.x, boundarySample.yz, 1.0);
                """
                    .trimIndent()
        }
    val signedNearestBoundaryShader =
        if (!useSdf && (boundary.isAnalytic || certifiedNormalsOnly)) {
            "" +
                """
                float2 closest;
                """
                    .trimIndent() +
                if (boundary.isAnalytic) {
                    "float3 boundarySample = nearestBoundaryWithPosition(p, closest);"
                } else {
                    "float3 boundarySample = nearestBoundaryWithPosition(p, maximumBandWidth + 1.5, closest);"
                } +
                """
                float normalOffset = dot(p - closest, boundarySample.yz);
                float tolerance = 0.0000038146973 * max(geometryScale, max(abs(p.x), abs(p.y))) + 0.00001;
                // Beyond a segment endpoint, its normal alone cannot determine the point's side.
                bool perpendicular = boundarySample.x > tolerance && abs(abs(normalOffset) - boundarySample.x) < tolerance;
                bool inside = perpendicular ? normalOffset < 0.0 : containsPoint(p);
                return float4(inside ? boundarySample.x : -boundarySample.x, boundarySample.yz, 1.0);
                """
                    .trimIndent()
        } else {
            """
            float4 boundarySample = nearestBoundaryForHighlight(p);
            return float4(containsPoint(p) ? boundarySample.x : -boundarySample.x, boundarySample.yzw);
            """
                .trimIndent()
        }
    val widthUniformsShader =
        if (angleProfileCapacity > 0) {
            angleProfileShader(angleProfileCapacity)
        } else {
            "uniform float constantWidthResponse;"
        }
    val widthResponseShader =
        if (angleProfileCapacity > 0) {
            "return angleProfileValue(angleFromNormal(normal));"
        } else {
            "return constantWidthResponse;"
        }
    val profileUniformsShader =
        if (smoothstepProfile) {
            ""
        } else {
            "uniform float4 profileCurve;"
        }
    val profileShaderFunctions =
        if (smoothstepProfile) {
            """
            float profileSlope(float depth) {
              return 6.0 * depth * (1.0 - depth);
            }
            """
                .trimIndent()
        } else {
            "" +
                """
                float profileSlope(float depth) {
                  if (isLinearCurve(profileCurve)) return 1.0;
                """
                    .trimIndent() +
                if (defaultProfileAbscissas) {
                    defaultProfileParameterShader("depth")
                } else {
                    "float t = backdropCurveParameter(depth, profileCurve);"
                } +
                """
                  float u = 1.0 - t;
                  float2 a = profileCurve.xy;
                  float2 b = profileCurve.zw;
                  float2 velocity = 3.0 * (u * u * a + 2.0 * u * t * (b - a) + t * t * (1.0 - b));
                  return velocity.y / max(velocity.x, 0.000001);
                }
                """
                    .trimIndent()
        }
    val widthGradientShader =
        if (variableWidth) {
            """
            float2 widthGradient(float2 p, float2 outward, float localBandWidth) {
              float2 tangent = float2(-outward.y, outward.x);
              // A wider derivative footprint avoids turning discrete contour normals into bright ridges.
              float front = nearbyWidth(p + tangent * 2.0, localBandWidth);
              float back = nearbyWidth(p - tangent * 2.0, localBandWidth);
              return tangent * ((front - back) * 0.25);
            }
            """
                .trimIndent()
        } else {
            """
            float2 widthGradient(float2 p, float2 outward, float localBandWidth) {
              return float2(0.0);
            }
            """
                .trimIndent()
        }
    if (reflection != null) {
        return reflectedHighlightShader(
            geometryShaderFunctions = geometryShaderFunctions,
            sdfGeometryShaderFunctions = sdfGeometryShaderFunctions,
            nearestBoundaryShader = nearestBoundaryShader,
            signedNearestBoundaryShader = signedNearestBoundaryShader,
            widthUniformsShader = widthUniformsShader,
            widthResponseShader = widthResponseShader,
            profileUniformsShader = profileUniformsShader,
            profileShaderFunctions =
                reflectionProfileShaderFunctions(smoothstepProfile, defaultProfileAbscissas),
            widthGradientShader = widthGradientShader,
            exclusionShaderFunctions = highlightExclusionShader(exclusionCount),
            reflection = reflection,
            variableWidth = variableWidth,
            conservativeReflectionCull = !useSdf && variableWidth && reflection.orderedControls,
            segmentCapacity = segmentCapacity,
            lightCapacity = lightCapacity,
            edgeSamples = edgeSamples,
            interiorSamples = interiorSamples,
        )
    }
    return physicalHighlightShaderSource(
        geometryShaderFunctions = geometryShaderFunctions,
        sdfGeometryShaderFunctions = sdfGeometryShaderFunctions,
        nearestBoundaryShader = nearestBoundaryShader,
        signedNearestBoundaryShader = signedNearestBoundaryShader,
        widthUniformsShader = widthUniformsShader,
        widthResponseShader = widthResponseShader,
        profileUniformsShader = profileUniformsShader,
        profileShaderFunctions = profileShaderFunctions,
        widthGradientShader = widthGradientShader,
        exclusionShaderFunctions = highlightExclusionShader(exclusionCount),
        destinationUniformsShader = if (hasDestination) DestinationUniformsShader else "",
        baseSampleShader = if (hasDestination) "destination.eval(coord)" else "half4(0.0)",
        opacityShader = if (hasDestination) "highlightOpacity" else "1.0",
        lightCapacity = lightCapacity,
        edgeSamples = edgeSamples,
        interiorSamples = interiorSamples,
        variableWidth = variableWidth,
    )
}

@Language("AGSL")
private fun physicalHighlightShaderSource(
    @Language("AGSL") geometryShaderFunctions: String,
    @Language("AGSL") sdfGeometryShaderFunctions: String,
    @Language("AGSL") nearestBoundaryShader: String,
    @Language("AGSL") signedNearestBoundaryShader: String,
    @Language("AGSL") widthUniformsShader: String,
    @Language("AGSL") widthResponseShader: String,
    @Language("AGSL") profileUniformsShader: String,
    @Language("AGSL") profileShaderFunctions: String,
    @Language("AGSL") widthGradientShader: String,
    @Language("AGSL") exclusionShaderFunctions: String,
    @Language("AGSL") destinationUniformsShader: String,
    @Language("AGSL") baseSampleShader: String,
    @Language("AGSL") opacityShader: String,
    lightCapacity: Int,
    edgeSamples: Int,
    interiorSamples: Int,
    variableWidth: Boolean,
): String =
    """
$geometryShaderFunctions
$sdfGeometryShaderFunctions
$HighlightCurveShader
uniform float4 tileBounds;
uniform float width;
uniform float height;
uniform float maximumBandWidth;
uniform float diffuseGain;
uniform float2 specularParameters;
uniform float maximumLuminanceGain;
layout(color) uniform float4 srgbMidGray;
$AngleShader
$exclusionShaderFunctions
$profileUniformsShader
$widthUniformsShader
$destinationUniformsShader
uniform int activeLightCount;
uniform float2 lightDirections[$lightCapacity];
uniform float4 lightColors[$lightCapacity];
$profileShaderFunctions
float4 nearestBoundaryForHighlight(float2 p) {
$nearestBoundaryShader
}
float4 signedNearestBoundaryForHighlight(float2 p) {
$signedNearestBoundaryShader
}
float contourWidthScale(float2 normal) {
$widthResponseShader
}
float nearbyWidth(float2 p, float fallbackWidth) {
  float4 nearest = nearestBoundaryForHighlight(p);
  if (nearest.w < 0.5 || nearest.x > maximumBandWidth + 0.5) return fallbackWidth;
  return width * contourWidthScale(nearest.yz);
}
$widthGradientShader
bool excludedAt(float2 outwardNormal) {
  return exclusionWeight(outwardNormal) == 0.0;
}
float luminance(float3 color) {
  return dot(color, float3(0.2126, 0.7152, 0.0722));
}
float maxChannel(float3 color) {
  return max(color.r, max(color.g, color.b));
}
$DestinationCompositionShader
$HighlightColorSpaceShader
float directionalLampResponse(float towardLight, float normalZ) {
  float lambert = max(towardLight, 0.0);
  if (specularParameters.y == 0.0 || lambert == 0.0) return lambert * diffuseGain;
  float towardHalfway = (towardLight + normalZ) * 0.707106781;
  float specular = pow(max(towardHalfway, 0.0), specularParameters.x);
  return lambert * (diffuseGain + specularParameters.y * specular);
}
float4 shadeBevelLamps(float2 outward, float2 widthSlope, float bandWidth, float distance,
    float4 base) {
  float depth = distance / bandWidth;
  float slope = height * profileSlope(depth) / bandWidth;
  ${if (variableWidth) """
  float2 horizontal = (outward + depth * widthSlope) * slope;
  float normalZ = inversesqrt(1.0 + dot(horizontal, horizontal));
""" else """
  // A constant-width bevel tilts directly along its boundary normal.
  float normalZ = inversesqrt(1.0 + slope * slope);
  float projectedSlope = slope * normalZ;
"""}
  float3 lamps = float3(0.0);
  for (int i = 0; i < $lightCapacity; ++i) {
    if (i >= activeLightCount) break;
    float towardLight = ${if (variableWidth) "dot(horizontal, lightDirections[i]) * normalZ"
                        else "dot(outward, lightDirections[i]) * projectedSlope"};
    float amount = lightColors[i].a * directionalLampResponse(towardLight, normalZ);
    lamps += max(lightColors[i].rgb, float3(0.0)) * amount;
  }
  return composeBevel(base, lamps, $opacityShader);
}
float projectedFootprintCdf(float value, float2 outward, float2 size) {
  float2 axes = abs(outward) * size;
  float span = axes.x + axes.y;
  float x = clamp(value + span * 0.5, 0.0, span);
  if (min(axes.x, axes.y) < 0.00001) return x / span;
  float a = max(x - axes.x, 0.0);
  float b = max(x - axes.y, 0.0);
  return clamp((x * x - a * a - b * b) / (2.0 * axes.x * axes.y), 0.0, 1.0);
}
float projectedPixelCdf(float value, float2 outward) {
  return projectedFootprintCdf(value, outward, float2(1.0));
}
half4 shadeAt(float2 coord) {
  half4 base = $baseSampleShader;
  float2 p = coord - origin;
  if (width <= 0.0 || height <= 0.0) return base;
  float4 nearest = nearestBoundaryForHighlight(p);
  if (nearest.w < 0.5 || nearest.x >= maximumBandWidth + 0.75) return base;
  float2 outward = nearest.yz;
  float bandWidth = width * contourWidthScale(outward);
  float footprint = 0.5 * (abs(outward.x) + abs(outward.y));
  if (bandWidth <= 0.0 || nearest.x >= bandWidth + footprint) return base;
  float distance = nearest.x;
  if (distance < footprint && !containsPoint(p)) distance = -distance;
  if (excludedAt(outward)) return base;
  // Untagged sRGB targets leave the color transform of the known mid-gray at 0.5.
  bool untagged = toLinearSrgb(srgbMidGray.rgb).r > 0.4;
  float alpha = float(base.a);
  float3 linearRgb = decodeHighlightColor(float3(base.rgb) / max(alpha, 0.000001), untagged);
  float4 linearBase = float4(linearRgb * alpha, alpha);
  float2 widthSlope = widthGradient(p, outward, bandWidth);
  bool interior = bandWidth >= 4.0 && distance >= footprint && distance + footprint <= bandWidth;
  if (interior && $interiorSamples == 1) {
    return encodeBevel(shadeBevelLamps(outward, widthSlope, bandWidth, distance, linearBase), untagged);
  }
  // Integrate over the covered portion of the pixel; the outline clip supplies silhouette coverage.
  float coveredStart = max(0.0, distance - footprint);
  float pixelEnd = distance + footprint;
  float coveredEnd = min(bandWidth, pixelEnd);
  float coveredLength = coveredEnd - coveredStart;
  if (coveredLength <= 0.0) return base;
  int sampleCount = interior ? $interiorSamples : $edgeSamples;
  float step = coveredLength / float(sampleCount);
  float4 sum = float4(0.0);
  float firstCdf = projectedPixelCdf(coveredStart - distance, outward);
  float previousCdf = firstCdf;
  for (int i = 0; i < ${maxOf(edgeSamples, interiorSamples)}; ++i) {
    if (i >= sampleCount) break;
    float start = coveredStart + float(i) * step;
    float end = start + step;
    float sampleDistance = (start + end) * 0.5;
    float endCdf = projectedPixelCdf(end - distance, outward);
    float weight = endCdf - previousCdf;
    previousCdf = endCdf;
    sum += shadeBevelLamps(outward, widthSlope, bandWidth, sampleDistance, linearBase) * weight;
  }
  float covered = previousCdf - firstCdf;
  float inside = 1.0 - projectedPixelCdf(-distance, outward);
  float4 direct = (sum + linearBase * max(inside - covered, 0.0)) / max(inside, 0.000001);
  return encodeBevel(direct, untagged);
}
half4 main(float2 coord) {
  float2 p = coord - origin;
  if (
    p.x < tileBounds.x ||
    p.y < tileBounds.y ||
    p.x >= tileBounds.z ||
    p.y >= tileBounds.w
  ) return half4(0.0);
  return shadeAt(coord);
}
"""

@Language("AGSL")
private const val DestinationUniformsShader =
    """
    uniform shader destination;
    uniform float highlightOpacity;
    """
        .trimIndent()

@Language("AGSL")
private const val DestinationCompositionShader =
    """
    float gamutScale(float chroma, float level, float peak) {
      if (chroma > 0.0) return (peak - level) / chroma;
      if (chroma < 0.0) return level / -chroma;
      return 1.0;
    }
    float softLimitGain(float gain, float limit) {
      float knee = limit * 0.5;
      float excess = max(gain - knee, 0.0);
      return min(gain, knee) + knee * (excess / max(knee + excess, 0.000001));
    }
    float4 composeBevel(float4 base, float3 lamps, float opacity) {
      float lampLevel = luminance(lamps);
      if (lampLevel <= 0.0) return base;
      float alpha = base.a;
      float3 original = base.rgb / max(alpha, 0.000001);
      float level = max(luminance(original), 0.0);
      float basePeak = max(1.0, maxChannel(original));
      // Reserve more of the SDR gamut for chroma on pale materials, where headroom is tight.
      float lampFraction = mix(0.8, 0.32, smoothstep(0.65, 0.9, level));
      float lampHeadroom = lampFraction * (basePeak - level) + max(lampLevel - 1.0, 0.0);
      float lampLift = softLimitGain(lampLevel * 0.65, min(maximumLuminanceGain, max(lampHeadroom, 0.0)));
      float lampScale = lampLift / max(lampLevel, 0.000001);
      float target = level + lampLift;
      float3 chroma = original - level + (lamps - lampLevel) * lampScale;
      float peak = max(basePeak, level + max(lampLevel - 1.0, 0.0));
      float scale = clamp(min(gamutScale(chroma.r, target, peak),
          min(gamutScale(chroma.g, target, peak), gamutScale(chroma.b, target, peak))), 0.0, 1.0);
      float3 color = float3(target) + chroma * scale;
      // A translucent surface also carries the light over its uncovered portion.
      float3 emission = lamps * lampScale;
      float glowAlpha = clamp(maxChannel(emission), 0.0, 1.0);
      float4 result = float4(color * alpha + emission * (1.0 - alpha), alpha + glowAlpha * (1.0 - alpha));
      return mix(base, result, opacity);
    }
    """
        .trimIndent()
