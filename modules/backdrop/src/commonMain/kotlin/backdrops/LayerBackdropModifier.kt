package top.ltfan.m3x.backdrop.backdrops

import androidx.compose.runtime.CancellationHandle
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.registerOnGlobalLayoutListener
import androidx.compose.ui.node.DelegatableNode.RegistrationHandle
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import top.ltfan.m3x.backdrop.captureReads
import top.ltfan.m3x.backdrop.internal.nestedRenderEffectsMaterialize
import top.ltfan.m3x.backdrop.internal.recordLayer

public fun Modifier.layerBackdrop(backdrop: LayerBackdrop): Modifier =
    this then LayerBackdropElement(backdrop)

private class LayerBackdropElement(val backdrop: LayerBackdrop) :
    ModifierNodeElement<LayerBackdropNode>() {

    override fun create(): LayerBackdropNode {
        return LayerBackdropNode(backdrop)
    }

    override fun update(node: LayerBackdropNode) {
        if (node.backdrop != backdrop) {
            node.backdrop.layerCoordinates = null
            node.backdrop.sourceBounds = null
            node.backdrop.publishInvalidation()
            node.backdrop = backdrop
        }
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "layerBackdrop"
        properties["backdrop"] = backdrop
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LayerBackdropElement) return false

        if (backdrop != other.backdrop) return false

        return true
    }

    override fun hashCode(): Int {
        return backdrop.hashCode()
    }
}

private class LayerBackdropNode(initialBackdrop: LayerBackdrop) :
    DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node() {
    var backdrop = initialBackdrop
        set(value) {
            field = value
            reads = captureReads()
            revisionPending = false
            publishContent = true
        }

    private var reads = captureReads()
    private var publishContent = true
    private var stateObserver: ObserverHandle? = null

    private var pendingFrame: CancellationHandle? = null
    private var revisionPending = false
    private var layoutHandle: RegistrationHandle? = null

    override fun onAttach() {
        if (!nestedRenderEffectsMaterialize) {
            // Skiko can reposition retained child layers without redrawing this capture.
            // Invalidate cached samples before the same frame's consumers start drawing.
            layoutHandle =
                registerOnGlobalLayoutListener(0, 0) {
                    if (!revisionPending) backdrop.publishInvalidation()
                    revisionPending = true
                    invalidateDraw()
                }
        }
        stateObserver = Snapshot.registerApplyObserver { changed, _ ->
            if (changed.any { !BackdropRevisionStates.contains(it) }) {
                publishContent = true
                val dependencies = reads
                if (backdrop.sampled) {
                    // Composition and layer properties can change pixels without a draw read.
                    // Queue the producer before its consumers, after recomposition has applied.
                    if (pendingFrame == null) {
                        pendingFrame =
                            backdrop.frameContext?.scheduleFrameEndCallback {
                                pendingFrame = null
                                if (isAttached && backdrop.sampled && publishContent) {
                                    invalidateDraw()
                                    if (!revisionPending) backdrop.invalidateSampling()
                                    revisionPending = true
                                }
                            }
                    }
                } else if (
                    dependencies != null &&
                        changed.any { it in dependencies && !BackdropRevisionStates.contains(it) }
                ) {
                    backdrop.publishInvalidation()
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val dependencies = reads
        if (dependencies == null) drawContent()
        else Snapshot.observe(dependencies.onRead) { drawContent() }
        recordLayer(backdrop.recordingLayer) { backdrop.onDraw(this@draw) }
        backdrop.finishRecording()
        if (!publishContent && !revisionPending) return
        val recorded = backdrop.graphicsLayer.size
        val bounds = Rect(0f, 0f, recorded.width.toFloat(), recorded.height.toFloat())
        if (backdrop.sourceBounds != bounds) backdrop.sourceBounds = bounds
        publishContent = false
        // A second notification would queue the consumer ahead of the next capture.
        if (!revisionPending) backdrop.publishRecording()
        revisionPending = false
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            backdrop.layerCoordinates = coordinates
            // The coordinate object is stable while its mapped position and transform can change.
            backdrop.publishInvalidation()
        }
    }

    override fun onDetach() {
        layoutHandle?.unregister()
        layoutHandle = null
        revisionPending = false
        pendingFrame?.cancel()
        pendingFrame = null
        stateObserver?.dispose()
        stateObserver = null
        publishContent = true
        backdrop.layerCoordinates = null
        backdrop.sourceBounds = null
        backdrop.publishInvalidation()
    }
}
