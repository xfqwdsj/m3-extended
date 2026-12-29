package top.ltfan.m3x.backdrop.effects

import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.BuiltinRuntimeShader
import top.ltfan.m3x.backdrop.highlight.GlassColorSpaceShader
import top.ltfan.m3x.backdrop.internal.AnalyticBoundaryShaderFunctions
import top.ltfan.m3x.backdrop.internal.SegmentStorage
import top.ltfan.m3x.backdrop.internal.genericBoundaryShaderFunctions

internal const val PresetSegmentCapacity = 128
internal const val PresetSegmentGroup = 8

/** Fixed programs retain immutable effects. Every consumer creates its own uniform builder. */
internal object GlassPrograms {
    val downsample = BuiltinRuntimeShader(Mip13TapDownsampleShader)
    val analytic by lazy { preset(true) }
    val path by lazy { preset(analytic = false, dual = true) }
    val singlePath by lazy { preset(false) }
    val replayPath by lazy { preset(false, dual = true, separateMatte = true) }
    val replaySinglePath by lazy { preset(false, separateMatte = true) }
    val opticalBake by lazy { BuiltinRuntimeShader(OpticalBakeShader) }
    val cachedField by lazy { BuiltinRuntimeShader(CachedPathFieldShader) }
    val mergeFields by lazy { BuiltinRuntimeShader(MergePathFieldsShader) }
    val shadowField by lazy { BuiltinRuntimeShader(MipShadowFieldShader) }
    val continuousField by lazy { BuiltinRuntimeShader(ContinuousPathFieldShader) }
    val pathField by lazy { field(false) }
    val pagedField by lazy { field(true) }
    val pageSearch by lazy { BuiltinRuntimeShader(PageSearchShader) }

    private fun field(paged: Boolean) =
        BuiltinRuntimeShader(
            mipPathFieldShader(
                genericBoundaryShaderFunctions(
                    PresetSegmentCapacity,
                    PresetSegmentCapacity,
                    PresetSegmentGroup,
                    storage = if (paged) SegmentStorage.Paged else SegmentStorage.Texture,
                ),
                paged,
            ),
        )

    private val analyticFinish =
        GlassFinishVariant(
            exclusions = 1,
            diffuse = true,
            lights = 4,
            shadow = true,
            matte = false,
        )
    private val pathFinish = analyticFinish.copy(matte = true)

    fun finish(analytic: Boolean) = if (analytic) analyticFinish else pathFinish

    private fun preset(analytic: Boolean, dual: Boolean = false, separateMatte: Boolean = false) =
        BuiltinRuntimeShader(
            mipOpticsShader(
                analytic = analytic,
                levelCapacity = 8,
                clampOnly = true,
                chromaticAberration = false,
                hasSamplingEffects = true,
                edge = false,
                finish = finish(analytic),
                dual = dual,
                separateMatte = separateMatte,
            ),
        )
}

@Language("AGSL")
internal fun mipOpticsShader(
    analytic: Boolean,
    levelCapacity: Int,
    clampOnly: Boolean,
    chromaticAberration: Boolean,
    hasSamplingEffects: Boolean,
    edge: Boolean,
    finish: GlassFinishVariant?,
    dual: Boolean = false,
    separateMatte: Boolean = false,
): String {
    val useMatte = finish?.matte == true
    val glassEdges = finish?.diffuse == true && finish.exclusions != null
    val boundaryShaderFunctions =
        when {
            analytic -> AnalyticBoundaryShaderFunctions
            dual -> DualPathFieldInputShader
            else -> PathFieldInputShader
        }
    val nearestFieldShader =
        when {
            analytic -> MipAnalyticFieldShader
            useMatte -> MipMatteFieldShader
            else -> MipPathFieldShader
        }
    val shadowShader =
        when {
            finish?.shadow != true -> "float4(0.0)"
            finish.matte ->
                "float4(glassShadowColor.rgb, 1.0) * (float(glassShadowColor.a) * glassShadow.w * matte.r)"
            else -> "shadowAt(p, coverage)"
        }
    // A matte covers the complete shadow tile. Reject its exterior before scanning segments.
    val rejectionShader =
        when {
            !glassEdges -> "if (clipAlpha <= 0.0) return shadow;"
            useMatte -> MipOutsideShader
            else -> ""
        }
    val matteShader = if (separateMatte) "coverageMask" else "content"
    val completeMaskShader =
        """
  ${if (useMatte) mipMatteShader(matteShader) else "float clipAlpha = coverage;"}
  float4 shadow = $shadowShader;
  $rejectionShader
"""
    return """
uniform shader content;
${if (separateMatte) "uniform shader coverageMask;" else ""}
$boundaryShaderFunctions
$GlassColorSpaceShader
${mipAtlasSamplingShader(levelCapacity, clampOnly)}
uniform float2 sourceOrigin;
${if (useMatte) "uniform float3 interiorTile;" else ""}
uniform float4 outputRegion;
uniform float pointScale;
uniform float2 lensCenter;
uniform float depthEffect;
uniform float mainRadius;
uniform float3 mainBlurParameters;
uniform float4 lensParameters;
${if (hasSamplingEffects) MipSamplingUniformsShader else ""}
uniform float4 faceParameters;
layout(color) uniform half4 faceFill;
${if (edge) MipEdgeUniformsShader else ""}

float displacement(float signedDistance, float inverseHeight, float amount) {
  if (inverseHeight <= 0.0) return 0.0;
  float u = clamp(-signedDistance * inverseHeight, 0.0, 1.0);
  return amount * (1.0 - clamp(sqrt(u * (2.0 - u)), 0.0, 1.0));
}
float reciprocal(float value) { return value > 0.0 ? 1.0 / value : 0.0; }
float4 clean(float4 color) {
  return float4(
    abs(color.r) < .000001 ? 0.0 : color.r,
    abs(color.g) < .000001 ? 0.0 : color.g,
    abs(color.b) < .000001 ? 0.0 : color.b,
    color.a
  );
}
${if (chromaticAberration) MipChromaticAberrationShader else ""}
$LensDirectionShader
struct MaterialState {
  float2 coordinate;
  float2 normal;
  float2 lensDirection;
  float signedDistance;
  float fieldDistance;
  float4 color;
  float4 sampleColor;
};
float4 stateColor(MaterialState state) { return state.color; }
float4 straightSample(float2 coordinate, float lod) {
  float4 color = clean(atlasSample(coordinate, lod));
  return float4(color.rgb / max(color.a, .000001), 1.0);
}
$GlassFaceShader
${finish?.let(::glassFinishShader).orEmpty()}
float blurOpacity(float signedDistance) {
  float d = signedDistance / max(pointScale, .00001);
  if (d < -1.0) {
    float t = clamp((d - mainBlurParameters.x) / max(-1.0 - mainBlurParameters.x, .00001), 0.0, 1.0);
    return mix(mainBlurParameters.y, mainBlurParameters.z, t);
  }
  return d < 0.0 ? mix(mainBlurParameters.z, .5, d + 1.0) : 1.0;
}
${if (hasSamplingEffects) MipSamplingShader else ""}
${if (hasSamplingEffects && edge) MipEdgeShader else ""}
MaterialState applyFace(MaterialState state) {
  state.color = faceColorOf(state.color, faceParameters, faceFill);
  return state;
}
float4 main(float2 coord) {
  float2 p = coord - origin;
${if (useMatte) MipInteriorShader else ""}
  if (p.x < outputRegion.x || p.y < outputRegion.y ||
      p.x >= outputRegion.z || p.y >= outputRegion.w) return float4(0.0);
  float2 sourceCoord = p + sourceOrigin;
${if (useMatte) completeMaskShader else ""}
$nearestFieldShader
  float2 normal = sampledField.yz;
  float2 lensDirection = lensDirectionOf(p - lensCenter, lensCenter, normal, depthEffect);
  float coverage = clamp(.5 - signedDistance, 0.0, 1.0);
  ${if (useMatte) MipFieldCoverageShader else completeMaskShader}
${if (glassEdges) MipExteriorShader else ""}
  float2 innerCoord = sourceCoord;
  float baseLod;
  if (${if (useMatte) "interior" else "false"}) {
    baseLod = materialLod(mainRadius * mainBlurParameters.y);
  } else {
    float inner = displacement(signedDistance, lensParameters.x, lensParameters.y);
    innerCoord += lensDirection * inner;
    baseLod = materialLod(mainRadius * blurOpacity(signedDistance + inner));
  }
${if (chromaticAberration) MipAberrationDirectionShader else ""}
  MaterialState state;
  state.coordinate = sourceCoord;
  state.normal = normal;
  state.lensDirection = lensDirection;
  state.signedDistance = signedDistance;
  state.fieldDistance = abs(signedDistance);
  ${if (chromaticAberration) MipAberratedColorShader else "state.color = straightSample(innerCoord, baseLod);"}
  state.sampleColor = float4(0.0);
${if (hasSamplingEffects) MipSamplingCallsShader else ""}
  state = applyFace(state);
  ${if (edge) "state = applyEdge(state);" else ""}
  ${if (finish == null) "return stateColor(state) * coverage;" else MipFinishShader}
}
"""
}

@Language("AGSL")
private const val MipAberratedColorShader =
    """
    state.color = float4(chromaticAberrate(
      innerCoord,
      aberrationDirection * (aberrationParameters.x * aberrationProfile),
      baseLod
    ), 1.0);
    """
        .trimIndent()

@Language("AGSL")
private const val MipFinishShader =
    """
    return finishGlass(
      stateColor(state) * coverage,
      p,
      float3(signedDistance, normal),
      clipAlpha,
      state.color.a * coverage == 1.0 ? float4(0.0) : atlasBilinear(sourceCoord, 0),
      shadow
    );
    """
        .trimIndent()

@Language("AGSL")
private const val MipInteriorShader =
    """
    bool baking = interiorTile.z < 0.0;
    bool inside = p.x > glassInterior.x && p.y > glassInterior.y
      && p.x < glassInterior.z && p.y < glassInterior.w;
    if (baking) {
      p = glassInterior.xy + (coord - 1.0) * 4.0;
    } else if (inside && interiorTile.z > 0.0) {
      return content.eval(interiorTile.xy + (p - glassInterior.xy) * .25 + 1.0);
    }
    """
        .trimIndent()

@Language("AGSL")
private fun mipMatteShader(matteShader: String): String =
    """
  float2 maskCoord = p + matteOrigin;
  float4 matte = baking ? float4(0.0, 0.0, 0.0, 1.0) : $matteShader.eval(maskCoord);
  float clipAlpha = clamp(matte.a - matte.r, 0.0, 1.0);
"""

@Language("AGSL")
private const val MipAnalyticFieldShader =
    """
    float2 closest;
    float3 sampledField = nearestBoundaryWithPosition(p, closest);
    float signedDistance = containsPoint(p) ? -sampledField.x : sampledField.x;
    """
        .trimIndent()

@Language("AGSL")
private const val MipMatteFieldShader =
    """
    float3 sampledField = float3(-65504.0, 0.0, 0.0);
    bool interior = baking || inside;
    if (!interior)
      sampledField = pathField.eval(p).xyz;
    float signedDistance = fieldCoverage == 0.0 && clipAlpha >= 1.0 ? -abs(sampledField.x) : sampledField.x;
    """
        .trimIndent()

@Language("AGSL")
private const val MipPathFieldShader =
    """
    float3 sampledField = pathField.eval(p).xyz;
    float signedDistance = sampledField.x;
    """
        .trimIndent()

@Language("AGSL")
private const val MipOutsideShader =
    """
    float2 outside = abs(p - lensCenter) - lensCenter;
    if (clipAlpha <= 0.0 && max(outside.x, outside.y) > height * .53333333 + 1.0) return shadow;
    """
        .trimIndent()

@Language("AGSL")
private const val MipExteriorShader =
    """
    // The uncovered fraction of an antialiased pixel still sees the exterior stroke.
    if (clipAlpha < 1.0) {
      if (signedDistance <= height * .53333333 + 1.0)
        shadow = glassStroke(float3(signedDistance, normal), atlasBilinear(sourceCoord, 0), shadow);
      if (clipAlpha <= 0.0) return shadow;
    }
    """
        .trimIndent()

@Language("AGSL")
private const val MipAberrationDirectionShader =
    """
    float aberrationT = clamp(-signedDistance * aberrationInverseHeight, 0.0, 1.0);
    float aberrationProfile = 1.0 - clamp(sqrt(aberrationT * (2.0 - aberrationT)), 0.0, 1.0);
    float angleCos = aberrationParameters.y;
    float angleSin = aberrationParameters.z;
    float2 aberrationDirection = float2(
      angleSin * lensDirection.x + angleCos * lensDirection.y,
      angleCos * lensDirection.x - angleSin * lensDirection.y
    );
    """
        .trimIndent()

@Language("AGSL")
private const val MipSamplingUniformsShader =
    """
    uniform float outerOpacity;
    uniform float4 fillParameters;
    """
        .trimIndent()

@Language("AGSL")
private const val MipEdgeUniformsShader =
    """
    uniform float4 edgeParameters;
    uniform float edgeDarken;
    uniform float4 edgeFaceParameters;
    layout(color) uniform half4 edgeFaceFill;
    """
        .trimIndent()

@Language("AGSL")
private const val MipSamplingShader =
    """
    MaterialState applyFill(MaterialState state) {
      if (fillParameters.x <= 0.0) return state;
      float fillLod = materialLod(fillParameters.x);
      state.sampleColor = ((atlasSample(state.coordinate - float2(fillLod * .25), fillLod)
        + atlasSample(state.coordinate + float2(fillLod * .25), fillLod)) * .5);
      state.sampleColor = state.sampleColor / max(state.sampleColor.a, .000001);
      float4 combined = fillParameters.z * min(state.color, state.sampleColor)
        + fillParameters.y * max(state.color, state.sampleColor)
        + (1.0 - fillParameters.z - fillParameters.y) * state.color;
      state.color = mix(combined, state.sampleColor, fillParameters.w);
      return state;
    }
    MaterialState applyOuter(MaterialState state) {
      if (outerOpacity <= 0.0 || lensParameters.z <= 0.0 || state.fieldDistance >= max(pointScale, .00001))
        return state;
      float outer = displacement(state.signedDistance, lensParameters.z, lensParameters.w);
      state.sampleColor = atlasSample(
        state.coordinate + state.lensDirection * outer,
        materialLod(mainRadius * blurOpacity(state.signedDistance + outer))
      );
      float weight = clamp(1.0 - state.fieldDistance / max(pointScale, .00001), 0.0, 1.0) * outerOpacity;
      state.color = mix(state.color, state.sampleColor, weight);
      return state;
    }
    """
        .trimIndent()

@Language("AGSL")
private const val MipEdgeShader =
    """
    MaterialState applyEdge(MaterialState state) {
      if (edgeParameters.w <= 0.0 || edgeParameters.x <= 0.0) return state;
      float edgeOffset = displacement(
        state.signedDistance,
        reciprocal(edgeParameters.x),
        edgeParameters.y
      );
      float2 sampleCoordinate = state.coordinate + state.normal * edgeOffset;
      state.sampleColor = faceColorOf(
        atlasSample(sampleCoordinate, materialLod(edgeParameters.z)),
        edgeFaceParameters,
        edgeFaceFill
      );
      float ramp = clamp(1.0 + state.signedDistance / edgeParameters.x, 0.0, 1.0);
      float alpha = state.color.a;
      float3 color = state.color.rgb / max(alpha, .000001);
      float3 bleed = state.sampleColor.rgb / max(state.sampleColor.a, .000001);
      float luma = clamp(dot(color, float3(.2126, .7152, .0722)), 0.0, 1.0);
      float darken = edgeDarken > .5 ? luma : 1.0 - luma;
      float weight = darken * darken * ramp;
      weight = weight * weight * edgeParameters.w;
      state.color = float4(mix(color, bleed, weight) * alpha, alpha);
      return state;
    }
    """
        .trimIndent()

@Language("AGSL")
private const val MipSamplingCallsShader =
    """
    state = applyFill(state);
    state = applyOuter(state);
    """
        .trimIndent()

@Language("AGSL")
private const val MipChromaticAberrationShader =
    """
    uniform float3 aberrationParameters;
    uniform float aberrationInverseHeight;
    float3 chromaticStraight(float4 color) {
      return color.rgb / max(color.a, .000001);
    }
    float4 chromaticFourTap(float2 coordinate, float lod) {
      float offset = max(lod, 0.0) * .25;
      float2 x = float2(offset, 0.0);
      float2 y = float2(0.0, offset);
      return (
        atlasSample(coordinate + x + y, lod)
        + atlasSample(coordinate + x - y, lod)
        + atlasSample(coordinate - x + y, lod)
        + atlasSample(coordinate - x - y, lod)
      ) * .25;
    }
    float3 chromaticAberrate(float2 coordinate, float2 delta, float lod) {
      float3 result = float3(0.0);
      float alpha = 0.0;
      for (int band = 0; band < 7; ++band) {
        float offset = (3.0 - float(band)) * (1.0 / 3.0);
        float4 sampleColor = chromaticFourTap(coordinate + delta * offset, lod);
        float3 sampleStraight = chromaticStraight(sampleColor);
        float redWeight = max(1.0 - float(band) * (1.0 / 3.0), 0.0) * .5;
        float greenWeight = max(1.0 - abs(float(band) - 3.0) * (1.0 / 3.0), 0.0) * (1.0 / 3.0);
        float blueWeight = max(1.0 - float(6 - band) * (1.0 / 3.0), 0.0) * .5;
        result += float3(
          sampleStraight.r * redWeight,
          sampleStraight.g * greenWeight,
          sampleStraight.b * blueWeight
        );
        alpha += sampleColor.a;
      }
      alpha /= 7.0;
      return float3(result.r * alpha, result.g * alpha, result.b) / max(alpha * alpha, .000001);
    }
    """
        .trimIndent()

@Language("AGSL")
internal fun mipAtlasSamplingShader(levelCapacity: Int, clampOnly: Boolean): String =
    """
uniform float2 atlasBaseSize;
uniform float4 sourceTexels;
${(0 until levelCapacity).joinToString("") { "uniform float4 atlasRect$it;" }}
uniform float atlasFirstLevel;
uniform float atlasLastLevel;
${if (clampOnly) "const int edgeTreatment = 0;" else "uniform int edgeTreatment;"}
float materialLod(float radius) {
  float packedRadius = max(radius, 0.0) * 1.6;
  return max(log2(packedRadius < 2.0 ? 1.0 + packedRadius * .5 : packedRadius), 0.0);
}
float4 atlasRect(int level) {
  ${(0 until levelCapacity).joinToString("") { index -> "if (level == $index) return atlasRect$index;" }}
  return float4(0.0);
}
int tileMipIndex(int index, int size) {
  if (edgeTreatment == 1) {
    int wrapped = int(mod(float(index), float(size)));
    return wrapped < 0 ? wrapped + size : wrapped;
  }
  if (edgeTreatment == 2) {
    int period = 2 * size > 1 ? 2 * size : 1;
    int wrapped = int(mod(float(index), float(period)));
    if (wrapped < 0) wrapped += period;
    return wrapped < size ? wrapped : period - 1 - wrapped;
  }
  if (index < 0) return 0;
  return index >= size ? size - 1 : index;
}
float4 atlasTexel(float4 rect, int x, int y) {
  if (edgeTreatment == 3 && (x < 0 || y < 0 || x >= int(rect.z) || y >= int(rect.w))) {
    return float4(0.0);
  }
  int tiledX = tileMipIndex(x, int(rect.z));
  int tiledY = tileMipIndex(y, int(rect.w));
  return content.eval(rect.xy + float2(float(tiledX), float(tiledY)) + .5);
}
float4 atlasBilinear(float2 coordinate, int level) {
  float4 rect = atlasRect(level);
  if (edgeTreatment == 0) {
    float2 pixel = clamp(coordinate / atlasBaseSize * rect.zw, float2(.5), rect.zw - .5);
    if (level == 0 && atlasFirstLevel == 0.0) {
      pixel = clamp(pixel, sourceTexels.xy + .5, sourceTexels.zw - .5);
    }
    return content.eval(rect.xy + pixel);
  }
  float2 pixel = coordinate / atlasBaseSize * rect.zw - .5;
  float2 base = floor(pixel);
  float2 fraction = fract(pixel);
  float4 top = mix(
    atlasTexel(rect, int(base.x), int(base.y)),
    atlasTexel(rect, int(base.x) + 1, int(base.y)),
    fraction.x
  );
  float4 bottom = mix(
    atlasTexel(rect, int(base.x), int(base.y) + 1),
    atlasTexel(rect, int(base.x) + 1, int(base.y) + 1),
    fraction.x
  );
  return mix(top, bottom, fraction.y);
}
float4 atlasSample(float2 coordinate, float lod) {
  float bounded = clamp(lod - atlasFirstLevel, 0.0, atlasLastLevel);
  int lower = int(floor(bounded));
  int upper = int(min(float(lower + 1), atlasLastLevel));
  float fraction = fract(bounded);
  if (fraction <= 0.0) return atlasBilinear(coordinate, lower);
  return mix(atlasBilinear(coordinate, lower), atlasBilinear(coordinate, upper), fraction);
}
"""

@Language("AGSL")
internal const val Mip13TapDownsampleShader =
    """
    uniform shader content;
    uniform float2 inputSize;
    uniform float4 inputTexels;
    uniform float2 outputSize;
    uniform float4 cropOrigins;
    uniform float2 validSize;
    uniform float2 kernelOffsets;
    uniform float4 kernelWeights;
    float4 tap(float2 pixel) {
      return content.eval(clamp(pixel, inputTexels.xy + .5, inputTexels.zw - .5) - cropOrigins.xy);
    }
    float4 sampleBilinear(float2 coordinate) {
      return tap(coordinate);
    }
    float4 main(float2 coordinate) {
      // Output texels gather from the full input, including its outermost texels.
      if (coordinate.x >= validSize.x || coordinate.y >= validSize.y) return float4(0.0);
      float2 index = floor(coordinate) + cropOrigins.zw;
      float2 center = (index + .5) * inputSize / outputSize;
      float2 inner = kernelOffsets.x * inputSize / outputSize;
      float2 outer = kernelOffsets.y * inputSize / outputSize;
      float4 diagonal = sampleBilinear(center + float2(-inner.x, -inner.y))
        + sampleBilinear(center + float2(inner.x, -inner.y))
        + sampleBilinear(center + float2(-inner.x, inner.y))
        + sampleBilinear(center + float2(inner.x, inner.y));
      float4 axial = sampleBilinear(center + float2(-inner.x, 0.0))
        + sampleBilinear(center + float2(inner.x, 0.0))
        + sampleBilinear(center + float2(0.0, -inner.y))
        + sampleBilinear(center + float2(0.0, inner.y));
      float4 far = sampleBilinear(center + float2(-outer.x, 0.0))
        + sampleBilinear(center + float2(outer.x, 0.0))
        + sampleBilinear(center + float2(0.0, -outer.y))
        + sampleBilinear(center + float2(0.0, outer.y));
      float4 value = sampleBilinear(center) * kernelWeights.x;
      value += axial * kernelWeights.y;
      value += diagonal * kernelWeights.z;
      value += far * kernelWeights.w;
      value.rgb = float3(
        abs(value.r) < .00010001659393310547 ? 0.0 : value.r,
        abs(value.g) < .00010001659393310547 ? 0.0 : value.g,
        abs(value.b) < .00010001659393310547 ? 0.0 : value.b
      );
      return value;
    }
    """
        .trimIndent()

@Language("AGSL")
internal const val GlassFaceShader =
    """
    float3 glassFaceGamma(float3 rgb, float4 parameters, half4 fill) {
      float3 lumaWeights = float3(.2126, .7152, .0722);
      float light = dot(rgb, lumaWeights);
      if (parameters.w > 0.0) {
        float gain = clamp(1.0 - light * parameters.w, 0.0, 1.0);
        rgb = mix(float3(light * gain), rgb * gain, 1.0 + .3 * (1.0 - gain));
        light = dot(rgb, lumaWeights);
      }
      float3 response = float3(light * (parameters.z - parameters.y) + parameters.y)
        + (rgb - light) * parameters.x;
      return mix(response, glassToGamma(float3(fill.rgb)), float(fill.a));
    }
    float4 faceColorOf(float4 color, float4 parameters, half4 fill) {
      float alpha = color.a;
      float3 rgb = glassToGamma(color.rgb / max(alpha, .000001));
      return float4(glassFromGamma(glassFaceGamma(rgb, parameters, fill)) * alpha, alpha);
    }
    """
        .trimIndent()

@Language("AGSL")
private const val MipShadowFieldShader =
    """
    uniform shader field;
    uniform float2 shift;
    half4 main(float2 p) {
      float d = field.eval(2.0 * p + shift).x;
      return half4(clamp(.5 - .5 * d, 0.0, 1.0));
    }
    """
        .trimIndent()

@Language("AGSL")
private const val MipFieldCoverageShader =
    """
    if (fieldCoverage > 0.0) {
      clipAlpha = coverage;
      shadow *= 1.0 - coverage;
    }
    """
        .trimIndent()
