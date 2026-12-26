/*
  Copyright 2025 Kyant

  Licensed under the Apache License, Version 2.0 (the "License");
  you may not use this file except in compliance with the License.
  You may obtain a copy of the License at

      http://www.apache.org/licenses/LICENSE-2.0

  Unless required by applicable law or agreed to in writing, software
  distributed under the License is distributed on an "AS IS" BASIS,
  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  See the License for the specific language governing permissions and
  limitations under the License.
*/

package top.ltfan.m3x.backdrop.effects

import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.BuiltinRuntimeShader
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry

@Language("AGSL")
internal const val RoundedRectGradientShaderFunctions =
    """
    float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
      float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
      if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        float2 outside = max(cornerCoord, 0.0);
        float outsideLength = length(outside);
        return outsideLength > 0.0 ? sign(coord) * (outside / outsideLength) : float2(0.0);
      } else {
        // A hard maximum changes normal abruptly on the corner diagonal. Blend the two competing
        // axes over three pixels while preserving the surrounding established direction.
        float gradX = smoothstep(-1.5, 1.5, cornerCoord.x - cornerCoord.y);
        return sign(coord) * normalize(float2(gradX, 1.0 - gradX));
      }
    }
    """
        .trimIndent()

@Language("AGSL")
private const val RoundedRectSdfShaderFunctions =
    RoundedRectGradientShaderFunctions +
        """
        float radiusAt(float2 coord, float4 radii) {
          if (coord.x >= 0.0) {
            if (coord.y <= 0.0) return radii.y;
            else return radii.z;
          } else {
            if (coord.y <= 0.0) return radii.x;
            else return radii.w;
          }
        }
        float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
          float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
          float outside = length(max(cornerCoord, 0.0)) - radius;
          float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
          return outside + inside;
        }
        """
            .trimIndent()

@Language("AGSL")
private fun lensRefractionShader(
    @Language("AGSL") boundaryShader: String,
    dispersion: Boolean,
    skipInterior: Boolean = false,
): String {
    val radialSampleShader = if (dispersion) DispersiveSampleShader else SingleSampleShader
    val interiorCheckShader = if (skipInterior) InteriorCheckShader else ""
    return lensRefractionShaderSource(
        boundaryShader,
        dispersion,
        skipInterior,
        radialSampleShader,
        interiorCheckShader,
    )
}

@Language("AGSL")
private const val RoundedRectRefractionBoundaryShader: String =
    "" +
        """
        uniform float2 origin;
        uniform float4 cornerRadii;
        """
            .trimIndent() +
        RoundedRectSdfShaderFunctions +
        """
        float3 refractionBoundary(float2 point, float2 centeredCoord) {
          float2 halfSize = size * 0.5;
          float radius = radiusAt(centeredCoord, cornerRadii);
          float distance = max(-sdRoundedRect(centeredCoord, halfSize, radius), 0.0);
          float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
          return float3(distance, gradSdRoundedRect(centeredCoord, halfSize, gradRadius));
        }
        """
            .trimIndent()

internal val RoundedRectRefractionShader by lazy {
    BuiltinRuntimeShader(
        lensRefractionShader(RoundedRectRefractionBoundaryShader, dispersion = false),
    )
}

internal val RoundedRectRefractionWithDispersionShader by lazy {
    BuiltinRuntimeShader(
        lensRefractionShader(RoundedRectRefractionBoundaryShader, dispersion = true),
    )
}

@Language("AGSL")
private const val LensDispersionShaderFunctions =
    """
    half4 sampleDispersion(float2 refractedCoord, float2 dispersedCoord) {
      half4 color = half4(0.0);
      half4 red = content.eval(refractedCoord + dispersedCoord);
      color.r += red.r / 3.5;
      color.a += red.a / 7.0;
      half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));
      color.r += orange.r / 3.5;
      color.g += orange.g / 7.0;
      color.a += orange.a / 7.0;
      half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));
      color.r += yellow.r / 3.5;
      color.g += yellow.g / 3.5;
      color.a += yellow.a / 7.0;
      half4 green = content.eval(refractedCoord);
      color.g += green.g / 3.5;
      color.a += green.a / 7.0;
      half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));
      color.g += cyan.g / 3.5;
      color.b += cyan.b / 3.0;
      color.a += cyan.a / 7.0;
      half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));
      color.b += blue.b / 3.0;
      color.a += blue.a / 7.0;
      half4 purple = content.eval(refractedCoord - dispersedCoord);
      color.r += purple.r / 7.0;
      color.b += purple.b / 3.0;
      color.a += purple.a / 7.0;
      return color;
    }
    """
        .trimIndent()

@Language("AGSL")
private const val DispersiveSampleShader =
    """
    half4 sampleRadial(float2 refractedCoord, float2 centeredCoord, float2 displacement) {
      float2 halfSize = size * 0.5;
      float2 normalizedPosition = centeredCoord / halfSize;
      float2 dispersedCoord = displacement * (normalizedPosition.x * normalizedPosition.y);
      return sampleDispersion(refractedCoord, dispersedCoord);
    }
    """
        .trimIndent()

@Language("AGSL")
private const val SingleSampleShader =
    """
    half4 sampleRadial(float2 refractedCoord, float2 centeredCoord, float2 displacement) {
      return content.eval(refractedCoord);
    }
    """
        .trimIndent()

@Language("AGSL")
private const val InteriorCheckShader =
    """
    if (point.x > safeInterior.x && point.y > safeInterior.y &&
      point.x < safeInterior.z && point.y < safeInterior.w) return content.eval(coord);
    """
        .trimIndent()

@Language("AGSL")
private fun lensRefractionShaderSource(
    @Language("AGSL") boundaryShader: String,
    dispersion: Boolean,
    skipInterior: Boolean,
    @Language("AGSL") radialSampleShader: String,
    @Language("AGSL") interiorCheckShader: String,
): String =
    """
uniform shader content;
uniform float2 size;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float outerRefractionHeight;
uniform float outerRefractionAmount;
uniform float outerRefractionOpacity;
uniform float depthEffect;
$LensDirectionShader
${if (skipInterior) "uniform float4 safeInterior;" else ""}
$boundaryShader
${if (dispersion) LensDispersionShaderFunctions else ""}
$radialSampleShader
half4 main(float2 coord) {
  float2 point = coord - origin;
  $interiorCheckShader
  float2 centeredCoord = point - size * 0.5;
  float3 boundary = refractionBoundary(point, centeredCoord);
  float maximumHeight = max(refractionHeight, outerRefractionHeight);
  if (boundary.x >= maximumHeight) return content.eval(coord);
  float2 gradVector = lensDirectionOf(centeredCoord, size * .5, boundary.yz, depthEffect);
  float gradLength = length(gradVector);
  if (!(gradLength > 0.0)) return content.eval(coord);
  half4 result = content.eval(coord);
  if (refractionHeight > 0.0 && refractionAmount != 0.0) {
    float depth = 1.0 - boundary.x / refractionHeight;
    float strength = 1.0 - sqrt(1.0 - depth * depth);
    // Boundary blends retain the vector length: opposing normals cancel instead of selecting one
    // arbitrarily after normalization.
    float2 displacement = strength * refractionAmount * gradVector;
    result = sampleRadial(coord + displacement, centeredCoord, displacement);
  }
  if (outerRefractionHeight > 0.0 && outerRefractionOpacity > 0.0) {
    float outerProgress = 1.0 - clamp(boundary.x / outerRefractionHeight, 0.0, 1.0);
    float outerStrength = 1.0 - sqrt(1.0 - outerProgress * outerProgress);
    float2 outerDisplacement = outerStrength * outerRefractionAmount * gradVector;
    float outerWeight = outerRefractionOpacity * outerProgress;
    result = mix(result, content.eval(coord + outerDisplacement), half(outerWeight));
  }
  return result;
}
"""

@Language("AGSL")
internal fun contourLensShader(
    boundary: BoundaryGeometry,
    capacity: Int,
    groupSize: Int,
    dispersion: Boolean,
): String {
    val boundaryShaderFunctions =
        boundary.shaderFunctions(
            capacity,
            groupSize,
            unrollConvexSupportSearch = boundary.segmentCount <= 8,
        )
    val nearestBoundaryShader =
        if (boundary.isAnalytic) "nearestBoundaryWithPosition(point, closest)"
        else "nearestBoundaryWithPosition(point, refractionHeight, refractionHeight, closest)"
    return lensRefractionShader(
        contourRefractionBoundaryShader(boundaryShaderFunctions, nearestBoundaryShader),
        dispersion,
        skipInterior = true,
    )
}

@Language("AGSL")
private fun contourRefractionBoundaryShader(
    @Language("AGSL") boundaryShaderFunctions: String,
    @Language("AGSL") nearestBoundaryShader: String,
): String =
    """
$boundaryShaderFunctions
float3 refractionBoundary(float2 point, float2 centeredCoord) {
  float2 closest;
  return $nearestBoundaryShader;
}
"""

/** Preserve seam cancellation during directional mixing and apply additive depth separately. */
@Language("AGSL")
internal const val LensDirectionShader =
    """
    uniform float normalMix;
    float2 lensDirectionOf(float2 centered, float2 halfSize, float2 normal, float depth) {
      float2 direction = normal;
      if (normalMix > 0.0) {
        float2 oval = centered / max(halfSize, float2(.00001));
        float magnitude = length(normal);
        float2 combined = mix(normal, oval * (magnitude / max(length(oval), .00001)), normalMix);
        direction = combined * (magnitude / max(length(combined), .00001));
      }
      return direction + depth * centered / max(length(centered), .00001);
    }
    """
        .trimIndent()
