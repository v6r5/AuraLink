package dev.auralink.data

import org.json.JSONObject
import java.net.URI

/**
 * 外部应用入口（v0.11.3）—— 纯逻辑层，刻意不 import android.*。
 *
 * 边界（ADR 0009）：只做「引导安装」，不打包 APK、不静默安装、不读对方数据、不注入凭据。
 * 清单（assets/park-release.json）**不内置**：没有真实发布信息时不伪造 URL，界面显示「未配置清单」。
 */
object ParkApps {

    /** 目标应用包名。 */
    const val PACKAGE = "com.hentaipark.hentai_park"

    /** 发布清单资产名（可缺省）。 */
    const val ASSET_NAME = "park-release.json"

    /** FileProvider authority 后缀：applicationId + 该值。 */
    const val PROVIDER_SUFFIX = ".apkinstall"

    /** 下载来源白名单：仅 GitHub Releases 官方下载路径。 */
    const val ALLOWED_HOST = "github.com"
    const val ALLOWED_PATH_PREFIX = "/releases/download/"
}

/** 单一 ABI 的发布物。 */
data class ParkAbi(val abi: String, val url: String, val size: Long, val sha256: String)

/** 发布清单。 */
data class ParkRelease(val version: String, val abis: Map<String, ParkAbi>, val environment: ParkEnvironment? = null)

/** 第二阶段产物：壳装完后自动下载的“环境”包；缺省表示宿主未提供（显式降级，不伪造）。 */
data class ParkEnvironment(
    val url: String,
    val size: Long = 0L,
    val sha256: String? = null,
    val label: String? = null,
    val note: String? = null
)

/** 详情页末段二选一（互斥；默认「原生」即立即使用，不隐含完整版内容）。 */
enum class ParkRootChoice(val key: String, val label: String) {
    USE_NOW("use_now", "原生（立即使用）"),
    FULL("full", "完整版：全部功能");

    companion object {
        val DEFAULT = USE_NOW
        fun byKey(key: String?): ParkRootChoice = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/** 链路阶段：装壳 → 自动下载环境 → 就绪。 */
enum class ParkBootstrapStage(val key: String, val label: String) {
    SHELL("shell", "安装壳"),
    ENVIRONMENT("environment", "下载环境"),
    DONE("done", "就绪");

    companion object {
        /** 纯函数：壳未装 → SHELL；壳已装但环境未就绪 → ENVIRONMENT；否则 DONE。 */
        fun of(shellInstalled: Boolean, environmentReady: Boolean): ParkBootstrapStage = when {
            !shellInstalled -> SHELL
            !environmentReady -> ENVIRONMENT
            else -> DONE
        }
    }
}

/** 四态展示模型；状态只来自真实探测。 */
sealed interface ParkState {
    fun describe(): String

    data object NotInstalled : ParkState {
        override fun describe(): String = "未安装"
    }

    data class Installed(val versionName: String, val versionCode: Long, val sizeBytes: Long) : ParkState {
        override fun describe(): String = buildString {
            append("已安装")
            if (versionName.isNotBlank()) append(" v").append(versionName)
            if (sizeBytes > 0L) append(" · ").append(formatParkSize(sizeBytes))
        }
    }

    data class Downloading(val percent: Int) : ParkState {
        override fun describe(): String = "下载中 " + percent.coerceIn(0, 100) + "%"
    }

    data object Installing : ParkState {
        override fun describe(): String = "安装中…"
    }

    data class Error(val code: String, val message: String? = null) : ParkState {
        override fun describe(): String = message?.takeIf { it.isNotBlank() } ?: "失败（$code）"
    }
}

fun formatParkSize(bytes: Long): String {
    if (bytes <= 0L) return "未知大小"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format("%.1f MB", mb) else (bytes / 1024).toString() + " KB"
}

/** 失败原因码；继承 Exception 以便 Result.failure 携带。 */
sealed class ParkFailure(val code: String, message: String? = null) : Exception(message ?: code) {
    data object ManifestMissing : ParkFailure("MANIFEST_MISSING")
    data object UnsupportedAbi : ParkFailure("UNSUPPORTED_ABI")
    data object SourceNotAllowed : ParkFailure("SOURCE_NOT_ALLOWED")
    data object ChecksumMismatch : ParkFailure("CHECKSUM_MISMATCH")
    data object InsufficientStorage : ParkFailure("INSUFFICIENT_STORAGE")
    data object InstallFailed : ParkFailure("INSTALL_FAILED")
    data object Unknown : ParkFailure("UNKNOWN")

    /** 带人话补充说明的失败。 */
    class Detailed(code: String, message: String) : ParkFailure(code, message)

    companion object {
        /** 「需要先去系统设置授权未知来源」的原因码（UI 据此显示「去授权」）。 */
        const val NeedPermissionCode = "NEED_INSTALL_PERMISSION"
    }
}

/** 解析清单；字段缺失/非法一律抛 ParkFailure，不返回假数据。 */
fun parseRelease(json: String): ParkRelease {
    val root = try {
        JSONObject(json)
    } catch (error: Exception) {
        throw ParkFailure.Detailed("UNKNOWN", "发布清单不是合法 JSON：" + error.message)
    }
    val version = root.optString("version", "")
    if (version.isBlank()) throw ParkFailure.Detailed("UNKNOWN", "发布清单缺少 version")
    val abisObj = root.optJSONObject("abis") ?: throw ParkFailure.Detailed("UNKNOWN", "发布清单缺少 abis")
    val abis = LinkedHashMap<String, ParkAbi>()
    val keys = abisObj.keys()
    while (keys.hasNext()) {
        val abi = keys.next()
        val node = abisObj.optJSONObject(abi) ?: throw ParkFailure.Detailed("UNKNOWN", "abi[" + abi + "] 不是对象")
        val url = node.optString("url", "")
        val size = node.optLong("size", -1L)
        val sha256 = node.optString("sha256", "")
        if (url.isBlank() || size <= 0L || sha256.isBlank()) {
            throw ParkFailure.Detailed("UNKNOWN", "abi[" + abi + "] 缺少 url/size/sha256")
        }
        abis[abi] = ParkAbi(abi = abi, url = url, size = size, sha256 = sha256)
    }
    if (abis.isEmpty()) throw ParkFailure.Detailed("UNKNOWN", "发布清单没有任何可用 ABI")
    // v1.3：环境阶段为可选项；缺省即「宿主未提供」，由 UI 显式降级（不伪造下载地址）。
    val env = parseEnvironment(root.optJSONObject("environment"))
    return ParkRelease(version = version, abis = abis, environment = env)
}

/** 解析可选环境阶段；字段别名回退，缺 url/size 视为未提供（返回 null，不抛）。 */
internal fun parseEnvironment(json: JSONObject?): ParkEnvironment? {
    if (json == null) return null
    val url = json.optString("url", "").ifBlank { json.optString("downloadUrl", "") }
    if (url.isBlank()) return null
    val size = if (json.has("size") && !json.isNull("size")) json.optLong("size", 0L) else 0L
    val sha256 = json.optString("sha256", "").ifBlank { json.optString("hash", "") }.takeIf { it.isNotBlank() }
    val label = json.optString("label", "").ifBlank { json.optString("name", "") }.takeIf { it.isNotBlank() }
    val note = json.optString("note", "").ifBlank { json.optString("description", "") }.takeIf { it.isNotBlank() }
    return ParkEnvironment(url = url, size = size, sha256 = sha256, label = label, note = note)
}

/** 按设备 ABI 顺序取首个清单内发布物；全不支持 → UnsupportedAbi。 */
fun chooseAbi(supportedAbis: List<String>, release: ParkRelease): Result<ParkAbi> {
    for (abi in supportedAbis) {
        release.abis[abi]?.let { return Result.success(it) }
    }
    return Result.failure(ParkFailure.UnsupportedAbi)
}

/** 下载地址白名单：https + host=github.com + path 以 Releases 下载前缀开头。 */
fun isAllowedUrl(url: String): Boolean {
    val uri = try {
        URI(url.trim())
    } catch (error: Exception) {
        return false
    }
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    val host = uri.host ?: return false
    if (!host.equals(ParkApps.ALLOWED_HOST, ignoreCase = true)) return false
    val path = uri.rawPath ?: return false
    return path.contains(ParkApps.ALLOWED_PATH_PREFIX) && path.length > ParkApps.ALLOWED_PATH_PREFIX.length
}

/** sha256 校验：长度非 64 一律不匹配，避免空串相等误判。 */
fun verifySha256(expectedHex: String, actualHex: String): Boolean {
    val expected = expectedHex.trim()
    val actual = actualHex.trim()
    if (expected.length != 64 || actual.length != 64) return false
    return expected.equals(actual, ignoreCase = true)
}

/** 存储预检：可用 ≥ 2×APK 体积；用除法避免 2×size 溢出。 */
fun storageOk(availableBytes: Long, apkSize: Long): Boolean {
    if (apkSize <= 0L) return false
    if (availableBytes <= 0L) return false
    return availableBytes / 2 >= apkSize
}

/** 选择档位的安装计划（纯逻辑）：原生=零附加包；完整版=全部内置包（无清单则不可用）。 */
data class ParkTierPlan(
    val choice: ParkRootChoice,
    val installs: List<String>,
    val unavailableReason: String?
) {
    val installable: Boolean get() = unavailableReason == null
}

object ParkTiers {
    const val NO_MANIFEST = "未配置发布清单"

    /** 按用户要求：原生（立即使用）不装任何附加包；完整版装全部内置包。 */
    fun plan(choice: ParkRootChoice, bundledPacks: List<String>): ParkTierPlan = when (choice) {
        ParkRootChoice.USE_NOW -> ParkTierPlan(choice, emptyList(), null)
        ParkRootChoice.FULL ->
            if (bundledPacks.isEmpty()) ParkTierPlan(choice, emptyList(), NO_MANIFEST)
            else ParkTierPlan(choice, bundledPacks, null)
    }
}
