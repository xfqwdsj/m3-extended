package top.ltfan.m3x.backdrop.internal

import org.intellij.lang.annotations.Language

@Language("AGSL")
internal const val MipReplayJoinShader =
    """
    uniform shader upper;
    uniform shader lower;
    uniform float boundary;
    half4 main(float2 p) {
      if (p.y < boundary) return upper.eval(p);
      return lower.eval(p);
    }
    """
        .trimIndent()
