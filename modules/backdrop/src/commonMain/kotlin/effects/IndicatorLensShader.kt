package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.unit.dp
import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.BackdropEffectScope
import top.ltfan.m3x.backdrop.BackdropInsets
import top.ltfan.m3x.backdrop.BackdropSampling
import top.ltfan.m3x.backdrop.highlight.GlassColorSpaceShader
import top.ltfan.m3x.backdrop.highlight.bindHighlightColorSpace

/**
 * Refracts one plane of a lifted capsule. The panel plane includes its own coverage and exterior
 * stroke. The [content] plane warps transparent foreground pixels for a separate clipped overlay.
 * At zero [progress] the caller owns the resting surface clip.
 */
public fun BackdropEffectScope.indicatorLens(
    progress: Float,
    content: Boolean,
    headroom: Float = 1f,
) {
    if (progress <= 0f || size.isEmpty()) return
    val lift = progress.coerceAtMost(1f)
    if (!content) cover(BackdropInsets.all(1.dp))
    val margin =
        (if (content) .2f * size.height + 17.5f * density
        else .15f * size.height + 9f * density + size.height / 19f) * lift + 1f
    runtimeShaderEffect(
        if (content) "TabContent" else "TabPanel",
        if (content) IndicatorContentShader else IndicatorPanelShader,
        "src",
        BackdropSampling.outsets(margin, margin, margin, margin),
    ) {
        if (!content) {
            bindHighlightColorSpace()
            setFloatUniform(
                "angularThreshold",
                -.5f * (1f - ((headroom - 1f) / .2f).coerceIn(0f, 1f)),
            )
        }
        setFloatUniform("extent", size.width, size.height)
        setFloatUniform("origin", extension.left, extension.top)
        setFloatUniform("lift", lift)
        setFloatUniform("px", density)
    }
}

@Language("AGSL")
private const val IndicatorFieldShader =
    """
    uniform shader src;
    uniform float2 extent;
    uniform float2 origin;
    uniform float lift;
    uniform float px;
    float3 capsule(float2 p) {
        float r = min(extent.x, extent.y) * .5;
        float2 axis = extent * .5 - r;
        float2 q = p - origin - extent * .5;
        q -= clamp(q, -axis, axis);
        float len = length(q);
        return float3(q / max(len, .0001), r - len);
    }
    float bend(float depth, float width) {
        float t = clamp(1.0 - depth / max(width, .0001), 0.0, 1.0);
        return 1.0 - sqrt(1.0 - t * t);
    }
    """
        .trimIndent()

@Language("AGSL")
private const val IndicatorContentShader =
    IndicatorFieldShader +
        """
        half4 main(float2 p) {
            float3 f = capsule(p);
            float h = extent.y * lift;
            float2 q = p - f.xy * (.2 * h * bend(f.z, .16 * h));
            float3 g = capsule(q);
            q -= g.xy * (17.5 * px * lift * bend(g.z, 11.2 * px));
            return src.eval(q);
        }
        """
            .trimIndent()

@Language("AGSL")
private const val IndicatorPanelShader =
    GlassColorSpaceShader +
        GlassFaceShader +
        GlassStrokeSourceShader +
        IndicatorFieldShader +
        """
        uniform float angularThreshold;
        float4 exterior(float2 p, float3 f, float aa) {
            float depth = f.z + px * (2.0 / 3.0);
            float u = clamp(depth / px, 0.0, 1.0);
            float strip = (1.0 - .75 * u) * clamp(depth / aa + .5, 0.0, 1.0)
                * clamp((px - depth) / aa + .5, 0.0, 1.0);
            float2 lobes = clamp((float2(f.y, -f.y) - angularThreshold) / (1.0 - angularThreshold), 0.0, 1.0);
            float key = strip * (lobes.x + lobes.y) * lift;
            float4 original = float4(src.eval(p));
            if (original.a <= 0.0 || key <= 0.0) return float4(0.0);
            return glassStrokeSource(original, float4(0.0), key, float4(1.0, 0.0, 1.0, 0.0), half4(0.0));
        }
        half4 panel(float2 p) {
            float3 f = capsule(p);
            float h = extent.y * lift;
            float2 q = p - f.xy * (.15 * h * bend(f.z, .1 * h));
            float3 g = capsule(q);
            q += g.xy * (9.0 * px * lift * bend(g.z, 36.0 * px));
            return src.eval(q);
        }
        half4 main(float2 p) {
            float3 f = capsule(p);
            float aa = max(abs(f.x) + abs(f.y), .0001);
            float coverage = clamp(f.z / aa + .5, 0.0, 1.0);
            float4 stroke = float4(0.0);
            if (coverage < 1.0) {
                stroke = exterior(p, f, aa);
                if (coverage <= 0.0) return half4(stroke);
            }
            half4 base = panel(p);
            float edge = clamp(1.0 - 5.0 * f.z / extent.y, 0.0, 1.0);
            if (edge > 0.0) {
                float2 delta = float2(.966 * f.y - .259 * f.x, .966 * f.x + .259 * f.y)
                    * (extent.y * lift / 57.0);
                float4 sum = float4(0.0);
                for (int i = -3; i <= 3; ++i) {
                    float t = float(i);
                    float3 w = float3(max(-t, 0.0) / 6.0, (3.0 - abs(t)) / 9.0, max(t, 0.0) / 6.0);
                    sum += float4(panel(p + t * delta)) * float4(w, 1.0 / 7.0);
                }
                base = mix(base, half4(sum), half(edge));
            }
            float d = capsule(p - float2(0.0, 8.0 * px)).z / px;
            float ring = smoothstep(-8.0, 4.0, d) - smoothstep(-4.0, 8.0, d);
            base.rgb *= half(1.0 - .1 * lift * ring);
            return half4(mix(stroke, float4(base), coverage));
        }
        """
            .trimIndent()
