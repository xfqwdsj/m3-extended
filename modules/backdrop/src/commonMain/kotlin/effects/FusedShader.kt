package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.graphics.BlendMode
import org.intellij.lang.annotations.Language
import top.ltfan.m3x.backdrop.BackdropEffectScope
import top.ltfan.m3x.backdrop.BackdropRenderDsl
import top.ltfan.m3x.backdrop.BackdropSampling
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.internal.BlendShaderFunction

/** A reusable, immutable single-stage program. Mutable uniforms belong to each effect slot. */
public class BackdropShaderProgram
internal constructor(@Language("AGSL") internal val source: String)

/** One float4 result local to a shader graph. */
public class BackdropShaderValue
internal constructor(internal val owner: Any, internal val index: Int)

/**
 * Builds one AGSL program rooted at the returned value. [declarations] supplies shared uniforms and
 * helper functions. The program owns content, main, backdropBlend and the m3x prefix.
 */
public fun backdropShader(
    @Language("AGSL") declarations: String = "",
    block: BackdropShaderGraph.() -> BackdropShaderValue,
): BackdropShaderProgram {
    val graph = BackdropShaderGraph()
    return graph.buildShader(declarations, graph.block())
}

/** Connects same-position values in declaration order. Each reachable value is emitted once. */
@BackdropRenderDsl
public class BackdropShaderGraph internal constructor() {
    private val owner = Any()

    private val nodes = mutableListOf<ShaderNode>()

    /** Premultiplied input at storage coordinate p. */
    public val input: BackdropShaderValue = stage(body = "return content.eval(p);")

    /**
     * Supplies a float4 function body with float2 p and float4 arguments c0, c1, ... in order.
     * Additional reads of content.eval must be included in the effect's sampling contract.
     */
    public fun stage(
        vararg inputs: BackdropShaderValue,
        @Language("AGSL") body: String,
    ): BackdropShaderValue = add(inputs, body, false)

    /**
     * Re-evaluates [value] at a storage coordinate expressed in terms of p and shared uniforms.
     * This evaluates the upstream math at that point. Use separate effects to sample a rasterized
     * intermediate with texture interpolation or to avoid repeating expensive upstream work.
     */
    public fun sample(
        value: BackdropShaderValue,
        @Language("AGSL") coordinate: String,
    ): BackdropShaderValue {
        val edge = index(value)
        nodes += ShaderNode(intArrayOf(), "return m3xEval$edge($coordinate);", false, edge)
        return BackdropShaderValue(owner, nodes.lastIndex)
    }

    /** Uses the HDR tint equations with premultiplied operands and bounded output alpha. */
    public fun blend(
        destination: BackdropShaderValue,
        source: BackdropShaderValue,
        mode: BlendMode = BlendMode.SrcOver,
    ): BackdropShaderValue {
        val code = requireNotNull(tintMode(mode)) { "Supply a custom stage for $mode" }
        return add(arrayOf(destination, source), "return backdropBlend(c1, c0, $code);", true)
    }

    private fun index(value: BackdropShaderValue): Int {
        require(value.owner === owner) { "Shader values belong to one graph" }
        return value.index
    }

    private fun add(
        inputs: Array<out BackdropShaderValue>,
        @Language("AGSL") body: String,
        blend: Boolean,
    ): BackdropShaderValue {
        val edges = IntArray(inputs.size) { index(inputs[it]) }
        nodes += ShaderNode(edges, body, blend)
        return BackdropShaderValue(owner, nodes.lastIndex)
    }

    internal fun buildShader(
        @Language("AGSL") declarations: String,
        output: BackdropShaderValue,
    ): BackdropShaderProgram {
        val root = index(output)
        val used = BooleanArray(root + 1)
        val evaluations = BooleanArray(root + 1)
        evaluations[root] = true
        used[root] = true
        var blend = false
        for (i in root downTo 0) {
            if (!used[i]) continue
            val node = nodes[i]
            blend = blend || node.blend
            for (edge in node.inputs) used[edge] = true
            node.sampled?.let {
                evaluations[it] = true
                used[it] = true
            }
        }
        return BackdropShaderProgram(
            fusedShaderSource(declarations, nodes, used, evaluations, blend),
        )
    }
}

private class ShaderNode(
    val inputs: IntArray,
    @Language("AGSL") val body: String,
    val blend: Boolean,
    val sampled: Int? = null,
)

@Language("AGSL")
private fun fusedShaderSource(
    @Language("AGSL") declarations: String,
    nodes: List<ShaderNode>,
    used: BooleanArray,
    evaluations: BooleanArray,
    blend: Boolean,
): String = buildString {
    appendLine("uniform shader content;")
    appendLine(declarations)
    if (blend) appendLine(BlendShaderFunction)
    for (i in used.indices) {
        if (!used[i]) continue
        val node = nodes[i]
        val parametersShader = buildList {
            add("float2 p")
            for (index in node.inputs.indices) add("float4 c$index")
        }
            .joinToString()
        append(
            """
float4 m3xStage$i($parametersShader) {
  ${node.body}
}
""",
        )
        if (evaluations[i]) append(evaluationShader(nodes, i, i == used.lastIndex))
    }
}

// A coordinate change starts a new evaluation. Shared dependencies within it stay local.
@Language("AGSL")
private fun evaluationShader(nodes: List<ShaderNode>, root: Int, main: Boolean): String {
    val local = BooleanArray(root + 1)
    local[root] = true
    for (i in root downTo 0) {
        if (local[i]) for (edge in nodes[i].inputs) local[edge] = true
    }
    val name = if (main) "main" else "m3xEval$root"
    val valuesShader = buildString {
        for (i in local.indices) {
            if (!local[i]) continue
            val argumentsShader = buildList {
                add("p")
                for (input in nodes[i].inputs) add("m3xValue$input")
            }
                .joinToString()
            append("float4 m3xValue$i = m3xStage$i($argumentsShader);")
        }
    }
    return """
float4 $name(float2 p) {
  $valuesShader
  return m3xValue$root;
}
"""
}

/**
 * Registers the graph as one runtime effect. Declare the union of all raw input reads, including
 * interpolation. Intermediate values stay in shader precision until the final premultiplied result.
 */
public fun BackdropEffectScope.fusedShader(
    key: String,
    program: BackdropShaderProgram,
    sampling: BackdropSampling,
    uniforms: RuntimeShader.() -> Unit = {},
): Unit = runtimeShaderEffect(key, program.source, "content", sampling, uniforms)
