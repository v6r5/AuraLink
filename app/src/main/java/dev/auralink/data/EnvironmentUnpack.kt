package dev.auralink.data

import java.io.File
import java.util.zip.ZipInputStream

/** 环境包解包纯逻辑：解到 targetDir，拒绝空名/绝对/盘符/反斜杠/.. 越级，超限整体失败并清理。 */
object EnvironmentUnpack {
    const val MAX_TOTAL_BYTES: Long = 2147483648L

    fun sanitizeEntry(name: String): String? {
        if (name.isBlank()) return null
        if (name.any { it == 92.toChar() }) return null
        if (name.startsWith("/") || name.startsWith("~")) return null
        val first = name.substringBefore(47.toChar())
        if (first.length >= 2 && first[1] == 58.toChar()) return null
        val parts = name.split(47.toChar()).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        if (parts.any { it == ".." || it == "." }) return null
        return parts.joinToString("/")
    }

    fun unpack(zip: File, targetDir: File) {
        if (!zip.isFile) throw ParkFailure.Detailed("INSTALL_FAILED", "环境包不存在")
        if (targetDir.exists()) targetDir.deleteRecursively()
        if (!targetDir.mkdirs()) throw ParkFailure.Detailed("INSTALL_FAILED", "无法创建目标目录")
        var total = 0L
        try {
            ZipInputStream(zip.inputStream().buffered()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val rel = sanitizeEntry(entry.name) ?: throw ParkFailure.Detailed("INSTALL_FAILED", "环境包含非法条目：" + entry.name)
                    val out = File(targetDir, rel)
                    if (entry.isDirectory) { out.mkdirs(); continue }
                    out.parentFile?.mkdirs()
                    out.outputStream().use { os ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = zis.read(buf)
                            if (n == -1) break
                            total += n
                            if (total > MAX_TOTAL_BYTES) throw ParkFailure.Detailed("INSTALL_FAILED", "环境包解压超过体积上限")
                            os.write(buf, 0, n)
                        }
                        os.flush()
                    }
                }
            }
        } catch (error: ParkFailure) {
            targetDir.deleteRecursively(); throw error
        } catch (error: Exception) {
            targetDir.deleteRecursively(); throw ParkFailure.Detailed("INSTALL_FAILED", error.message ?: "环境包解压失败")
        }
    }
}
