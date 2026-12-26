package top.ltfan.m3x.backdrop.highlight

import androidx.compose.ui.geometry.Offset
import kotlin.math.atan2
import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.NormalAngleTolerance
import top.ltfan.math.Angle
import top.ltfan.math.AngleArc

@Language("AGSL")
internal fun highlightExclusionShader(exclusionCount: Int): String {
    require(exclusionCount >= 0)
    if (exclusionCount == 0) return "float exclusionWeight(float2 normal) { return 1.0; }"
    return """
uniform float2 exclusions[$exclusionCount];
float exclusionWeight(float2 normal) {
  // Arc starts are normalized. A negative start marks an unused single slot.
  ${if (exclusionCount == 1) "if (exclusions[0].x < 0.0) return 1.0;" else ""}
  float angle = angleFromNormal(normal);
  for (int i = 0; i < $exclusionCount; ++i) {
    if (angleInRange(angle, exclusions[i])) return 0.0;
  }
  return 1.0;
}
"""
}

internal fun exclusionWeight(normal: Offset, exclusions: Set<AngleArc>): Float {
    val angle = Angle.fromRadians(atan2(-normal.y, -normal.x))
    return if (exclusions.any { it.progressAt(angle, NormalAngleTolerance) != null }) 0f else 1f
}
