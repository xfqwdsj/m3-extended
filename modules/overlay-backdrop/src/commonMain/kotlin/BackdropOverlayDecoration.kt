package top.ltfan.m3x.overlay.backdrop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import top.ltfan.m3x.backdrop.BackdropLayerHandle
import top.ltfan.m3x.backdrop.LocalBackdrop
import top.ltfan.m3x.backdrop.captureBackdrop
import top.ltfan.m3x.backdrop.captureStackBackdrop
import top.ltfan.m3x.backdrop.interaction.ProvideInteractionLighting
import top.ltfan.m3x.backdrop.rememberOverlayPageBackdrop
import top.ltfan.m3x.backdrop.rememberStackedBackdropLayer
import top.ltfan.m3x.overlay.LocalOverlayHostDecoration
import top.ltfan.m3x.overlay.OverlayHostDecoration
import top.ltfan.m3x.overlay.OverlayLayerDecoration
import top.ltfan.m3x.overlay.OverlayLayerInfo
import top.ltfan.m3x.overlay.OverlayStackDecoration

/** Connects ordered overlay layers to the supplied page source and isolated modal lighting. */
public object BackdropOverlayDecoration : OverlayHostDecoration {
    @Composable
    override fun decorate(
        entries: List<OverlayLayerInfo>,
        hasVisibleLayers: Boolean,
    ): OverlayStackDecoration {
        val source = LocalBackdrop.current
        // Page surfaces read their own source. Hosted entries need the completed page,
        // including siblings such as app bars, exactly once below the first entry.
        val pageBackdrop =
            if (source != null && hasVisibleLayers) rememberOverlayPageBackdrop(source) else null
        // Reuse one display list for the visible page and its capture.
        val pageModifier =
            if (pageBackdrop == null) Modifier
            else Modifier.captureBackdrop(pageBackdrop).graphicsLayer {}
        return OverlayStackDecoration(layers(entries, pageBackdrop), pageModifier)
    }

    @Composable
    override fun layers(entries: List<OverlayLayerInfo>): Map<Any, OverlayLayerDecoration> =
        layers(entries, LocalBackdrop.current)

    @Composable
    private fun layers(
        entries: List<OverlayLayerInfo>,
        pageBackdrop: BackdropLayerHandle?,
    ): Map<Any, OverlayLayerDecoration> {
        val handles = mutableMapOf<Any, BackdropLayerHandle>()
        val result = mutableMapOf<Any, OverlayLayerDecoration>()
        entries
            .sortedBy { it.order }
            .forEach { (val key, val order, val modal) ->
                key(key) {
                    val below = buildList {
                        pageBackdrop?.let { add(it) }
                        entries
                            .filter { it.order < order }
                            .sortedBy { it.order }
                            .forEach { lower ->
                                handles[lower.key]?.let { add(it) }
                            }
                    }
                    val handle = rememberStackedBackdropLayer(below)
                    handles[key] = handle
                    result[key] =
                        object : OverlayLayerDecoration {
                            override val modifier: Modifier = Modifier.captureStackBackdrop(handle)

                            @Composable
                            override fun Content(content: @Composable () -> Unit) {
                                CompositionLocalProvider(
                                    LocalBackdrop provides
                                        if (pageBackdrop != null) handle else null,
                                ) {
                                    ProvideInteractionLighting(
                                        isolate = modal,
                                        content = content,
                                    )
                                }
                            }
                        }
                }
            }
        return result
    }
}

/** Selects Backdrop integration for overlay hosts in this subtree without creating a host. */
@Composable
public fun ProvideBackdropOverlay(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalOverlayHostDecoration provides BackdropOverlayDecoration,
        content = content,
    )
}
