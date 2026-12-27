package top.ltfan.m3x.backdrop

import androidx.compose.ui.node.CompositionLocalConsumerModifierNode

internal actual fun CompositionLocalConsumerModifierNode.observeLayerLoss(
    onLoss: () -> Unit,
): (() -> Unit)? = null
