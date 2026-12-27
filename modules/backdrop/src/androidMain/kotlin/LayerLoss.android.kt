package top.ltfan.m3x.backdrop

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalContext

internal actual fun CompositionLocalConsumerModifierNode.observeLayerLoss(
    onLoss: () -> Unit,
): (() -> Unit)? {
    // HWUI can discard display lists while the UI is hidden. Replaying a recording that
    // borrowed its inputs during a previous draw cannot reconstruct the whole graph.
    val app = currentValueOf(LocalContext).applicationContext
    val observer =
        object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) onLoss()
            }

            @Suppress("DeprecatedCallableAddReplaceWith")
            @Deprecated("Android reports memory pressure through onTrimMemory")
            override fun onLowMemory() = onLoss()

            override fun onConfigurationChanged(newConfig: Configuration) = Unit
        }
    app.registerComponentCallbacks(observer)
    return { app.unregisterComponentCallbacks(observer) }
}
