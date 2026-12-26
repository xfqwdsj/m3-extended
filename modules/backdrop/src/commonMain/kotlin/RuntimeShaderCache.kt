package top.ltfan.m3x.backdrop

import org.intellij.lang.annotations.Language

public sealed interface RuntimeShaderCache {

    /**
     * Reuses the shader for this key and source in the current cache. A source change replaces it.
     */
    public fun obtainRuntimeShader(key: String, @Language("AGSL") string: String): RuntimeShader
}

internal class RuntimeShaderCacheImpl : RuntimeShaderCache {

    private class Entry(@Language("AGSL") val source: String, val shader: RuntimeShader)

    private val runtimeShaders = mutableMapOf<String, Entry>()

    override fun obtainRuntimeShader(key: String, @Language("AGSL") string: String): RuntimeShader =
        obtain(key, string) { RuntimeShader(string) }

    fun obtainRuntimeShader(key: String, program: BuiltinRuntimeShader): RuntimeShader =
        obtain(key, program.source) { program.create() }

    private inline fun obtain(
        key: String,
        @Language("AGSL") source: String,
        create: () -> RuntimeShader,
    ): RuntimeShader {
        val cached = runtimeShaders[key]
        if (cached != null && cached.source == source) return cached.shader
        return create().also { runtimeShaders[key] = Entry(source, it) }
    }

    fun clear() {
        runtimeShaders.clear()
    }
}

/** Keeps owner-local instances whose keys fully identify the generated source. */
internal class RuntimeShaderVariantCache<K : Any> {
    private val shaders = mutableMapOf<K, RuntimeShader>()

    inline fun obtain(key: K, source: () -> String): RuntimeShader =
        shaders.getOrPut(key) { RuntimeShader(source()) }

    fun clear() {
        shaders.clear()
    }
}

/** Retains source variants across tiles without sharing their mutable uniforms. */
internal class BuiltinShaderProgramCache<K : Any>(private val limit: Int) {
    private val programs = LinkedHashMap<K, BuiltinRuntimeShader>()

    init {
        require(limit > 0)
    }

    inline fun obtain(key: K, source: () -> String): BuiltinRuntimeShader {
        val program = programs.remove(key) ?: BuiltinRuntimeShader(source())
        programs[key] = program
        if (programs.size > limit) programs.remove(programs.keys.first())
        return program
    }

    fun clear() = programs.clear()
}
