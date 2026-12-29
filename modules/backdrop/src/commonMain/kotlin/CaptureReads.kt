package top.ltfan.m3x.backdrop

/** Tracks draw dependencies across recordings of independently retained descendants. */
internal interface CaptureReads {
    val onRead: (Any) -> Unit

    operator fun contains(state: Any): Boolean
}

internal expect fun captureReads(): CaptureReads?
