package top.ltfan.m3x.backdrop.internal

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import top.ltfan.m3x.backdrop.RuntimeShader
import top.ltfan.m3x.backdrop.effects.MipTile

/** Records a pyramid whose pictures are sampled on the destination canvas during playback. */
internal interface MipReplay {
    /**
     * Records every level of [chain] and packs the levels from [firstLevel] on into [storedRects].
     * Levels below [firstLevel] stay out of the packed picture because no consumer samples them.
     */
    fun record(
        base: GraphicsLayer,
        density: Density,
        direction: LayoutDirection,
        chain: List<IntSize>,
        storedRects: List<MipTile>,
        firstLevel: Int,
        filters: List<RuntimeShader>,
        atlasSize: IntSize,
        drawMatte: DrawScope.() -> Unit,
    ): RecordedMipAtlas
}

internal fun interface RecordedMipAtlas {
    fun bind(shader: RuntimeShader): Shader
}

internal expect fun Canvas.mipReplay(deferred: Boolean): MipReplay?
