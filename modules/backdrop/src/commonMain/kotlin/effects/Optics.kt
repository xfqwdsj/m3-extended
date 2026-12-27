package top.ltfan.m3x.backdrop.effects

import androidx.compose.ui.unit.dp
import top.ltfan.m3x.backdrop.BackdropBlur
import top.ltfan.m3x.backdrop.BackdropBlurFill
import top.ltfan.m3x.backdrop.BackdropEdgeBleed
import top.ltfan.m3x.backdrop.BackdropFace
import top.ltfan.m3x.backdrop.BackdropImage
import top.ltfan.m3x.backdrop.BackdropImageScope
import top.ltfan.m3x.backdrop.BackdropLens
import top.ltfan.m3x.backdrop.BackdropRenderDsl
import top.ltfan.m3x.backdrop.isRuntimeShaderSupported

/**
 * Samples [input] as a glass surface. In each ordered run, blur, lens, blur fill, face and edge
 * bleed share one source. Repeating a stage or moving backwards starts a new run on the preceding
 * result. Separate blocks also preserve intermediate images for export or reuse.
 *
 * [finish] completes the last run with coverage and decorations, replacing the destination. Without
 * runtime shaders each run retains its uniform blur or, for a standalone fill, its radius. A finish
 * requires runtime shaders.
 */
public fun BackdropImageScope.optics(
    input: BackdropImage = current,
    finish: BackdropGlassFinish? = null,
    block: BackdropOpticsScope.() -> Unit,
) {
    checkImage(input)
    val scope = BackdropOpticsScope(this, input)
    scope.block()
    scope.complete(finish)
}

/** Ordered optical sampling stages. Distances in the supplied configurations are in dp. */
@BackdropRenderDsl
public class BackdropOpticsScope
internal constructor(
    private val target: BackdropImageScope,
    private var source: BackdropImage,
) {
    private enum class Stage {
        Blur,
        Lens,
        BlurFill,
        Face,
        EdgeBleed,
    }

    private var last: Stage? = null
    private var blur = sharp
    private var lens = BackdropLens.None
    private var fill = BackdropBlurFill.None
    private var face = BackdropFace.None
    private var edge = BackdropEdgeBleed.None

    public fun blur(config: BackdropBlur.Uniform) {
        advance(Stage.Blur)
        blur = config
    }

    public fun lens(config: BackdropLens) {
        if (config == BackdropLens.None) return
        advance(Stage.Lens)
        lens = config
    }

    public fun blurFill(config: BackdropBlurFill) {
        if (config == BackdropBlurFill.None) return
        advance(Stage.BlurFill)
        fill = config
    }

    public fun face(config: BackdropFace) {
        if (config == BackdropFace.None) return
        advance(Stage.Face)
        face = config
    }

    public fun edgeBleed(config: BackdropEdgeBleed) {
        if (config == BackdropEdgeBleed.None) return
        advance(Stage.EdgeBleed)
        edge = config
    }

    private fun advance(stage: Stage) {
        val previous = last
        if (previous != null && previous >= stage) {
            complete(null)
            source = target.current
            blur = sharp
            lens = BackdropLens.None
            fill = BackdropBlurFill.None
            face = BackdropFace.None
            edge = BackdropEdgeBleed.None
        }
        last = stage
    }

    internal fun complete(finish: BackdropGlassFinish?) {
        if (last == null && finish == null) return
        val fallback = !isRuntimeShaderSupported()
        if (fallback) target.replace(source)
        val radius = if (fallback && blur === sharp) fill.radius else blur.radius
        target.mipOptics(
            input = source,
            blurRadius = radius.value * target.density.density,
            edgeTreatment = blur.edgeTreatment,
            downsample = blur.downsample,
            lens = lens,
            blurFill = fill,
            face = face,
            edgeBleed = edge,
            finish = finish,
        )
    }
}

private val sharp = BackdropBlur.Uniform(0.dp)
