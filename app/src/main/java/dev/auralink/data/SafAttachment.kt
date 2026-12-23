package dev.auralink.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.security.MessageDigest

/** SAF 读取：从 content Uri 取名/大小/SHA-256；超 8 MiB 拒绝；不落盘。 */
object SafAttachment {
    sealed class Result {
        data class Ok(val name: String, val size: Long, val sha256: String) : Result()
        data class Err(val code: String, val message: String?) : Result()
    }

    fun read(context: Context, uri: Uri): Result {
        val resolver = context.contentResolver
        var name = ""
        var declaredSize = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val ni = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (ni >= 0) name = cursor.getString(ni) ?: ""
                    val si = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (si >= 0) declaredSize = cursor.getLong(si)
                }
            }
        }
        if (declaredSize >= 0L && !SafLimits.withinLimit(declaredSize)) {
            return Result.Err("TOO_LARGE", "附件超过 8 MiB")
        }
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        try {
            val stream = resolver.openInputStream(uri) ?: return Result.Err("UNREADABLE", "无法读取所选文件")
            stream.use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    total += n
                    if (!SafLimits.withinLimit(total)) return Result.Err("TOO_LARGE", "附件超过 8 MiB")
                    digest.update(buf, 0, n)
                }
            }
        } catch (e: Exception) {
            return Result.Err("UNREADABLE", e.message)
        }
        val sha = digest.digest().joinToString("") { b -> String.format("%02x", b) }
        val size = if (declaredSize >= 0L) declaredSize else total
        return Result.Ok(SafLimits.safeName(name), size, sha)
    }
}
