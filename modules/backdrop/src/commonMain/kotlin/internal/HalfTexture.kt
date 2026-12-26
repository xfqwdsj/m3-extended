package top.ltfan.m3x.backdrop.internal

// Biasing subnormals rounds them at the half-float spacing of 2^-24 before extracting their
// mantissa.
internal fun ByteArray.writeHalf(offset: Int, value: Float) {
    val bits = value.toBits()
    val magnitude = bits and Int.MAX_VALUE
    val half =
        if (magnitude < 0x38800000) {
            (Float.fromBits(magnitude) + .5f).toBits() - 0x3f000000
        } else {
            (magnitude - 0x38000000 + 0xfff + ((magnitude ushr 13) and 1)) ushr 13
        }
    this[offset] = half.toByte()
    this[offset + 1] = ((half ushr 8) or ((bits ushr 24) and 0x80)).toByte()
}
