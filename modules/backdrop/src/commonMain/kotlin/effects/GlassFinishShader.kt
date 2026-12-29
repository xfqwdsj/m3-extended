package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.Density
import kotlin.math.max
import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.PrimitiveContext
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.highlight.Highlight
import top.ltfan.m3x.backdrop.highlight.bindKeyFill
import top.ltfan.m3x.backdrop.highlight.keyFillShaderFunctions
import top.ltfan.m3x.backdrop.interaction.InteractionLightUniforms
import top.ltfan.m3x.backdrop.interaction.InteractionLighting
import top.ltfan.m3x.backdrop.interaction.interactionFieldShader
import top.ltfan.m3x.backdrop.internal.maskBlurSigma
import top.ltfan.m3x.backdrop.shadow.Shadow

/** Final surface operations evaluated against the same coordinates and normals as the lens. */
public data class BackdropGlassFinish(
    public val tint: Color = Color.Transparent,
    public val dimmingAlpha: Float = 0f,
    public val lighting: InteractionLighting = InteractionLighting.None,
    public val highlight: Highlight.KeyFill? = null,
    public val shadow: Shadow = Shadow.None,
) {
    init {
        require(tint.isSpecified && dimmingAlpha in 0f..1f)
    }
}

internal data class GlassFinishVariant(
    val exclusions: Int?,
    val diffuse: Boolean,
    val lights: Int,
    val shadow: Boolean,
    val matte: Boolean,
)

internal class GlassFinishUniforms {
    private var activeLights: InteractionLightUniforms? = null
    private var packet: InteractionLightUniforms? = null

    fun prepare(
        finish: BackdropGlassFinish,
        context: PrimitiveContext,
        matte: Boolean,
    ): GlassFinishVariant {
        val frame = context.interactionFrame
        val coordinates = frame.receiverCoordinates
        val entries = frame.interactionLights
        val lighting = finish.lighting as? InteractionLighting.Config
        activeLights = null
        if (
            lighting != null &&
                lighting.interiorOpacity > 0f &&
                coordinates != null &&
                entries.isNotEmpty()
        ) {
            val size = max(4, (entries.size - 1).takeHighestOneBit() * 2)
            val lights =
                packet?.takeIf { it.capacity == size }
                    ?: InteractionLightUniforms(size).also { packet = it }
            if (
                lights.prepare(entries, coordinates, context.size) &&
                    lights.mayCoverReceiver &&
                    lights.count > 0
            )
                activeLights = lights
        }
        return GlassFinishVariant(
            finish.highlight?.disabledNormalAngles?.size,
            finish.highlight?.includeDiffuse == true,
            activeLights?.capacity ?: 0,
            finish.shadow is Shadow.Config,
            matte,
        )
    }

    fun bind(
        shader: RuntimeShader,
        finish: BackdropGlassFinish,
        variant: GlassFinishVariant,
        density: Density,
    ) =
        with(density) {
            shader.setColorUniform("glassTint", finish.tint)
            shader.setFloatUniform("glassDimming", finish.dimmingAlpha)
            finish.highlight?.let { shader.bindKeyFill(it, it.width.toPx(), 1f) }
            if (
                variant.exclusions == 1 && finish.highlight?.disabledNormalAngles?.isEmpty() == true
            ) {
                shader.setFloatUniform("exclusions", -1f, 0f)
            }
            if (variant.diffuse && variant.exclusions != null) {
                shader.setFloatUniform(
                    "glassClear",
                    if (finish.highlight?.clear == true) 1f else 0f,
                )
            }
            if (variant.lights > 0) {
                val lights = activeLights
                if (lights == null) {
                    shader.setIntUniform("interactionLightCount", 0)
                    shader.setFloatUniform("glassLightOpacity", 0f)
                } else {
                    lights.upload(shader, lights)
                    shader.setFloatUniform(
                        "glassLightOpacity",
                        (finish.lighting as InteractionLighting.Config).interiorOpacity,
                    )
                }
            }
            if (variant.shadow) {
                val shadow = finish.shadow as? Shadow.Config
                if (shadow == null) {
                    shader.setColorUniform("glassShadowColor", Color.Transparent)
                    shader.setFloatUniform("glassShadow", 0f, 0f, 0f, 0f)
                } else {
                    shader.setColorUniform("glassShadowColor", shadow.color)
                    val radius = shadow.radius.toPx()
                    shader.setFloatUniform(
                        "glassShadow",
                        shadow.offset.x.toPx(),
                        shadow.offset.y.toPx(),
                        maskBlurSigma(radius),
                        shadow.alpha,
                    )
                }
            }
        }
}

@Language("AGSL")
internal fun glassFinishShader(variant: GlassFinishVariant): String {
    val glassEdges = variant.diffuse && variant.exclusions != null
    val hasLights = variant.lights > 0
    return """
layout(color) uniform half4 glassTint;
uniform float glassDimming;
${variant.exclusions?.let { keyFillShaderFunctions(it, variant.diffuse) }.orEmpty()}
${if (glassEdges && !variant.matte) AnalyticGlassDistanceShader else ""}
${if (glassEdges) GlassEdgeShader else ""}
${if (hasLights) interactionFieldShader(variant.lights) else ""}
${if (hasLights) "uniform float glassLightOpacity;" else ""}
${if (variant.matte) GlassMatteUniformsShader else ""}
${if (variant.shadow) GlassShadowUniformsShader else ""}
${if (variant.shadow && !variant.matte) GlassShadowShader else ""}

float4 finishGlass(float4 optics, float2 p, float3 field, float coverage, float4 original, float4 shadow) {
  // Preserve the normalized intermediate before tinting a face with gain above one.
  float4 color = clamp(optics, 0.0, 1.0) + original * (1.0 - optics.a);
  color *= coverage;
  ${if (glassEdges) "color.rgb *= 1.0 - glassRing(p, field, coverage);" else ""}
  color += shadow * (1.0 - color.a);
  color = mix(color, float4(0.0, 0.0, 0.0, 1.0), glassDimming * coverage);
  color = mix(color, float4(glassTint.rgb, 1.0), float(glassTint.a) * coverage);
${if (hasLights) GlassInteractionShader else ""}
  ${if (variant.exclusions != null) "color = mix(color, applyKeyFill(color, field), coverage);" else ""}
  return color;
}
"""
}

@Language("AGSL")
private const val GlassMatteUniformsShader =
    """
    uniform float2 matteOrigin;
    uniform float fieldCoverage;
    uniform float4 glassInterior;
    """
        .trimIndent()

@Language("AGSL")
private const val GlassShadowUniformsShader =
    """
    layout(color) uniform half4 glassShadowColor;
    uniform float4 glassShadow;
    """
        .trimIndent()

@Language("AGSL")
private const val GlassInteractionShader =
    """
    if (interactionLightCount > 0) {
      float4 light = interactionField(p);
      float alpha = glassLightOpacity * light.a * coverage;
      color += float4(fromLinearSrgb(light.rgb) * alpha, alpha);
      color.a = min(1.0, color.a);
    }
    """
        .trimIndent()

// Integrate the Gaussian horizontally over each rounded-rectangle chord, then vertically
// over the portion intersecting the three-sigma kernel. Radii follow physical corner order.
@Language("AGSL")
private const val GlassShadowShader =
    """
    float2 glassCdf(float2 x) {
      float2 t = abs(x) * .70710678;
      float2 a = 1.0 + t * (.278393 + t * (.230389 + t * (.000972 + .078108 * t)));
      return .5 + .5 * sign(x) * (1.0 - 1.0 / (a * a * a * a));
    }
    float4 shadowAt(float2 p, float coverage) {
      if (glassShadow.w == 0.0 || coverage >= 1.0) return float4(0.0);
      float2 q = p - glassShadow.xy;
      float sigma = glassShadow.z;
      float mask = 0.0;
      if (sigma <= 0.0) {
        mask = containsPoint(q) ? 1.0 : 0.0;
      } else {
        float y0 = max(boundaryBounds.y, q.y - 3.0 * sigma);
        float y1 = min(boundaryBounds.w, q.y + 3.0 * sigma);
        float stepY = max(0.0, y1 - y0) / 10.0;
        for (int i = 0; i < 10; ++i) {
          float y = y0 + (float(i) + .5) * stepY;
          float top = y - boundaryBounds.y;
          float bottom = boundaryBounds.w - y;
          float2 r = float2(top < cornerRadii.x ? cornerRadii.x : cornerRadii.w,
                            top < cornerRadii.y ? cornerRadii.y : cornerRadii.z);
          float2 dy = max(max(cornerRadii.xy - top, cornerRadii.wz - bottom), float2(0.0));
          float2 inset = r - sqrt(max(r * r - dy * dy, float2(0.0)));
          float2 edges = boundaryBounds.xz + float2(inset.x, -inset.y);
          float2 cdf = glassCdf((edges - q.x) / sigma);
          float t = (y - q.y) / sigma;
          mask += (cdf.y - cdf.x) * exp(-.5 * t * t);
        }
        mask *= .39894228 * stepY / sigma;
      }
      return float4(glassShadowColor.rgb, 1.0) * (float(glassShadowColor.a) * glassShadow.w * mask * (1.0 - coverage));
    }
    """
        .trimIndent()

// The captured atlas can have less headroom than the destination. Carry the
// common attenuation in alpha so the real background supplies the transmitted light.
@Language("AGSL")
internal const val GlassStrokeSourceShader =
    """
    float4 glassStrokeSource(float4 original, float4 shadow, float key, float4 parameters, half4 fill) {
      float3 rgb = original.rgb / original.a;
      float3 gamma = glassToGamma(rgb);
      float3 target = min(glassFaceGamma(gamma, parameters, fill), gamma);
      float3 result = mix(gamma, target, key);
      float3 shade = glassToGamma(shadow.rgb / max(shadow.a, .000001));
      result = mix(result, shade, shadow.a);
      float3 transmission = clamp(1.0 - .3 * key * (3.0 - 2.0 * result), 0.0, 1.0);
      if (glassManaged()) {
        float3 light = decodeHighlightColor(result, true) * transmission;
        float3 actual = fromLinearSrgb(light);
        float3 ratio = actual / max(rgb, float3(.000001));
        ratio = mix(float3(1.0), ratio, step(float3(.000001), rgb));
        float retained = clamp(min(ratio.r, min(ratio.g, ratio.b)), 0.0, 1.0 - shadow.a);
        return mix(shadow, float4(actual - rgb * retained, 1.0 - retained), original.a);
      }
      float alpha = shadow.a + (1.0 - shadow.a) * key;
      float3 relative = result * transmission - rgb * (1.0 - alpha);
      return mix(shadow, float4(relative, alpha), original.a);
    }
    """
        .trimIndent()

@Language("AGSL")
private const val AnalyticGlassDistanceShader =
    """
    float signedBoundaryDistance(float2 q) {
      return nearestBoundary(q).x * (containsPoint(q) ? -1.0 : 1.0);
    }
    """
        .trimIndent()

// The offset inner ring follows the shadow's vertical displacement. The outside stroke
// composites against the unfiltered source, keeping the shadow in its own layer.
@Language("AGSL")
private const val GlassEdgeShader =
    GlassStrokeSourceShader +
        """
        uniform float glassClear;
        float glassTail(float t) {
          float x = clamp(t, -2.0, 2.0);
          float q = x * x;
          return .5 + x * (-.560546 + q * (.168213 + q * (-.03445430 + .00295448 * q)));
        }
        float glassRing(float2 p, float3 field, float coverage) {
          if (glassClear > .5 || height <= 0.0 || field.x < -26.15 * height ||
              exclusionWeight(field.yz) == 0.0) return 0.0;
          float2 q = p - float2(0.0, 8.0 * height);
          float distance = signedBoundaryDistance(q);
          float t = distance / height * .141421356;
          return (glassTail(t) - glassTail(t + .565685425)) * .06 * coverage * opacity;
        }
        float4 glassStroke(float3 field, float4 original, float4 shadow) {
          if (height <= 0.0 || original.a <= 0.0 || exclusionWeight(field.yz) == 0.0) return shadow;
          float aa = max(abs(field.y) + abs(field.z), .0001);
          float strip = clamp((height * .53333333 - field.x) / aa + .5, 0.0, 1.0);
          float threshold = (glassClear > .5 || faceParameters.w > 0.0) ? .258819045 : -.275637356;
          float key = opacity * (biasMask(strip * angularMask(field.y, threshold), .5)
              + biasMask(strip * angularMask(-field.y, threshold), .5));
          if (key <= .000001) return shadow;
          return glassStrokeSource(original, shadow, key, faceParameters, faceFill);
        }
        """
            .trimIndent()
