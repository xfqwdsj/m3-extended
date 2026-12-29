package top.ltfan.m3x.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** Read-only identity and drawing order supplied to a host renderer adapter. */
public data class OverlayLayerInfo(
    public val key: Any,
    public val order: Int,
    public val modal: Boolean,
)

/** Captures and wraps one hosted layer without owning its input or transition. */
public interface OverlayLayerDecoration {
    public val modifier: Modifier

    @Composable public fun Content(content: @Composable () -> Unit)

    public companion object {
        public val None: OverlayLayerDecoration =
            object : OverlayLayerDecoration {
                override val modifier: Modifier = Modifier

                @Composable
                override fun Content(content: @Composable () -> Unit) {
                    content()
                }
            }
    }
}

/** Decorations for the page below the stack and the individual hosted entries. */
public class OverlayStackDecoration(
    public val layers: Map<Any, OverlayLayerDecoration> = emptyMap(),
    public val pageModifier: Modifier = Modifier,
)

/** Builds renderer connections for the complete drawing stack before entries are composed. */
public fun interface OverlayHostDecoration {
    @Composable public fun layers(entries: List<OverlayLayerInfo>): Map<Any, OverlayLayerDecoration>

    /** Connects the page to entries while any panel is entering, visible or exiting. */
    @Composable
    public fun decorate(
        entries: List<OverlayLayerInfo>,
        hasVisibleLayers: Boolean,
    ): OverlayStackDecoration = OverlayStackDecoration(layers(entries))
}

/** Renderer integration selected by the application around its single overlay host. */
public val LocalOverlayHostDecoration: ProvidableCompositionLocal<OverlayHostDecoration> =
    staticCompositionLocalOf {
        OverlayHostDecoration { emptyMap() }
    }
