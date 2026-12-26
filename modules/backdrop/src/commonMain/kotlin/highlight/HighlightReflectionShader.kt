package top.ltfan.m3x.backdrop.highlight

import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.AngleShader

internal data class HighlightReflectionShader(
    val mode: HighlightEnvironment,
    val projectedSamples: Int,
    val hasContourColorSpread: Boolean,
    val orderedControls: Boolean,
)

@Language("AGSL")
internal fun reflectionProfileShaderFunctions(
    smoothstepProfile: Boolean,
    defaultProfileAbscissas: Boolean,
): String {
    if (smoothstepProfile) {
        return """
        float profileParameter(float x) { return x; }
        float profilePosition(float t) { return t; }
        float2 profileAtParameter(float t) {
          return float2(t * t * (3.0 - 2.0 * t), 6.0 * t * (1.0 - t));
        }
        float2 profileHeightAndSlope(float x) { return profileAtParameter(x); }
        float maximumProfileSlopeAt(float low, float high) {
          float x = clamp(0.5, low, high);
          return 6.0 * x * (1.0 - x);
        }
        float maximumProfileSlope(float low, float high) { return maximumProfileSlopeAt(low, high); }
        float maximumSlopeParameter(float low, float high) { return clamp(0.5, low, high); }
        float profileGradientProductBound(float maximumWidthSlope) {
          return length(float2(0.888889, 0.632813 * maximumWidthSlope));
        }
        """
            .trimIndent()
    }
    return """
float profileParameter(float x) {
  if (x <= 0.0 || x >= 1.0) return x;
  ${if (defaultProfileAbscissas) """
  ${defaultProfileParameterShader("x")}
  return t;
""" else """
  return backdropCurveParameter(x, profileCurve);
"""}
}
float profilePosition(float t) {
${if (defaultProfileAbscissas) """
  return backdropCurveAxis(t, $DefaultProfileX1, $DefaultProfileX2);
""" else """
  return isLinearCurve(profileCurve) ? t : backdropCurveAxis(t, profileCurve.x, profileCurve.z);
"""}
}
float2 profileAtParameter(float t) {
  if (isLinearCurve(profileCurve)) return float2(t, 1.0);
  float u = 1.0 - t;
  float2 a = profileCurve.xy;
  float2 b = profileCurve.zw;
  float2 velocity = 3.0 * (u * u * a + 2.0 * u * t * (b - a) + t * t * (1.0 - b));
  return float2(clamp(backdropCurveAxis(t, a.y, b.y), 0.0, 1.0), velocity.y / max(velocity.x, 0.000001));
}
float2 profileHeightAndSlope(float x) { return profileAtParameter(profileParameter(x)); }
float profileDerivativePolynomial(float t, float first, float second) {
  return first + 2.0 * (second - 2.0 * first) * t +
      (1.0 - 3.0 * second + 3.0 * first) * t * t;
}
float maximumProfileSlopeAt(float low, float high) {
  if (isLinearCurve(profileCurve)) return 1.0;
  float lo = max(0.0, low - 0.000016);
  float hi = min(1.0, high + 0.000016);
  float2 a = profileCurve.xy;
  float2 b = profileCurve.zw;
  float minimumX = min(profileDerivativePolynomial(lo, a.x, b.x),
      profileDerivativePolynomial(hi, a.x, b.x));
  float maximumY = max(profileDerivativePolynomial(lo, a.y, b.y),
      profileDerivativePolynomial(hi, a.y, b.y));
  float2 quadratic = 1.0 - 3.0 * b + 3.0 * a;
  if (quadratic.x > 0.0) {
    float vertex = clamp((2.0 * a.x - b.x) / quadratic.x, lo, hi);
    minimumX = min(minimumX, profileDerivativePolynomial(vertex, a.x, b.x));
  }
  if (quadratic.y < 0.0) {
    float vertex = clamp((2.0 * a.y - b.y) / quadratic.y, lo, hi);
    maximumY = max(maximumY, profileDerivativePolynomial(vertex, a.y, b.y));
  }
  return max(0.0, 3.0 * maximumY) / max(3.0 * minimumX, 0.000001);
}
float maximumProfileSlope(float low, float high) {
  return maximumProfileSlopeAt(profileParameter(low), profileParameter(high));
}
float maximumSlopeParameter(float low, float high) {
  if (isLinearCurve(profileCurve)) return low;
  float4 c = profileCurve;
  float2 a = c.xy;
  float2 b = 2.0 * (c.zw - 2.0 * c.xy);
  float2 d = 1.0 - 3.0 * c.zw + 3.0 * c.xy;
  float qa = d.y * b.x - d.x * b.y;
  float qb = 2.0 * (d.y * a.x - d.x * a.y);
  float qc = b.y * a.x - b.x * a.y;
  float discriminant = qb * qb - 4.0 * qa * qc;
  float2 roots = float2(low);
  if (abs(qa) < 0.000001) {
    if (abs(qb) >= 0.000001) roots = float2(-qc / qb);
  } else if (discriminant >= 0.0) {
    roots = (-qb + float2(-1.0, 1.0) * sqrt(discriminant)) / (2.0 * qa);
  }
  roots = clamp(roots, low, high);
  float best = profileAtParameter(low).y > profileAtParameter(high).y ? low : high;
  if (profileAtParameter(roots.x).y > profileAtParameter(best).y) best = roots.x;
  if (profileAtParameter(roots.y).y > profileAtParameter(best).y) best = roots.y;
  return best;
}
float slopeRatio(float numerator, float denominator) {
  return denominator > 0.0 ? numerator / denominator : (numerator > 0.0 ? 3.0e+38 : 0.0);
}
float profileSlopeProductBound() {
  float x1 = profileCurve.x;
  float x2 = profileCurve.z;
  float3 dx = float3(x1, x2 - x1, 1.0 - x2);
  float3 dy = float3(profileCurve.y, profileCurve.w - profileCurve.y, 1.0 - profileCurve.w);
  // The ratio is bounded by its degree-five Bernstein coefficient ratios.
  float a = slopeRatio(3.0 * x1 * dy.x, 2.0 * dx.y + 3.0 * dx.x);
  float b = slopeRatio(6.0 * x1 * dy.y + 3.0 * x2 * dy.x, dx.z + 6.0 * dx.y + 3.0 * dx.x);
  float c = slopeRatio(3.0 * x1 * dy.z + 6.0 * x2 * dy.y + dy.x, 3.0 * dx.z + 6.0 * dx.y + dx.x);
  float d = slopeRatio(3.0 * x2 * dy.z + 2.0 * dy.y, 3.0 * dx.z + 2.0 * dx.y);
  float e = slopeRatio(dy.z, dx.z);
  return max(max(max(a, b), max(c, d)), e);
}
float profileGradientProductBound(float maximumWidthSlope) {
  if (profileCurve.x == 0.1 && profileCurve.y == 0.8 && profileCurve.z == 0.75 && profileCurve.w == 1.0) {
    // Bernstein bounds for x*y'/x' and x*x*y'/x' of the default curve.
    return length(float2(0.431461, 0.233666 * maximumWidthSlope));
  }
  return profileSlopeProductBound() * sqrt(1.0 + maximumWidthSlope * maximumWidthSlope);
}
"""
}

@Language("AGSL")
internal fun reflectedHighlightShader(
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
    reflection: HighlightReflectionShader,
    variableWidth: Boolean,
    conservativeReflectionCull: Boolean,
    segmentCapacity: Int,
    lightCapacity: Int,
    edgeSamples: Int,
    interiorSamples: Int,
): String {
    val hasPlane = reflection.mode == HighlightEnvironment.Plane
    val hasLightBand = reflection.mode == HighlightEnvironment.ParallelLightBand
    val hasContourColorSpread = reflection.hasContourColorSpread
    val projectedSamples = reflection.projectedSamples
    val environmentContributionShader =
        if (hasLightBand) ParallelLightBandContributionShader
        else PlaneEnvironmentContributionShader
    return """
$geometryShaderFunctions
$sdfGeometryShaderFunctions
$HighlightCurveShader
uniform float4 tileBounds;
uniform float width;
uniform float height;
uniform float maximumBandWidth;
uniform float environmentGain;
uniform float diffuseGain;
uniform float roughness;
uniform float specularGain;
uniform float reflectionTint;
uniform float maximumLuminanceGain;
layout(color) uniform float4 srgbMidGray;
uniform float reflectionDistance;
$AngleShader
uniform float4 edgeBounds;
$exclusionShaderFunctions
$profileUniformsShader
$widthUniformsShader
$ReflectionInputUniformsShader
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
float4 bevelOpticsWithProfile(float2 outward, float2 widthSlope, float bandWidth, float distance,
    float2 profile) {
  float depth = distance / bandWidth;
  float2 gradient = (-outward - depth * widthSlope) * (height * profile.y / bandWidth);
  return float4(normalize(float3(-gradient, 1.0)), height * profile.x);
}
float4 bevelOptics(float2 outward, float2 widthSlope, float bandWidth, float distance) {
  return bevelOpticsWithProfile(outward, widthSlope, bandWidth, distance,
      profileHeightAndSlope(distance / bandWidth));
}
float4 environmentLinear(float2 source, bool untagged) {
  float4 color = float4(destination.eval(source));
  return float4(color.a > 0.0 ? max(decodeHighlightColor(color.rgb / color.a, untagged), float3(0.0)) * color.a : float3(0.0), color.a);
}
float directionalLampResponse(float3 normal, float2 direction, float reflectance) {
  float lambert = max(dot(normal, float3(direction, 0.0)), 0.0);
  float3 halfway = float3(direction, 1.0) * 0.707106781;
  float exponent = 32.0 / (1.0 + 7.0 * roughness * roughness);
  float specular = pow(max(dot(normal, halfway), 0.0), exponent) * (exponent + 2.0) / 34.0;
  return lambert * (diffuseGain + reflectance * specularGain * specular);
}
struct BevelReflection {
  float3 color;
  float energy;
  float tint;
};
BevelReflection sampleBevelReflection(float2 p, float2 outward, float4 optics, float reflectance, bool untagged) {
  float3 normal = optics.xyz;
  float surfaceHeight = optics.w;
  float3 reflection = float3(0.0);
  float reflectedEnergy = 0.0;
  float tintWeight = 0.0;
  $environmentContributionShader
  return BevelReflection(reflection, reflectedEnergy, tintWeight);
}
float3 reflectedRadiance(BevelReflection reflection) {
  return reflection.color * (reflection.energy / max(luminance(reflection.color), 0.000001));
}
float3 sampleBevelLamps(float3 normal, float reflectance) {
  float3 lamps = float3(0.0);
  for (int i = 0; i < $lightCapacity; ++i) {
    if (i >= activeLightCount) break;
    float amount = lightColors[i].a *
        directionalLampResponse(normal, lightDirections[i], reflectance);
    lamps += max(lightColors[i].rgb, float3(0.0)) * amount;
  }
  return lamps;
}
float4 shadeBevel(
  float2 p, float2 outward, float2 widthSlope, float bandWidth, float distance,
  float reflectance, float4 base, bool untagged
) {
  float4 optics = bevelOptics(outward, widthSlope, bandWidth, distance);
  BevelReflection reflection = sampleBevelReflection(p, outward, optics, reflectance, untagged);
  float3 lamps = sampleBevelLamps(optics.xyz, reflectance);
  ${if (hasLightBand) """
  return composeBevel(base, lamps + reflectedRadiance(reflection), reflection.color,
      float3(0.0), 0.0, reflection.tint, highlightOpacity);
""" else """
  return composeBevel(base, lamps, reflection.color, reflectedRadiance(reflection),
      reflection.energy, reflection.tint, highlightOpacity);
"""}
}
float4 shadeBevelLamps(float2 outward, float2 widthSlope, float bandWidth, float distance,
    float reflectance, float4 base) {
  float4 optics = bevelOptics(outward, widthSlope, bandWidth, distance);
  return composeBevel(base, sampleBevelLamps(optics.xyz, reflectance), float3(0.0),
      float3(0.0), 0.0, 0.0, highlightOpacity);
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
float2 footprintTangentRange(float2 outward, float offset, float2 size) {
  float2 tangent = float2(-outward.y, outward.x);
  float2 range = float2(-2.0, 2.0);
  if (abs(tangent.x) > 0.00001) {
    float2 x = (float2(-0.5, 0.5) * size.x + outward.x * offset) / tangent.x;
    range = float2(max(range.x, min(x.x, x.y)), min(range.y, max(x.x, x.y)));
  }
  if (abs(tangent.y) > 0.00001) {
    float2 y = (float2(-0.5, 0.5) * size.y + outward.y * offset) / tangent.y;
    range = float2(max(range.x, min(y.x, y.y)), min(range.y, max(y.x, y.y)));
  }
  return range;
}
float2 pixelTangentRange(float2 outward, float offset) {
  return footprintTangentRange(outward, offset, float2(1.0));
}
float maximumBevelGradient(float2 outward, float2 widthSlope, float bandWidth, float low, float high) {
  float2 first = -outward - (low / bandWidth) * widthSlope;
  float2 last = -outward - (high / bandWidth) * widthSlope;
  return height / bandWidth * maximumProfileSlope(low / bandWidth, high / bandWidth) *
      max(length(first), length(last));
}
bool bevelCanReflect(float2 outward, float2 widthSlope, float bandWidth, float low, float high) {
  float maxSlope = maximumBevelGradient(outward, widthSlope, bandWidth, low, high) * 1.0001;
  if (maxSlope <= 1.0) return false;
  if (!${reflection.orderedControls}) return true;
  float minHeight = height * max(0.0, profileHeightAndSlope(low / bandWidth).x - 0.00005);
  return 2.0 * minHeight < reflectionDistance * (maxSlope - 1.0 / maxSlope);
}
bool bevelCanReflectAt(float2 outward, float2 widthSlope, float bandWidth, float low, float high,
    float lowParameter, float highParameter) {
  float2 first = -outward - (low / bandWidth) * widthSlope;
  float2 last = -outward - (high / bandWidth) * widthSlope;
  float maxSlope = height / bandWidth * maximumProfileSlopeAt(lowParameter, highParameter) *
      max(length(first), length(last)) * 1.0001;
  if (maxSlope <= 1.0) return false;
  if (!${reflection.orderedControls}) return true;
  float minHeight = height * max(0.0, profileAtParameter(lowParameter).x - 0.00005);
  return 2.0 * minHeight < reflectionDistance * (maxSlope - 1.0 / maxSlope);
}
${if (hasContourColorSpread) ContourColorSpreadShader else ""}
${when {
    !hasPlane -> ""
    projectedSamples == 0 -> FullReflectionFootprintShader
    else -> projectedReflectionFootprintShader(projectedSamples, hasContourColorSpread)
}}
half4 shadeAt(float2 coord) {
  half4 base = destination.eval(coord);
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
  float reflectance = 1.0;
  // Integrate over the covered portion of the pixel; the outline clip supplies silhouette coverage.
  float coveredStart = max(0.0, distance - footprint);
  float pixelEnd = distance + footprint;
  float coveredEnd = min(bandWidth, pixelEnd);
  float coveredLength = coveredEnd - coveredStart;
  if (coveredLength <= 0.0) return base;
  ${coveredPixelShadingShader(hasLightBand, hasPlane, projectedSamples, hasContourColorSpread,
    conservativeReflectionCull, variableWidth, segmentCapacity, edgeSamples, interiorSamples,)}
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
}

@Language("AGSL")
private fun coveredPixelShadingShader(
    hasLightBand: Boolean,
    hasPlane: Boolean,
    projectedSamples: Int,
    hasContourColorSpread: Boolean,
    conservativeReflectionCull: Boolean,
    variableWidth: Boolean,
    segmentCapacity: Int,
    edgeSamples: Int,
    interiorSamples: Int,
): String {
    if (hasLightBand) {
        return """
bool interior = bandWidth >= 4.0 && distance >= footprint && pixelEnd <= bandWidth;
if (interior && $interiorSamples == 1) {
  return encodeBevel(
      shadeBevel(p, outward, widthSlope, bandWidth, distance, reflectance, linearBase, untagged),
      untagged);
}
int sampleCount = interior ? $interiorSamples : $edgeSamples;
float bandStep = coveredLength / float(sampleCount);
float4 bandSum = float4(0.0);
float bandCovered = 0.0;
for (int i = 0; i < ${maxOf(edgeSamples, interiorSamples)}; ++i) {
  if (i >= sampleCount) break;
  float start = coveredStart + float(i) * bandStep;
  float end = start + bandStep;
  float sampleDistance = (start + end) * 0.5;
  float weight = projectedPixelCdf(end - distance, outward) - projectedPixelCdf(start - distance, outward);
  float2 samplePoint = p - outward * (sampleDistance - distance);
  bandSum += shadeBevel(samplePoint, outward, widthSlope, bandWidth, sampleDistance,
      reflectance, linearBase, untagged) * weight;
  bandCovered += weight;
}
float bandInside = 1.0 - projectedPixelCdf(-distance, outward);
return encodeBevel((bandSum + linearBase * max(bandInside - bandCovered, 0.0)) /
    max(bandInside, 0.000001), untagged);
"""
    }
    val reflectionCompositionShader =
        if (hasPlane) {
            val shadingShader =
                if (projectedSamples == 0) {
                    val lampLevelShader =
                        if (hasContourColorSpread) "float lampLevel = luminance(direct.rgb);"
                        else ""
                    lampLevelShader +
                        FullReflectionCompositionShader +
                        if (hasContourColorSpread) {
                            """
                            float middle = (coveredStart + coveredEnd) * 0.5;
                            float coverage = (projectedPixelCdf(coveredEnd - distance, outward) -
                                projectedPixelCdf(coveredStart - distance, outward)) /
                                max(1.0 - projectedPixelCdf(-distance, outward), 0.000001);
                            direct = finishContourColorSpread(p - outward * (middle - distance), outward,
                                bevelOptics(outward, widthSlope, bandWidth, middle), middle / bandWidth, reflectance,
                                linearBase, direct, lampLevel,
                                0.0, 0.0, coverage, untagged, highlightOpacity);
                            """
                                .trimIndent()
                        } else ""
                } else {
                    ProjectedReflectionCallShader
                }
            """
if (!noReflection) {
  $shadingShader
}
"""
        } else ""
    return """
// Stable tangent samples and signed-distance Lipschitz bound their distance from the center.
float distanceMargin = 1.54 + 0.000001907349 * ($segmentCapacity.0 + 4.0) *
    max(geometryScale, max(abs(p.x), abs(p.y)) + 1.0);
bool globalNoReflection = $conservativeReflectionCull && distance > distanceMargin &&
    distance - distanceMargin > height * profileGradientProductBound(maximumBandWidth * 0.25) * 1.001;
bool noReflection = $hasPlane && (globalNoReflection ||
    (!$variableWidth && !bevelCanReflect(outward, widthSlope, bandWidth, coveredStart, coveredEnd)));
if (noReflection && $interiorSamples == 1 && bandWidth >= 4.0 &&
    distance >= footprint && pixelEnd <= bandWidth) {
  return encodeBevel(
      shadeBevel(p, outward, widthSlope, bandWidth, distance, reflectance, linearBase, untagged),
      untagged);
}
float4 direct;
bool interior = bandWidth >= 4.0 && distance >= footprint && pixelEnd <= bandWidth;
if (interior && $interiorSamples == 1) {
  direct = shadeBevelLamps(outward, widthSlope, bandWidth, distance, reflectance, linearBase);
} else {
  int sampleCount = interior ? $interiorSamples : $edgeSamples;
  float step = coveredLength / float(sampleCount);
  float4 sum = float4(0.0);
  float covered = 0.0;
  for (int i = 0; i < ${maxOf(edgeSamples, interiorSamples)}; ++i) {
    if (i >= sampleCount) break;
    float start = coveredStart + float(i) * step;
    float end = start + step;
    float sampleDistance = (start + end) * 0.5;
    float weight = projectedPixelCdf(end - distance, outward) - projectedPixelCdf(start - distance, outward);
    sum += shadeBevelLamps(outward, widthSlope, bandWidth, sampleDistance, reflectance, linearBase) * weight;
    covered += weight;
  }
  float inside = 1.0 - projectedPixelCdf(-distance, outward);
  direct = (sum + linearBase * max(inside - covered, 0.0)) / max(inside, 0.000001);
}
$reflectionCompositionShader
return encodeBevel(direct, untagged);
"""
}

@Language("AGSL")
private const val FullReflectionFootprintShader =
    """
    struct FootprintGeometry {
      float2 point;
      float2 outward;
      float2 slope;
      float bandWidth;
      float distance;
      float reflectance;
    };
    bool sameFootprintOptics(FootprintGeometry first, FootprintGeometry second) {
      return first.outward.x == second.outward.x && first.outward.y == second.outward.y &&
          first.slope.x == second.slope.x && first.slope.y == second.slope.y &&
          first.bandWidth == second.bandWidth && first.reflectance == second.reflectance;
    }
    FootprintGeometry footprintGeometry(float2 point) {
      float4 nearest = signedNearestBoundaryForHighlight(point);
      float2 outward = nearest.yz;
      float localWidth = width * contourWidthScale(outward);
      float signedDistance = nearest.x;
      float reflectance = 1.0;
      return FootprintGeometry(point, outward, widthGradient(point, outward, localWidth),
          localWidth, signedDistance, reflectance);
    }
    bool footprintCanReflect(FootprintGeometry geometry, float2 center, float margin) {
      if (geometry.bandWidth <= 0.0) return false;
      float distance = geometry.distance - dot(center - geometry.point, geometry.outward);
      float radius = 0.5 * (abs(geometry.outward.x) + abs(geometry.outward.y)) + margin;
      float low = max(0.0, distance - radius);
      float high = min(geometry.bandWidth, distance + radius);
      return low < high && bevelCanReflect(geometry.outward, geometry.slope, geometry.bandWidth, low, high);
    }
    float3 reflectionFootprintPointWithOptics(float2 p, float2 outward, float distance, float depth, float4 optics) {
      float2 point = p - outward * (depth - distance);
      float3 reflected = reflect(float3(0.0, 0.0, -1.0), optics.xyz);
      if (optics.w <= 0.000001 || reflected.z >= -0.000001) return float3(0.0);
      float2 offset = reflected.xy * (-optics.w / reflected.z);
      if (length(offset) >= reflectionDistance) return float3(0.0);
      return float3(point + offset, 1.0);
    }
    struct FootprintIntegral {
      float4 difference;
      float tint;
      float tintSquare;
      float coverage;
    };
    FootprintIntegral shadeReflectionPatch(FootprintGeometry geometry, float2 size, float4 base, bool untagged) {
      float2 p = geometry.point;
      float2 outward = geometry.outward;
      if (dot(outward, outward) < 0.5) {
        float inside = containsPoint(p) ? 1.0 : 0.0;
        return FootprintIntegral(float4(0.0), 0.0, 0.0, inside);
      }
      float footprint = 0.5 * dot(abs(outward), size);
      float inside = 1.0 - projectedFootprintCdf(-geometry.distance, outward, size);
      if (inside <= 0.0) return FootprintIntegral(float4(0.0), 0.0, 0.0, 0.0);
      float low = max(0.0, geometry.distance - footprint);
      float high = min(geometry.bandWidth, geometry.distance + footprint);
      if (geometry.bandWidth <= 0.0 || low >= high ||
          excludedAt(outward) ||
          !bevelCanReflect(outward, geometry.slope, geometry.bandWidth, low, high)) {
        return FootprintIntegral(float4(0.0), 0.0, 0.0, inside);
      }
      int node = 1;
      int level = 0;
      float span = high - low;
      float lowParameter = profileParameter(low / geometry.bandWidth);
      float highParameter = profileParameter(high / geometry.bandWidth);
      float4 sum = float4(0.0);
      float tint = 0.0;
      float tintSquare = 0.0;
      float2 tangent = float2(-outward.y, outward.x);
      for (int i = 0; i < 128; ++i) {
        if (node == 0) break;
        float divisions = exp2(float(level));
        float index = float(node) - divisions;
        float2 parameters = mix(float2(lowParameter), float2(highParameter), float2(index, index + 1.0) / divisions);
        float midpoint = (parameters.x + parameters.y) * 0.5;
        float2 interval = geometry.bandWidth * float2(profilePosition(parameters.x), profilePosition(parameters.y));
        if (index == 0.0) interval.x = low;
        if (index + 1.0 == divisions) interval.y = high;
        float middle = clamp(geometry.bandWidth * profilePosition(midpoint), interval.x, interval.y);
        bool split = interval.y - interval.x > span / 8.0;
        if (split && level < 12 && i + level + 3 < 128) {
          node *= 2;
          level += 1;
          continue;
        }
        float4 firstOptics = bevelOpticsWithProfile(outward, geometry.slope, geometry.bandWidth,
            interval.x, profileAtParameter(parameters.x));
        float4 optics = bevelOpticsWithProfile(outward, geometry.slope, geometry.bandWidth,
            middle, profileAtParameter(midpoint));
        float4 lastOptics = bevelOpticsWithProfile(outward, geometry.slope, geometry.bandWidth,
            interval.y, profileAtParameter(parameters.y));
        float3 first = reflectionFootprintPointWithOptics(p, outward, geometry.distance, interval.x, firstOptics);
        float3 center = reflectionFootprintPointWithOptics(p, outward, geometry.distance, middle, optics);
        float3 last = reflectionFootprintPointWithOptics(p, outward, geometry.distance, interval.y, lastOptics);
        float valid = first.z + center.z + last.z;
        if (interval.y - interval.x > span / 4096.0) {
          if (valid > 0.0 && valid < 3.0) split = true;
          if (valid == 0.0 && !split &&
              bevelCanReflectAt(outward, geometry.slope, geometry.bandWidth, interval.x, interval.y,
                  parameters.x, parameters.y)) split = true;
          if (valid == 3.0 &&
              (length(first.xy - center.xy) > 0.5 || length(center.xy - last.xy) > 0.5 ||
               length(first.xy + last.xy - 2.0 * center.xy) > 0.25)) split = true;
        }
        if (split && level < 12 && i + level + 3 < 128) {
          node *= 2;
          level += 1;
          continue;
        }
        float weight = projectedFootprintCdf(interval.y - geometry.distance, outward, size) -
            projectedFootprintCdf(interval.x - geometry.distance, outward, size);
        float2 tangentRange = footprintTangentRange(outward, middle - geometry.distance, size);
        float2 point = p - outward * (middle - geometry.distance);
        float3 lamps = sampleBevelLamps(optics.xyz, geometry.reflectance);
        float4 direct = composeBevel(base, lamps, float3(0.0), float3(0.0), 0.0, 0.0, highlightOpacity);
        float4 samples = float4(0.0);
        for (int sampleIndex = 0; sampleIndex < 2; ++sampleIndex) {
          float position = mix(tangentRange.x, tangentRange.y, (float(sampleIndex) + 0.5) * 0.5);
          BevelReflection reflection = sampleBevelReflection(point + tangent * position, outward, optics,
              geometry.reflectance, untagged);
          samples += composeBevel(base, lamps, reflection.color, reflectedRadiance(reflection),
              reflection.energy, reflection.tint, highlightOpacity) - direct;
          tint += reflection.tint * (weight * 0.5);
          tintSquare += reflection.tint * reflection.tint * (weight * 0.5);
        }
        sum += samples * (weight * 0.5);
        for (int parent = 0; parent < 13; ++parent) {
          if (node == 1) { node = 0; break; }
          if (node == (node / 2) * 2) { node += 1; break; }
          node /= 2;
          level -= 1;
        }
      }
      return FootprintIntegral(sum, tint, tintSquare, inside);
    }
    FootprintIntegral shadeChangedGeometry(float2 p, float2 outward, float4 base, bool untagged) {
      float4 total = float4(0.0);
      float tint = 0.0;
      float tintSquare = 0.0;
      float inside = 0.0;
      int columns = abs(outward.y) >= abs(outward.x) ? 5 : 3;
      int rows = abs(outward.y) >= abs(outward.x) ? 3 : 5;
      float2 patchSize = 1.0 / float2(float(columns), float(rows));
      for (int y = 0; y < 5; ++y) {
        if (y >= rows) break;
        for (int x = 0; x < 5; ++x) {
          if (x >= columns) break;
          float2 point = p + (float2(float(x), float(y)) + 0.5) * patchSize - 0.5;
          FootprintIntegral patch = shadeReflectionPatch(footprintGeometry(point), patchSize, base, untagged);
          total += patch.difference;
          tint += patch.tint;
          tintSquare += patch.tintSquare;
          inside += patch.coverage;
        }
      }
      return FootprintIntegral(total, tint, tintSquare, inside);
    }
    FootprintIntegral shadeReflectionFootprint(
      float2 p, float2 outward, float2 widthSlope, float bandWidth, float distance,
      float coveredStart, float coveredEnd, float4 base, bool untagged
    ) {
      int node = 1;
      int level = 0;
      float coveredLength = coveredEnd - coveredStart;
      float4 sum = float4(0.0);
      float tint = 0.0;
      float tintSquare = 0.0;
      float2 tangent = float2(-outward.y, outward.x);
      float2 centerRange = pixelTangentRange(outward, 0.0);
      FootprintGeometry geometryStart = footprintGeometry(p + tangent * centerRange.x);
      FootprintGeometry geometryEnd = footprintGeometry(p + tangent * centerRange.y);
      float2 nearPoint = p - outward * (coveredStart - distance);
      float2 farPoint = p - outward * (coveredEnd - distance);
      float2 nearNormal = nearestBoundaryForHighlight(nearPoint).yz;
      float2 farNormal = nearestBoundaryForHighlight(farPoint).yz;
      bool geometryChanges = dot(outward, geometryStart.outward) < 0.99 ||
          dot(outward, geometryEnd.outward) < 0.99 || dot(outward, nearNormal) < 0.99 ||
          dot(outward, farNormal) < 0.99;
      bool slopeChanges = length(geometryStart.slope - widthSlope) > 0.05 ||
          length(geometryEnd.slope - widthSlope) > 0.05;
      for (int corner = 0; corner < 4; ++corner) {
        float2 offset = float2(corner < 2 ? -0.5 : 0.5, (corner == 0 || corner == 2) ? -0.5 : 0.5);
        float2 normal = nearestBoundaryForHighlight(p + offset).yz;
        if (dot(outward, normal) < 0.99) geometryChanges = true;
      }
      if (geometryChanges || slopeChanges) return shadeChangedGeometry(p, outward, base, untagged);
      FootprintGeometry geometry0 = footprintGeometry(p + tangent * mix(centerRange.x, centerRange.y, 0.125));
      FootprintGeometry geometry1 = footprintGeometry(p + tangent * mix(centerRange.x, centerRange.y, 0.375));
      FootprintGeometry geometry2 = footprintGeometry(p + tangent * mix(centerRange.x, centerRange.y, 0.625));
      FootprintGeometry geometry3 = footprintGeometry(p + tangent * mix(centerRange.x, centerRange.y, 0.875));
      if (dot(outward, geometry0.outward) < 0.99 || dot(outward, geometry1.outward) < 0.99 ||
          dot(outward, geometry2.outward) < 0.99 || dot(outward, geometry3.outward) < 0.99) {
        return shadeChangedGeometry(p, outward, base, untagged);
      }
      if (length(geometry0.slope - widthSlope) > 0.05 || length(geometry1.slope - widthSlope) > 0.05 ||
          length(geometry2.slope - widthSlope) > 0.05 || length(geometry3.slope - widthSlope) > 0.05) {
        return shadeChangedGeometry(p, outward, base, untagged);
      }
      bool sharedGeometry = (outward.x == 0.0 || outward.y == 0.0) &&
          sameFootprintOptics(geometry0, geometry1) && sameFootprintOptics(geometry0, geometry2) &&
          sameFootprintOptics(geometry0, geometry3);
      float geometryMargin = 0.0000038146973 * max(geometryScale, max(abs(p.x), abs(p.y))) + 0.00001;
      if (sharedGeometry && geometry0.bandWidth > 0.0) {
        float4 centers = float4(
            geometry0.distance - dot(p - geometry0.point, geometry0.outward),
            geometry1.distance - dot(p - geometry1.point, geometry1.outward),
            geometry2.distance - dot(p - geometry2.point, geometry2.outward),
            geometry3.distance - dot(p - geometry3.point, geometry3.outward));
        float radius = 0.5 * (abs(geometry0.outward.x) + abs(geometry0.outward.y)) + geometryMargin;
        float low = max(0.0, min(min(centers.x, centers.y), min(centers.z, centers.w)) - radius);
        float high = min(geometry0.bandWidth, max(max(centers.x, centers.y), max(centers.z, centers.w)) + radius);
        if (low >= high || !bevelCanReflect(geometry0.outward, geometry0.slope, geometry0.bandWidth, low, high)) {
          return FootprintIntegral(float4(0.0), 0.0, 0.0, 1.0 - projectedPixelCdf(-distance, outward));
        }
      }
      if (!sharedGeometry && !footprintCanReflect(geometry0, p, geometryMargin) &&
          !footprintCanReflect(geometry1, p, geometryMargin) &&
          !footprintCanReflect(geometry2, p, geometryMargin) &&
          !footprintCanReflect(geometry3, p, geometryMargin)) {
        return FootprintIntegral(float4(0.0), 0.0, 0.0, 1.0 - projectedPixelCdf(-distance, outward));
      }
      float lowParameter = profileParameter(coveredStart / bandWidth);
      float highParameter = profileParameter(coveredEnd / bandWidth);
      for (int i = 0; i < 128; ++i) {
        if (node == 0) break;
        float divisions = exp2(float(level));
        float index = float(node) - divisions;
        float2 parameters = mix(float2(lowParameter), float2(highParameter), float2(index, index + 1.0) / divisions);
        float midpoint = (parameters.x + parameters.y) * 0.5;
        float2 interval = bandWidth * float2(profilePosition(parameters.x), profilePosition(parameters.y));
        if (index == 0.0) interval.x = coveredStart;
        if (index + 1.0 == divisions) interval.y = coveredEnd;
        float middle = clamp(bandWidth * profilePosition(midpoint), interval.x, interval.y);
        bool split = interval.y - interval.x > coveredLength / 8.0;
        if (split && level < 12 && i + level + 3 < 128) {
          node *= 2;
          level += 1;
          continue;
        }
        float4 firstOptics = bevelOpticsWithProfile(outward, widthSlope, bandWidth,
            interval.x, profileAtParameter(parameters.x));
        float4 centerOptics = bevelOpticsWithProfile(outward, widthSlope, bandWidth,
            middle, profileAtParameter(midpoint));
        float4 lastOptics = bevelOpticsWithProfile(outward, widthSlope, bandWidth,
            interval.y, profileAtParameter(parameters.y));
        float3 first = reflectionFootprintPointWithOptics(p, outward, distance, interval.x, firstOptics);
        float3 center = reflectionFootprintPointWithOptics(p, outward, distance, middle, centerOptics);
        float3 last = reflectionFootprintPointWithOptics(p, outward, distance, interval.y, lastOptics);
        float valid = first.z + center.z + last.z;
        if (interval.y - interval.x > coveredLength / 4096.0) {
          if (valid > 0.0 && valid < 3.0) split = true;
          if (valid == 0.0 && !split &&
              bevelCanReflectAt(outward, widthSlope, bandWidth, interval.x, interval.y,
                  parameters.x, parameters.y)) split = true;
          if (valid == 3.0 &&
              (length(first.xy - center.xy) > 0.25 || length(center.xy - last.xy) > 0.25 ||
               length(first.xy + last.xy - 2.0 * center.xy) > 0.125)) split = true;
        }
        if (split && level < 12 && i + level + 3 < 128) {
          node *= 2;
          level += 1;
          continue;
        }
        float weight = projectedPixelCdf(interval.y - distance, outward) -
            projectedPixelCdf(interval.x - distance, outward);
        float2 tangentRange = pixelTangentRange(outward, middle - distance);
        float2 point = p - outward * (middle - distance);
        float4 tangentSum = float4(0.0);
        for (int sampleIndex = 0; sampleIndex < 4; ++sampleIndex) {
          float position = mix(tangentRange.x, tangentRange.y, (float(sampleIndex) + 0.5) / 4.0);
          float2 samplePoint = point + tangent * position;
          FootprintGeometry local = geometry0;
          if (sampleIndex == 1) local = geometry1;
          if (sampleIndex == 2) local = geometry2;
          if (sampleIndex == 3) local = geometry3;
          float localDistance = local.distance - dot(samplePoint - local.point, local.outward);
          if (local.bandWidth > 0.0 && localDistance >= 0.0 && localDistance < local.bandWidth &&
              !excludedAt(local.outward)) {
            float4 optics = bevelOptics(local.outward, local.slope, local.bandWidth, localDistance);
            float3 lamps = sampleBevelLamps(optics.xyz, local.reflectance);
            BevelReflection reflection = sampleBevelReflection(samplePoint, local.outward, optics, local.reflectance, untagged);
            tangentSum += composeBevel(base, lamps, reflection.color, reflectedRadiance(reflection),
                reflection.energy, reflection.tint, highlightOpacity) -
                composeBevel(base, lamps, float3(0.0), float3(0.0), 0.0, 0.0, highlightOpacity);
            tint += reflection.tint * (weight / 4.0);
            tintSquare += reflection.tint * reflection.tint * (weight / 4.0);
          }
        }
        sum += tangentSum * (weight / 4.0);
        for (int parent = 0; parent < 13; ++parent) {
          if (node == 1) {
            node = 0;
            break;
          }
          if (node == (node / 2) * 2) {
            node += 1;
            break;
          }
          node /= 2;
          level -= 1;
        }
      }
      float interiorWeight = 1.0 - projectedPixelCdf(-distance, outward);
      return FootprintIntegral(sum, tint, tintSquare, interiorWeight);
    }
    """
        .trimIndent()

@Language("AGSL")
private const val ProjectedReflectionCallShader =
    """
    direct = shadeProjectedReflection(
      p, outward, widthSlope, bandWidth, distance, coveredStart, coveredEnd,
      reflectance, linearBase, direct, untagged, highlightOpacity
    );
    """
        .trimIndent()

@Language("AGSL")
private const val FullReflectionCompositionShader =
    """
    FootprintIntegral reflected = shadeReflectionFootprint(p, outward, widthSlope, bandWidth, distance,
        coveredStart, coveredEnd, linearBase, untagged);
    float4 result = direct + reflected.difference / max(reflected.coverage, 0.000001);
    float baseLevel = luminance(linearBase.rgb / max(linearBase.a, 0.000001));
    float premultipliedLevel = luminance(result.rgb);
    float limit = max(luminance(linearBase.rgb), 0.0) + maximumLuminanceGain * highlightOpacity;
    if (premultipliedLevel > limit + 0.000001) {
      float3 chroma = result.rgb - premultipliedLevel;
      float peak = max(maxChannel(result.rgb), max(1.0, maxChannel(linearBase.rgb / max(linearBase.a, 0.000001))) * result.a);
      float scale = clamp(min(gamutScale(chroma.r, limit, peak),
          min(gamutScale(chroma.g, limit, peak), gamutScale(chroma.b, limit, peak))), 0.0, 1.0);
      result.rgb = float3(limit) + chroma * scale;
    }
    float meanTint = reflected.tint / max(reflected.coverage, 0.000001);
    float pale = smoothstep(0.65, 0.9, baseLevel);
    if (pale > 0.0 && meanTint > 0.0 && result.a > 0.0) {
      float meanSquare = reflected.tintSquare / max(reflected.coverage, 0.000001);
      // Preserve sparse reflection hue on pale surfaces without changing luminance.
      float tintGain = mix(1.0, min(meanSquare / (meanTint * meanTint), 6.0), pale);
      float3 lampColor = direct.rgb / max(direct.a, 0.000001);
      float3 color = result.rgb / result.a;
      float level = luminance(color);
      float3 lampChroma = lampColor - luminance(lampColor);
      float3 chroma = lampChroma + (color - level - lampChroma) * tintGain;
      float peak = max(maxChannel(color), max(1.0, maxChannel(linearBase.rgb / max(linearBase.a, 0.000001))));
      float scale = clamp(min(gamutScale(chroma.r, level, peak),
          min(gamutScale(chroma.g, level, peak), gamutScale(chroma.b, level, peak))), 0.0, 1.0);
      result.rgb = (float3(level) + chroma * scale) * result.a;
    }
    direct = result;
    """
        .trimIndent()

@Language("AGSL")
private fun projectedReflectionFootprintShader(
    projectedSamples: Int,
    hasContourColorSpread: Boolean,
): String =
    """
struct ProjectedProjection {
  float depth;
  float normalZ;
  float2 numerator;
  float denominator;
};
ProjectedProjection projectBevel(float2 outward, float2 widthSlope, float width, float t) {
  float depth = width * profilePosition(t);
  float4 optics = bevelOpticsWithProfile(outward, widthSlope, width, depth, profileAtParameter(t));
  float3 ray = reflect(float3(0.0, 0.0, -1.0), optics.xyz);
  return ProjectedProjection(depth, optics.z, optics.w * ray.xy, -ray.z);
}
bool clipProjectedRange(float atStart, float atEnd, inout float2 range) {
  if (atStart < 0.0 && atEnd < 0.0) return false;
  if (atStart < 0.0) range.x = max(range.x, atStart / (atStart - atEnd));
  if (atEnd < 0.0) range.y = min(range.y, atStart / (atStart - atEnd));
  return range.x < range.y;
}
// Convert distance along the projected segment back to the fraction of the bevel it covers.
float projectedDepthFraction(float s, float w0, float w1) {
  return (s * w0) / mix(w1, w0, s);
}
struct ProjectedReflection {
  float3 radiance;
  float3 tintColor;
  float hueWeight;
};
float4 sampleProjectedSource(float2 hit, float2 outward, bool mayHitShape, bool untagged) {
  float2 source = hit + reflectionOrigin;
  if (source.x < reflectionBounds.x || source.y < reflectionBounds.y ||
      source.x >= reflectionBounds.z || source.y >= reflectionBounds.w) return float4(0.0);
  if (mayHitShape && hit.x >= edgeBounds.x && hit.y >= edgeBounds.y &&
      hit.x <= edgeBounds.z && hit.y <= edgeBounds.w && containsPoint(hit)) return float4(0.0);
  return environmentLinear(source, untagged);
}
float2 projectedHalfMoment(float lo, float hi, float center, float lower, float span,
    float uLow, float uHigh, float tentSlope) {
  if (hi <= lo) return float2(0.0);
  float length = hi - lo;
  float midpoint = (lo + hi) * 0.5;
  float u = mix(uLow, uHigh, (midpoint - lower) / span);
  float v = (uHigh - uLow) / span;
  float tent = 1.0 + tentSlope * (midpoint - center);
  float a0 = u * u * tent;
  float a1 = 2.0 * u * v * tent + u * u * tentSlope;
  float a2 = v * v * tent + 2.0 * u * v * tentSlope;
  float a3 = v * v * tentSlope;
  float length2 = length * length;
  float weight = max(0.0, length * (a0 + a2 * length2 / 12.0));
  float moment = (midpoint - center) * weight + a1 * length * length2 / 12.0 +
      a3 * length * length2 * length2 / 80.0;
  return float2(weight, moment);
}
float2 projectedCellMoment(float center, float lower, float upper, float uLow, float uHigh) {
  float span = max(upper - lower, 0.000001);
  return projectedHalfMoment(max(lower, center - 1.0), min(upper, center), center, lower, span,
      uLow, uHigh, 1.0) +
      projectedHalfMoment(max(lower, center), min(upper, center + 1.0), center, lower, span,
          uLow, uHigh, -1.0);
}
void accumulateProjectedReflection(
    float4 texel, float travel, float fresnel, float reflectance, float coverage,
    inout ProjectedReflection sum) {
  float tail = 1.0 - smoothstep(reflectionDistance * 0.75, reflectionDistance, travel);
  float mass = coverage * reflectance * tail;
  float3 color = max(texel.rgb, float3(0.0));
  sum.radiance += color * (mass * environmentGain * fresnel);
  sum.tintColor += color * mass;
  sum.hueWeight += mass;
}
void integrateProjectedSegment(
    ProjectedProjection a, ProjectedProjection b, float2 edge, float2 outward, float centerDepth,
    float reflectance, float inside, bool untagged, inout ProjectedReflection sum) {
  if (b.depth <= a.depth) return;
  float2 valid = float2(0.0, 1.0);
  // Clip in homogeneous coordinates before division, including intervals with a grazing ray.
  if (!clipProjectedRange(a.denominator - 0.000001, b.denominator - 0.000001, valid) ||
      !clipProjectedRange(reflectionDistance * a.denominator - length(a.numerator),
          reflectionDistance * b.denominator - length(b.numerator), valid)) return;
  float2 depth = mix(float2(a.depth), float2(b.depth), valid);
  float2 w = mix(float2(a.denominator), float2(b.denominator), valid);
  float2 pointA = edge - outward * depth.x;
  float2 pointB = edge - outward * depth.y;
  float2 hitA = pointA + mix(a.numerator, b.numerator, valid.x) / w.x;
  float2 hitB = pointB + mix(a.numerator, b.numerator, valid.y) / w.y;
  float2 range = float2(0.0, 1.0);
  float2 tangent = float2(-outward.y, outward.x);
  float2 sideReach = float2(1.414214) + abs(tangent) * 0.25;
  float2 sampleMin = min(hitA, hitB) - sideReach;
  float2 sampleMax = max(hitA, hitB) + sideReach;
  bool mayHitShape = sampleMax.x >= edgeBounds.x && sampleMax.y >= edgeBounds.y &&
      sampleMin.x <= edgeBounds.z && sampleMin.y <= edgeBounds.w;
  float2 sourceA = hitA + reflectionOrigin;
  float2 sourceB = hitB + reflectionOrigin;
  float2 lower = reflectionBounds.xy - sideReach;
  float2 upper = reflectionBounds.zw + sideReach;
  if (!clipProjectedRange(sourceA.x - lower.x, sourceB.x - lower.x, range) ||
      !clipProjectedRange(upper.x - sourceA.x, upper.x - sourceB.x, range) ||
      !clipProjectedRange(sourceA.y - lower.y, sourceB.y - lower.y, range) ||
      !clipProjectedRange(upper.y - sourceA.y, upper.y - sourceB.y, range)) return;
  float2 startHit = mix(hitA, hitB, range.x);
  float2 endHit = mix(hitA, hitB, range.y);
  float2 delta = endHit - startHit;
  bool horizontal = abs(delta.x) >= abs(delta.y);
  float axisA = horizontal ? startHit.x : startHit.y;
  float axisB = horizontal ? endHit.x : endHit.y;
  float axisOrigin = horizontal ? reflectionOrigin.x : reflectionOrigin.y;
  float lowerAxis = min(axisA, axisB);
  float upperAxis = max(axisA, axisB);
  float axisLength = upperAxis - lowerAxis;
  float before = projectedDepthFraction(range.x, w.x, w.y);
  float after = projectedDepthFraction(range.y, w.x, w.y);
  float budget = (projectedPixelCdf(mix(depth.x, depth.y, after) - centerDepth, outward) -
      projectedPixelCdf(mix(depth.x, depth.y, before) - centerDepth, outward)) / inside;
  if (budget <= 0.0) return;
  float r0 = dot(startHit - edge, outward);
  float r1 = dot(endHit - edge, outward);
  float u0 = 1.0 - r0 / reflectionDistance;
  float u1 = 1.0 - r1 / reflectionDistance;
  float uLow = axisA <= axisB ? u0 : u1;
  float uHigh = axisA <= axisB ? u1 : u0;
  float norm = axisLength * (uLow * uLow + uLow * uHigh + uHigh * uHigh) / 3.0;
  float grazing = 1.0 - clamp(mix(a.normalZ, b.normalZ, (valid.x + valid.y) * 0.5), 0.0, 1.0);
  float fresnel = 0.04 + 0.96 * pow(grazing, 5.0);
  float2 surfaceMiddle = mix(pointA, pointB, (before + after) * 0.5);
  if (axisLength < 0.001) {
    float4 texel = 0.5 * (sampleProjectedSource(startHit - tangent * 0.25, outward, mayHitShape, untagged) +
        sampleProjectedSource(startHit + tangent * 0.25, outward, mayHitShape, untagged));
    accumulateProjectedReflection(texel, length(startHit - surfaceMiddle), fresnel, reflectance,
        budget, sum);
    return;
  }
  float firstCell = floor(lowerAxis + axisOrigin - 0.5);
  for (int i = 0; i < $projectedSamples; ++i) {
    float center = firstCell + float(i) + 0.5 - axisOrigin;
    if (center >= upperAxis + 1.0) break;
    float2 cellMoment = projectedCellMoment(center, lowerAxis, upperAxis, uLow, uHigh);
    float cellWeight = cellMoment.x;
    if (cellWeight <= 0.0) continue;
    float coverage = budget * cellWeight / max(norm, 0.000001);
    float sampleFraction = (center - axisA) / (axisB - axisA);
    float2 hit = mix(startHit, endHit, sampleFraction);
    float meanAxis = center + cellMoment.y / cellWeight;
    float meanFraction = (meanAxis - axisA) / (axisB - axisA);
    float2 weightHit = mix(startHit, endHit, clamp(meanFraction, 0.0, 1.0));
    float travel = length(weightHit - surfaceMiddle);
    float4 texel = 0.5 * (sampleProjectedSource(hit - tangent * 0.25, outward, mayHitShape, untagged) +
        sampleProjectedSource(hit + tangent * 0.25, outward, mayHitShape, untagged));
    accumulateProjectedReflection(texel, travel, fresnel, reflectance, coverage, sum);
  }
}
float4 shadeProjectedReflection(float2 p, float2 outward, float2 widthSlope, float width, float distance,
    float low, float high, float reflectance, float4 base, float4 direct, bool untagged, float opacity) {
  if (reflectionDistance <= 0.0) return direct;
  float inside = max(1.0 - projectedPixelCdf(-distance, outward), 0.000001);
  float begin = profileParameter(low / width);
  float end = profileParameter(high / width);
  if (!bevelCanReflectAt(outward, widthSlope, width, low, high, begin, end)) return direct;
  ProjectedProjection first = projectBevel(outward, widthSlope, width, begin);
  ProjectedProjection last = projectBevel(outward, widthSlope, width, end);
  first.depth = low;
  last.depth = high;
  float2 edge = p + outward * distance;
  float2 a = first.numerator / max(first.denominator, 0.000001);
  float2 b = last.numerator / max(last.denominator, 0.000001);
  float peak = maximumSlopeParameter(begin, end);
  float turn = min(peak - begin, end - peak) / max(end - begin, 0.000001);
  float pixelSpan = abs(outward.x) + abs(outward.y);
  float2 hitSpan = outward * (high - low) + a - b;
  float exterior = min(dot(a, outward) - low, dot(b, outward) - high);
  float resolved = smoothstep(0.8, 1.0, (high - low) / pixelSpan) *
      smoothstep(0.0, 0.05, min(first.denominator, last.denominator)) *
      smoothstep(0.0, 1.0, reflectionDistance - max(length(a), length(b))) *
      smoothstep(0.0, 1.0, exterior) *
      (1.0 - smoothstep(1.0, 2.0, length(hitSpan))) *
      (1.0 - smoothstep(0.0, 0.15, turn));
  if (resolved >= 1.0) {
    // Resolved footprints use the original 3D ray at the pixel center.
    ${if (hasContourColorSpread) """
    return finishContourColorSpread(p, outward,
        bevelOptics(outward, widthSlope, width, distance), distance / width, reflectance,
        base, direct, luminance(direct.rgb),
        1.0, 0.0, 0.0, untagged, opacity);
""" else """
    return shadeBevel(p, outward, widthSlope, width, distance, reflectance, base, untagged);
"""}
  }
  ProjectedReflection reflection = ProjectedReflection(float3(0.0), float3(0.0), 0.0);
  bool turns = peak > begin && peak < end;
  // Split at an interior turning point so that a narrow reflected interval cannot be skipped.
  float3 cuts = turns ? float3((begin + peak) * 0.5, peak, (peak + end) * 0.5) :
      float3((begin + end) * 0.5);
  int pieces = turns ? 4 : 2;
  ProjectedProjection left = first;
  for (int i = 0; i < 4; ++i) {
    ProjectedProjection right = last;
    if (i + 1 < pieces) {
      float cut = i == 0 ? cuts.x : (i == 1 ? cuts.y : cuts.z);
      right = projectBevel(outward, widthSlope, width, cut);
    }
    integrateProjectedSegment(left, right, edge, outward, distance, reflectance, inside, untagged, reflection);
    if (i + 1 == pieces) break;
    left = right;
  }
  float4 result = direct;
  float energy = luminance(reflection.radiance);
  if (reflection.hueWeight > 0.0 || energy > 0.0) {
    float3 lamps = sampleBevelLamps(bevelOptics(outward, widthSlope, width, (low + high) * 0.5).xyz,
        reflectance);
    float3 average = reflection.tintColor / max(reflection.hueWeight, 0.000001);
    float3 color = average / max(luminance(average), 0.000001);
    // Tint strength falls with the covered pixel area even when the sampled hue stays constant.
    float tint = reflectionTint * sqrt(clamp(maxChannel(reflection.tintColor), 0.0, 1.0));
    float4 lampOnly = composeBevel(base, lamps, float3(0.0), float3(0.0), 0.0, 0.0, opacity);
    result = max(float4(0.0), direct + composeBevel(base, lamps, color,
        reflection.radiance, energy, tint, opacity) - lampOnly);
    float level = luminance(result.rgb);
    float limit = max(luminance(base.rgb), 0.0) + maximumLuminanceGain * opacity;
    if (level > limit + 0.000001) {
      float3 chroma = result.rgb - level;
      float peak = max(maxChannel(result.rgb), max(1.0, maxChannel(base.rgb /
          max(base.a, 0.000001))) * result.a);
      float scale = clamp(min(gamutScale(chroma.r, limit, peak),
          min(gamutScale(chroma.g, limit, peak), gamutScale(chroma.b, limit, peak))), 0.0, 1.0);
      result.rgb = float3(limit) + chroma * scale;
    }
  }
  ${if (hasContourColorSpread) """
  float middle = mix((low + high) * 0.5, distance, resolved);
  return finishContourColorSpread(p - outward * (middle - distance), outward,
      bevelOptics(outward, widthSlope, width, middle), middle / width, reflectance,
      base, result, luminance(direct.rgb), resolved,
      reflection.hueWeight, 0.0, untagged, opacity);
""" else """
  if (resolved > 0.0) {
    result = mix(result, shadeBevel(p, outward, widthSlope, width, distance, reflectance, base, untagged),
        resolved);
  }
  return result;
"""}
}
"""

@Language("AGSL")
private const val PlaneEnvironmentContributionShader =
    """
    float3 view = float3(0.0, 0.0, -1.0);
    float3 reflected = reflect(view, normal);
    if (surfaceHeight > 0.000001 && reflected.z < -0.000001) {
      float planeDistance = -surfaceHeight / reflected.z;
      float2 offset = reflected.xy * planeDistance;
      float travel = length(offset);
      if (travel < reflectionDistance) {
        float2 hit = p + offset;
        bool outsideBounds =
          hit.x < edgeBounds.x || hit.y < edgeBounds.y ||
          hit.x > edgeBounds.z || hit.y > edgeBounds.w;
        if (outsideBounds || !containsPoint(hit)) {
          float2 source = hit + reflectionOrigin;
          float4 environmentSample = float4(0.0);
          if (source.x >= reflectionBounds.x && source.y >= reflectionBounds.y &&
              source.x < reflectionBounds.z && source.y < reflectionBounds.w) {
            environmentSample = environmentLinear(source, untagged);
          }
          float environmentAlpha = max(0.0, float(environmentSample.a));
          if (environmentAlpha > 0.0) {
            float3 environmentColor = environmentSample.rgb;
            float fresnel = 0.04 + 0.96 * pow(1.0 - clamp(normal.z, 0.0, 1.0), 5.0);
            float tail =
              1.0 - smoothstep(reflectionDistance * 0.75, reflectionDistance, travel);
            float3 average = environmentColor * (reflectance * tail);
            float sourceLuminance = luminance(average);
            reflection = average / max(sourceLuminance, 0.000001);
            reflectedEnergy = sourceLuminance * environmentGain * fresnel;
            tintWeight = reflectionTint * sqrt(clamp(maxChannel(average), 0.0, 1.0));
          }
        }
      }
    }
    """
        .trimIndent()

@Language("AGSL")
private const val ParallelLightBandContributionShader =
    """
    float2 source = p + reflectionOrigin;
    if (source.x < reflectionBounds.x || source.y < reflectionBounds.y ||
        source.x >= reflectionBounds.z || source.y >= reflectionBounds.w) {
      return BevelReflection(float3(0.0), 0.0, 0.0);
    }
    float4 band = float4(destination.eval(source));
    if (band.a > 0.0 && reflectionDistance > 0.0) {
      float3 linearBand = max(decodeHighlightColor(band.rgb / band.a, untagged), float3(0.0)) * band.a;
      float amount = directionalLampResponse(normal, outward, reflectance);
      float3 average = linearBand * amount;
      float sourceLuminance = luminance(average);
      reflection = average / max(sourceLuminance, 0.000001);
      reflectedEnergy = sourceLuminance * environmentGain;
      tintWeight = reflectionTint * sqrt(clamp(maxChannel(average), 0.0, 1.0));
    }
    """
        .trimIndent()

@Language("AGSL")
private const val ReflectionInputUniformsShader =
    """
    uniform shader destination;
    uniform float2 reflectionOrigin;
    uniform float4 reflectionBounds;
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
    float4 composeBevel(
      float4 base, float3 lamps, float3 reflected, float3 reflectionLight,
      float energy, float tint, float opacity
    ) {
      float lampLevel = luminance(lamps);
      float added = lampLevel + energy;
      if (added <= 0.0 && tint <= 0.0) return base;
      float alpha = base.a;
      float3 original = base.rgb / max(alpha, 0.000001);
      float level = max(luminance(original), 0.0);
      float basePeak = max(1.0, maxChannel(original));
      // Reserve more of the SDR gamut for chroma on pale materials, where headroom is tight.
      float lampFraction = mix(0.8, 0.32, smoothstep(0.65, 0.9, level));
      float lampHeadroom = lampFraction * (basePeak - level) + max(lampLevel - 1.0, 0.0);
      float lampLift = softLimitGain(lampLevel * 0.65, min(maximumLuminanceGain, max(lampHeadroom, 0.0)));
      float lampScale = lampLift / max(lampLevel, 0.000001);
      float lampTarget = level + lampLift;
      float reflectedLevel = luminance(reflected);
      // Match dim reflected color to the already-lit bevel without adding its brightness.
      float tintScale = clamp(lampTarget / max(reflectedLevel, 0.000001), 1.0, 8.0);
      float3 reflectedChroma = (reflected - reflectedLevel) * tintScale;
      float3 chroma = mix(original - level, reflectedChroma, tint);
      chroma += (lamps - lampLevel) * lampScale;
      float peak = max(basePeak, level + max(added - 1.0, 0.0));
      float headroom = max(peak - lampTarget, 0.0);
      // Spend part of the remaining headroom on the positive channels of the reflected hue.
      float chromaReserve = alpha * clamp(maxChannel(chroma), 0.0, headroom * 0.85);
      float reflectionBudget = min(maximumLuminanceGain - lampLift, headroom - chromaReserve);
      float reflectedLift = softLimitGain(energy, max(reflectionBudget, 0.0));
      float target = lampTarget + reflectedLift;
      float scale = clamp(min(gamutScale(chroma.r, target, peak),
          min(gamutScale(chroma.g, target, peak), gamutScale(chroma.b, target, peak))), 0.0, 1.0);
      float3 color = float3(target) + chroma * scale;
      // A translucent surface also carries the light over its uncovered portion.
      float3 emission = lamps * lampScale + reflectionLight * (reflectedLift / max(energy, 0.000001));
      float glowAlpha = clamp(maxChannel(emission), 0.0, 1.0);
      float4 result = float4(color * alpha + emission * (1.0 - alpha), alpha + glowAlpha * (1.0 - alpha));
      return mix(base, result, opacity);
    }
    """
        .trimIndent()

@Language("AGSL")
private const val ContourColorSpreadShader =
    """
    uniform float contourColorSpread;
    float3 contourPlaneHit(float2 p, float4 optics) {
      float3 ray = reflect(float3(0.0, 0.0, -1.0), optics.xyz);
      if (optics.w <= 0.000001 || ray.z >= -0.000001) return float3(p, -1.0);
      float2 offset = optics.w * ray.xy / -ray.z;
      float travel = length(offset);
      return float3(p + offset, travel < reflectionDistance ? travel : -1.0);
    }
    float4 contourSource(float2 hit, bool untagged) {
      float2 source = hit + reflectionOrigin;
      if (source.x < reflectionBounds.x || source.y < reflectionBounds.y ||
          source.x >= reflectionBounds.z || source.y >= reflectionBounds.w) return float4(0.0);
      if (hit.x >= edgeBounds.x && hit.x <= edgeBounds.z &&
          hit.y >= edgeBounds.y && hit.y <= edgeBounds.w && containsPoint(hit)) return float4(0.0);
      return environmentLinear(source, untagged);
    }
    float3 contourColor(float4 sampleColor, float3 fallback) {
      return sampleColor.a > 0.000001 ? sampleColor.rgb / sampleColor.a : fallback;
    }
    float4 finishContourColorSpread(float2 p, float2 outward, float4 optics, float depth, float reflectance,
        float4 base, float4 result, float lampLevel, float resolved, float integratedWeight,
        float coverage, bool untagged, float opacity) {
      float3 hit = contourPlaneHit(p, optics);
      if (hit.z < 0.0) {
        return resolved > 0.0
            ? mix(result, composeBevel(base, sampleBevelLamps(optics.xyz, reflectance), float3(0.0),
                float3(0.0), 0.0, 0.0, opacity), resolved)
            : result;
      }
      float4 center = contourSource(hit.xy, untagged);
      float fresnel = 0.04 + 0.96 * pow(1.0 - clamp(optics.z, 0.0, 1.0), 5.0);
      float tail = 1.0 - smoothstep(reflectionDistance * 0.75, reflectionDistance, hit.z);
      float weight = reflectance * tail;
      if (resolved > 0.0) {
        float3 average = center.rgb * weight;
        float energy = luminance(average);
        float tint = reflectionTint * sqrt(clamp(maxChannel(average), 0.0, 1.0));
        float4 sharp = composeBevel(base, sampleBevelLamps(optics.xyz, reflectance),
            average / max(energy, 0.000001), average * (environmentGain * fresnel),
            energy * environmentGain * fresnel, tint, opacity);
        result = mix(result, sharp, resolved);
      }
      if (result.a <= 0.000001) return result;
      float2 reach = float2(-outward.y, outward.x) * contourColorSpread;
      float3 core = contourColor(center, float3(0.0));
      float3 farLeft = contourColor(contourSource(hit.xy - 2.0 * reach, untagged), core);
      float3 farRight = contourColor(contourSource(hit.xy + 2.0 * reach, untagged), core);
      // The median rejects one endpoint on a neighboring object without needing a reference image.
      float leftLevel = luminance(farLeft);
      float rightLevel = luminance(farRight);
      float coreLevel = luminance(core);
      float3 reference = core;
      if (coreLevel < min(leftLevel, rightLevel)) reference = leftLevel <= rightLevel ? farLeft : farRight;
      if (coreLevel > max(leftLevel, rightLevel)) reference = leftLevel >= rightLevel ? farLeft : farRight;
      float3 contrast = (core - reference) * center.a;
      float3 upper = max(contrast, 0.0);
      float3 lower = min(contrast, 0.0);
      for (int i = 1; i <= 2; ++i) {
        float t = float(i) / 3.0;
        float falloff = (1.0 - t * t) * (1.0 - t * t);
        float4 left = contourSource(hit.xy - reach * t, untagged);
        float4 right = contourSource(hit.xy + reach * t, untagged);
        float3 a = (left.rgb - reference * left.a) * falloff;
        float3 b = (right.rgb - reference * right.a) * falloff;
        upper = max(upper, max(a, b));
        lower = min(lower, min(a, b));
      }
      float3 shoulder = upper + lower - contrast;
      if (maxChannel(abs(shoulder)) <= 0.000001) return result;
      float shoulderLevel = luminance(shoulder);
      float referenceLevel = max(luminance(reference), 0.25);
      float lightScale = softLimitGain(referenceLevel * environmentGain * fresnel,
          maximumLuminanceGain) / referenceLevel;
      float3 chroma = shoulder - shoulderLevel;
      float3 spread = float3(shoulderLevel * lightScale) + chroma * (0.15 * reflectionTint);
      // The projected footprint already includes coverage and the travel falloff.
      float influence = integratedWeight + coverage * weight;
      // Keep the outermost silhouette from carrying a full-strength color shoulder.
      float strength = mix(influence, weight, resolved) * smoothstep(0.12, 0.45, depth) *
          opacity * base.a;
      float3 delta = spread * strength;
      float darkening = -luminance(delta);
      if (darkening > 0.000001) {
        // A dark reflection can replace existing reflected light while retaining the lamp-only floor.
        float available = max(luminance(result.rgb) - lampLevel, 0.0);
        delta *= min(1.0, available / darkening);
      }
      float3 color = max(result.rgb + delta, float3(0.0));
      float limit = max(luminance(base.rgb), 0.0) + maximumLuminanceGain * opacity;
      float level = luminance(color);
      if (level > limit + 0.000001) {
        float3 chroma = color - level;
        float peak = max(maxChannel(color), result.a);
        float scale = clamp(min(gamutScale(chroma.r, limit, peak),
            min(gamutScale(chroma.g, limit, peak), gamutScale(chroma.b, limit, peak))), 0.0, 1.0);
        color = float3(limit) + chroma * scale;
      }
      return float4(color, result.a);
    }
    """
        .trimIndent()
