package top.ltfan.m3x.backdrop

import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

internal actual fun captureReads(): CaptureReads? = PictureReads()

// A parent draw can replay a child without reading any of its state again. Keep the child's
// dependencies across such draws, without extending their lifetime when it leaves composition.
private class PictureReads : CaptureReads {
    private class Key(state: Any, queue: ReferenceQueue<Any>? = null) :
        WeakReference<Any>(state, queue) {
        private val hash = System.identityHashCode(state)

        override fun hashCode(): Int = hash

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            val state = get() ?: return false
            return other is Key && state === other.get()
        }
    }

    private val queue = ReferenceQueue<Any>()
    // Snapshot apply callbacks can run concurrently with drawing.
    private val dependencies = ConcurrentHashMap.newKeySet<Key>()

    override val onRead: (Any) -> Unit = { state ->
        while (true) dependencies.remove(queue.poll() ?: break)
        dependencies.add(Key(state, queue))
    }

    override fun contains(state: Any): Boolean = Key(state) in dependencies
}
