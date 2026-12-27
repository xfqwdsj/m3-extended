package top.ltfan.m3x.backdrop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf

/** Complete rendering defaults evaluated at a receiving modifier's position. */
@Immutable
public data class BackdropRenderDefaults(
    public val render: BackdropRenderScope.() -> Unit = SourceOnly,
    public val insets: () -> BackdropInsets = { BackdropInsets.None },
) {
    public companion object {
        /** An explicit empty declaration: draws the unprocessed source, with no decorations. */
        @Stable public val SourceOnly: BackdropRenderScope.() -> Unit = {}
        @Stable public val Default: BackdropRenderDefaults = BackdropRenderDefaults()
    }
}

public val LocalBackdropRenderDefaults: ProvidableCompositionLocal<BackdropRenderDefaults> =
    compositionLocalOf {
        BackdropRenderDefaults.Default
    }

/** Provides complete rendering defaults for descendant receivers. */
@Composable
public fun ProvideBackdropRenderDefaults(
    defaults: BackdropRenderDefaults,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalBackdropRenderDefaults provides defaults, content = content)
}

/** Replaces specified producers and inherits omitted producers from the parent defaults. */
@Composable
public fun ProvideBackdropRenderDefaults(
    render: BackdropRenderScope.() -> Unit = LocalBackdropRenderDefaults.current.render,
    insets: () -> BackdropInsets = LocalBackdropRenderDefaults.current.insets,
    content: @Composable () -> Unit,
) {
    ProvideBackdropRenderDefaults(BackdropRenderDefaults(render, insets), content)
}

internal val LocalBackdropRenderEpoch: ProvidableCompositionLocal<Int> = compositionLocalOf { 0 }
