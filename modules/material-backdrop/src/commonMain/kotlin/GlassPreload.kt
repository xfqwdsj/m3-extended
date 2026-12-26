package top.ltfan.m3x.material.backdrop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.ltfan.m3x.backdrop.backdrops.rememberCanvasBackdrop
import top.ltfan.m3x.backdrop.drawBackdrop
import top.ltfan.m3x.backdrop.effects.prepareGlassShaders
import top.ltfan.m3x.backdrop.isRuntimeShaderSupported
import top.ltfan.m3x.backdrop.styledSurface
import top.ltfan.m3x.compose.shape.ContourShape
import top.ltfan.m3x.compose.ui.accessibility.BackgroundTransparencyEnabled
import top.ltfan.m3x.compose.ui.visual.BackdropBlurEnabled
import top.ltfan.m3x.material.backdrop.theme.GlassMaterials

/** Work requested by the application at a rendering root. */
public enum class GlassPreload {
    Disabled,
    Shaders,
    Render,
}

/**
 * Call once in the window's root box. Regular and Clear share the same programs.
 * [GlassPreload.Render] also exercises the built-in and theme boundary programs on this destination
 * after the first frame. The synthetic draw uses a temporary isolated layer and samples no
 * application content.
 */
@Composable
public fun BoxScope.PreloadGlass(level: GlassPreload = GlassPreload.Render) {
    if (
        level == GlassPreload.Disabled ||
            LocalInspectionMode.current ||
            !isRuntimeShaderSupported() ||
            !BackgroundTransparencyEnabled ||
            !BackdropBlurEnabled
    )
        return
    val drawn = remember(level) { CompletableDeferred<Unit>() }
    var render by remember(level) { mutableStateOf(false) }
    LaunchedEffect(level) {
        withContext(Dispatchers.Default) { prepareGlassShaders() }
        if (level == GlassPreload.Render) {
            repeat(2) { withFrameNanos {} }
            render = true
            drawn.await()
            withFrameNanos {}
            render = false
        }
    }
    if (!render) return
    val source = rememberCanvasBackdrop {
        drawRect(Color.Gray, samplingBounds.topLeft, samplingBounds.size)
    }
    Box(Modifier.matchParentSize()) {
        Box(
            Modifier.size(32.dp)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // Discard the result inside this layer, leaving the destination unchanged.
                    drawRect(Color.Black, blendMode = BlendMode.DstOut)
                    drawn.complete(Unit)
                },
        ) {
            Box(
                Modifier.size(16.dp).drawBackdrop(source, { RoundedCornerShape(4.dp) }) {
                    styledSurface(GlassMaterials.RegularSmall.style)
                },
            )
            Box(
                Modifier.size(28.dp).drawBackdrop(source, { PreloadPath }) {
                    styledSurface(GlassMaterials.RegularMedium.style)
                },
            )
            // A non-square panel keeps fully rounded corners on the capsule path.
            val panel = MaterialTheme.shapes.extraLarge
            if (panel is ContourShape) {
                Box(
                    Modifier.size(28.dp, 24.dp).drawBackdrop(source, { panel }) {
                        styledSurface(GlassMaterials.RegularMedium.style)
                    },
                )
            }
        }
    }
}

private val PreloadPath = GenericShape { size, _ ->
    moveTo(size.width * .5f, 0f)
    lineTo(size.width, size.height * .5f)
    lineTo(size.width * .5f, size.height)
    lineTo(0f, size.height * .5f)
    close()
}
