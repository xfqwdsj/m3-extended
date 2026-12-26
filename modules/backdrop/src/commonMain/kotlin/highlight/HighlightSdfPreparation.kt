package top.ltfan.m3x.backdrop.highlight

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.ltfan.m3x.backdrop.internal.BackdropPrimitiveRuntime
import top.ltfan.m3x.backdrop.internal.BoundaryGeometry

internal class HighlightRenderHost(
    override val scope: () -> CoroutineScope,
    val settings: () -> HighlightSdfSettings,
    val precision: () -> HighlightPrecision,
) : BackdropPrimitiveRuntime

/** Owns the work and the complete field for one contour renderer. Calls are confined to Compose. */
internal class HighlightSdfPreparation(private val host: HighlightRenderHost) {
    private data class Key(
        val geometry: BoundaryGeometry,
        val size: Size,
        val singleTilePixelBudget: Int,
        val density: Float,
        val fontScale: Float,
        val layoutDirection: LayoutDirection,
        val maximumWidth: Float,
        val settings: HighlightSdfSettings,
        val divisor: Int,
        val variableWidth: Boolean,
        val opticalArea: IntRect?,
    )

    private var key: Key? = null
    private var generation = 0
    private var revision by mutableIntStateOf(0)
    private var framePassed = true
    private var initialDrawn: CompletableDeferred<Unit>? = null
    private var stableFrames = 0
    private var started = false
    private var job: Job? = null
    private var current: HighlightSdfField? = null
    private var idleBakeCache: HighlightSdfBakeShaderCache? = null

    fun field(
        geometry: BoundaryGeometry,
        size: Size,
        safeSize: IntSize,
        singleTilePixelBudget: Int,
        density: Float,
        fontScale: Float,
        layoutDirection: LayoutDirection,
        maximumWidth: Float,
        divisor: Int,
        variableWidth: Boolean,
        opticalArea: IntRect? = null,
    ): HighlightSdfField? {
        val settings = host.settings()
        val gpuAvailable =
            if (opticalArea != null) supportsOpticalGpuField else highlightGpuSdfAvailable
        if (
            safeSize.width !in 1..16384 ||
                safeSize.height !in 1..16384 ||
                settings.mode == Off ||
                (settings.backend == Gpu && !gpuAvailable) ||
                (settings.mode == Auto &&
                    opticalArea != null &&
                    geometry.continuousBoundary != null) ||
                (settings.mode == Auto && geometry.segmentCount < 24)
        ) {
            reset()
            return null
        }

        val reservedWidth = ceil(maximumWidth / 4f) * 4f
        if (reservedWidth > 4096f) {
            reset()
            return null
        }
        val nextKey =
            Key(
                geometry,
                size,
                singleTilePixelBudget,
                density,
                fontScale,
                layoutDirection,
                reservedWidth,
                settings,
                divisor,
                variableWidth,
                opticalArea,
            )
        if (key != nextKey) {
            reset()
            key = nextKey
        }
        // Reading this snapshot state subscribes the primitive's recording to field commits.
        // Incrementing it after updating current schedules a new recording for that field.
        revision
        val field = current
        if (field != null) initialDrawn?.complete(Unit)
        if (started || job?.isActive == true) return field

        // Only count recordings requested by the application. One retained, idle recording
        // represents no future search work to amortize. The clock separates observations by frame.
        if (settings.mode == Auto && stableFrames < 2) {
            if (framePassed) {
                framePassed = false
                stableFrames++
                job =
                    host.scope().launch {
                        withFrameNanos {}
                        framePassed = true
                    }
            }
            return null
        }

        started = true
        val outputRects =
            if (opticalArea != null) listOf(opticalArea)
            else {
                val outputs =
                    HighlightTiles().apply {
                        prepare(
                            safeSize,
                            singleTilePixelBudget,
                            geometry.contourFreeBounds,
                            reservedWidth,
                        )
                    }
                List(outputs.count) { outputs[it] }
            }
        val target =
            if (opticalArea != null)
                opticalSdfLayout(opticalArea, divisor, settings.mode, geometry.segmentCount)
            else
                HighlightSdfLayout(
                    outputRects,
                    divisor,
                    reservedWidth,
                    variableWidth,
                )
        val initial =
            if (settings.mode == Progressive)
                HighlightSdfLayout(
                    outputRects,
                    divisor * 2,
                    reservedWidth,
                    variableWidth,
                    opticalArea != null,
                )
            else null
        val backend =
            when (settings.backend) {
                Auto -> if (gpuAvailable && target.bandTexels >= 32_768L) Gpu else Cpu
                else -> settings.backend
            }
        val expected = generation
        job =
            host.scope().launch {
                withFrameNanos {}
                if (initial != null) {
                    val drawn = CompletableDeferred<Unit>()
                    initialDrawn = drawn
                    if (prepare(initial, geometry, settings.backend, backend, expected)) {
                        drawn.await()
                        withFrameNanos {}
                    }
                    initialDrawn = null
                }
                prepare(target, geometry, settings.backend, backend, expected)
            }
        return current
    }

    private suspend fun prepare(
        layout: HighlightSdfLayout,
        geometry: BoundaryGeometry,
        preference: HighlightSdfBackend,
        backend: HighlightSdfBackend,
        expected: Int,
    ): Boolean {
        if (expected != generation || !layout.canBake(geometry.segmentCount)) return false
        val gpu =
            if (backend == Gpu) {
                try {
                    // Cancellation can overlap a new generation while hardware work drains.
                    // Only an idle cache may be reused or released by the Compose owner.
                    val cache = idleBakeCache ?: HighlightSdfBakeShaderCache()
                    idleBakeCache = null
                    try {
                        bakeHighlightGpuSdf(layout, geometry, cache)
                    } finally {
                        if (generation == expected) idleBakeCache = cache else cache.close()
                    }
                } catch (failure: RuntimeException) {
                    if (failure is CancellationException) throw failure
                    null
                }
            } else null
        val field =
            gpu
                ?: when {
                    preference == Gpu -> return false
                    layout.optics -> {
                        val pixels =
                            withContext(highlightSdfCpuDispatcher) {
                                bakeOpticalCpuSdf(layout, geometry)
                            }
                        if (generation != expected) return false
                        uploadOpticalSdf(layout, pixels)
                    }
                    // Cap both preparation work and retained texture storage for expensive
                    // outlines.
                    layout.bandTexels * maxOf(geometry.segmentCount, 4) > 16_777_216L ->
                        return false
                    else -> {
                        val pixels =
                            withContext(highlightSdfCpuDispatcher) {
                                bakeHighlightCpuSdf(layout, geometry)
                            }
                        if (generation != expected) return false
                        uploadHighlightSdf(layout, pixels)
                    }
                }
        if (generation != expected) {
            field.close()
            return false
        }
        val previous = current
        current = field
        previous?.close()
        revision++
        return true
    }

    fun release() {
        reset()
        idleBakeCache?.close()
        idleBakeCache = null
    }

    fun reset() {
        if (key == null) return
        generation++
        job?.cancel()
        job = null
        current?.close()
        current = null
        key = null
        stableFrames = 0
        framePassed = true
        initialDrawn = null
        started = false
    }
}

private val highlightSdfCpuDispatcher = Dispatchers.Default.limitedParallelism(2)

private fun HighlightSdfLayout.canBake(segmentCount: Int): Boolean =
    fitsBudget && bandTexels * segmentCount <= 134_217_728L

internal fun opticalSdfLayout(
    area: IntRect,
    divisor: Int,
    mode: HighlightSdfMode,
    segments: Int,
): HighlightSdfLayout {
    fun layout(step: Int) =
        HighlightSdfLayout(listOf(area), step, 0f, variableWidth = false, optics = true)
    // Interpolation across a sharp corner mixes different nearest edges. Preserve exact
    // pixel centers for the default automatic policy whenever the full field fits.
    if (mode == Auto && divisor == HighlightPrecision.Default.sdfResolutionDivisor) {
        val full = layout(1)
        if (full.canBake(segments)) return full
    }
    return layout(divisor)
}
