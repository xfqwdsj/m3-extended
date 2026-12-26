package top.ltfan.m3x.backdrop

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import top.ltfan.m3x.backdrop.effects.MipLevelSpan
import top.ltfan.m3x.backdrop.effects.SharedRecordings
import top.ltfan.m3x.backdrop.effects.coversSamplingWindow
import top.ltfan.m3x.backdrop.effects.pixelTranslation
import top.ltfan.m3x.backdrop.effects.samplingStride
import top.ltfan.m3x.backdrop.effects.samplingWindow

class SharedSamplingTest {
    @Test
    fun alignedWindowsKeepTheirPhaseAcrossExpansionAndTrimOldHistory() {
        assertEquals(64, samplingStride(4, .25f))
        assertNull(samplingStride(4, .3f))
        val initial = samplingWindow(IntRect(-17, 1, 463, 500), null, 64)
        assertEquals(IntRect(-64, 0, 512, 512), initial)
        val expanded = samplingWindow(IntRect(-75, 24, 461, 518), initial, 64)
        assertEquals(IntRect(-192, 0, 512, 640), expanded)
        assertEquals(expanded, samplingWindow(IntRect(-80, 24, 461, 520), expanded, 64))
        assertEquals(IntRect(0, 0, 64, 64), samplingWindow(IntRect(0, 0, 40, 40), expanded, 64))
    }

    @Test
    fun alternatingGrowthAlwaysContainsTheRequestedTexels() {
        var old: IntRect? = null
        repeat(300) { frame ->
            val x = (frame * 41) % 600 - 320
            val rect = IntRect(x, -frame, x + 277, 142 + frame % 50)
            val next = samplingWindow(rect, old, 32)
            assertEquals(rect, next.intersect(rect))
            assertEquals(0, next.left % 32)
            assertEquals(0, next.top % 32)
            assertEquals(0, next.width % 32)
            assertEquals(0, next.height % 32)
            old = next
        }
    }

    @Test
    fun subregionsRequireMatchingPhaseAndCompleteFilterSupport() {
        val a = IntRect(0, 0, 512, 512)
        val b = IntRect(64, 64, 320, 320)
        val full = MipLevelSpan(0, 4, Rect(32f, 32f, 448f, 448f), IntSize(300, 300))
        val span = MipLevelSpan(1, 4, Rect(80f, 80f, 176f, 176f), IntSize(60, 60))
        assertTrue(coversSamplingWindow(a, full, b, span))
        assertFalse(coversSamplingWindow(a, full, b.translate(IntOffset(1, 0)), span))
        assertFalse(coversSamplingWindow(a, full, IntRect(64, 64, 319, 320), span))
        assertFalse(coversSamplingWindow(a, full, b, span.copy(reads = Rect(1f, 1f, 220f, 220f))))
        assertFalse(coversSamplingWindow(a, full, b, span.copy(last = 5)))
    }

    @Test
    fun layerLifetimeFollowsAllReadersAndFailedBuildsPublishNothing() {
        var released = 0
        val cache = SharedRecordings<Int, Any> { released++ }
        assertFailsWith<IllegalStateException> { cache.acquire(0) { error("failed") } }
        assertEquals(0, cache.size)
        val a = cache.acquire(0) { Any() }
        val b = cache.acquire(0) { error("duplicate") }
        val c = cache.acquire(1) { Any() }
        assertSame(a.value, b.value)
        a.close()
        a.close()
        assertEquals(0, released)
        b.close()
        assertEquals(1, released)
        c.close()
        assertEquals(2, released)
        assertEquals(0, cache.size)
    }

    @Test
    fun onlyIntegerTranslationPreservesTexelCenters() {
        val transform = Matrix()
        transform.translate(-53f, 12f)
        assertEquals(IntOffset(-53, 12), transform.pixelTranslation())
        transform.translate(.5f, 0f)
        assertNull(transform.pixelTranslation())
        transform.reset()
        transform.scale(2f, 1f)
        assertNull(transform.pixelTranslation())
        transform.reset()
        transform[0, 3] = .125f
        assertNull(transform.pixelTranslation())
    }
}
