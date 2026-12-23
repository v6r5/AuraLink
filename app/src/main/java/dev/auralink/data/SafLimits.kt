package dev.auralink.data

/** SAF 附件限制：体积上限 + 文件名净化（纯逻辑）。 */
object SafLimits {
    const val MAX_BYTES: Long = 8388608L

    fun withinLimit(size: Long): Boolean = size in 0..MAX_BYTES

    fun safeName(raw: String?): String {
        val cleaned = (raw ?: "").trim().map { ch ->
            when {
                ch == 47.toChar() || ch == 92.toChar() -> 95.toChar()
                ch.code < 32 -> 95.toChar()
                else -> ch
            }
        }.joinToString("")
        val base = cleaned.trim(95.toChar()).trim(46.toChar())
        return base.ifBlank { "attachment.bin" }.take(120)
    }
}
