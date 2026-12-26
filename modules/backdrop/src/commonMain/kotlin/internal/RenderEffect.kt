package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RenderEffect
import top.ltfan.m3x.backdrop.RuntimeShader

/** Whether custom sampled stages require a recorded predecessor instead of native composition. */
internal expect val requiresSampledEffectInputImage: Boolean

/** Whether a render effect on a nested layer is materialized before an ancestor samples it. */
internal expect val nestedRenderEffectsMaterialize: Boolean

internal expect fun RenderEffect?.chain(other: RenderEffect): RenderEffect

internal expect fun createRuntimeShaderEffect(
    runtimeShader: RuntimeShader,
    uniformShaderName: String,
    inputBounds: Rect? = null,
    outputBounds: Rect? = null,
    exactBounds: Boolean = false,
): RenderEffect

internal expect fun createColorFilterEffect(
    renderEffect: RenderEffect? = null,
    colorFilter: ColorFilter,
): RenderEffect
