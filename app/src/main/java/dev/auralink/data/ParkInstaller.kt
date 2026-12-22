package dev.auralink.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.security.MessageDigest
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 外部应用入口（v0.11.3）—— Android 侧：状态探测 / 下载校验 / 交系统安装器。
 *
 * 只做引导：不静默安装、不读对方数据、不注入凭据（ADR 0009）。
 */
class ParkInstaller(private val appContext: Context) {

    private val http = OkHttpClient()

    /** 四态探测：只有 PackageManager 报告包存在才算已安装。 */
    fun stateOf(context: Context = appContext): ParkState {
        val pm = context.packageManager
        pm.getLaunchIntentForPackage(ParkApps.PACKAGE) ?: return ParkState.NotInstalled
        val info = try {
            pm.getPackageInfo(ParkApps.PACKAGE, 0)
        } catch (error: PackageManager.NameNotFoundException) {
            return ParkState.NotInstalled
        }
        val sizeBytes = try {
            File(pm.getApplicationInfo(ParkApps.PACKAGE, 0).sourceDir).length()
        } catch (error: Exception) {
            0L
        }
        return ParkState.Installed(
            versionName = info.versionName ?: "",
            versionCode = PackageInfoCompat.getLongVersionCode(info),
            sizeBytes = sizeBytes
        )
    }

    /**
     * 下载对应 ABI 的 APK 到 cacheDir/park/，边写边算 SHA-256，完成必须校验通过。
     * 非白名单 URL 不发请求；空间不足不开始；校验失败删文件。
     */
    fun download(context: Context, abi: ParkAbi, onProgress: (Int) -> Unit): File {
        if (!isAllowedUrl(abi.url)) throw ParkFailure.SourceNotAllowed
        val dir = File(context.cacheDir, "park").apply { mkdirs() }
        val target = File(dir, apkFileName(abi.url))
        val available = try {
            StatFs(dir.path).availableBytes
        } catch (error: Exception) {
            -1L
        }
        if (available >= 0L && !storageOk(available, abi.size)) throw ParkFailure.InsufficientStorage
        if (target.exists()) target.delete()

        val digest = MessageDigest.getInstance("SHA-256")
        try {
            val request = Request.Builder().url(abi.url).get().build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw ParkFailure.Detailed("INSTALL_FAILED", "服务器返回 HTTP " + response.code)
                }
                val body = response.body ?: throw ParkFailure.Detailed("INSTALL_FAILED", "响应为空")
                val total = if (body.contentLength() > 0L) body.contentLength() else abi.size
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var written = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            written += read
                            if (total > 0L) onProgress(((written * 100) / total).toInt().coerceIn(0, 100))
                        }
                        output.flush()
                    }
                }
            }
        } catch (error: ParkFailure) {
            target.delete()
            throw error
        } catch (error: Exception) {
            target.delete()
            throw ParkFailure.Detailed("INSTALL_FAILED", error.message ?: "下载失败")
        }

        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!verifySha256(abi.sha256, actual)) {
            target.delete()
            throw ParkFailure.ChecksumMismatch
        }
        onProgress(100)
        return target
    }

    /**
     * 环境包下载（第二阶段）：URL 白名单、空间预检、可选 SHA-256 校验。
     * 失败删文件并抛 ParkFailure；不伪造成功。
     */
    fun downloadEnvironment(context: Context, env: ParkEnvironment, onProgress: (Int) -> Unit): File {
        if (!isAllowedUrl(env.url)) throw ParkFailure.SourceNotAllowed
        val dir = File(context.cacheDir, "park").apply { mkdirs() }
        val target = File(dir, "env-" + apkFileName(env.url))
        val available = try { StatFs(dir.path).availableBytes } catch (error: Exception) { -1L }
        if (available >= 0L && env.size > 0L && !storageOk(available, env.size)) throw ParkFailure.InsufficientStorage
        if (target.exists()) target.delete()
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            val request = Request.Builder().url(env.url).get().build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw ParkFailure.Detailed("INSTALL_FAILED", "环境包 HTTP " + response.code)
                val body = response.body ?: throw ParkFailure.Detailed("INSTALL_FAILED", "环境包响应为空")
                val total = if (body.contentLength() > 0L) body.contentLength() else env.size
                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var written = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            written += read
                            if (total > 0L) onProgress(((written * 100) / total).toInt().coerceIn(0, 100))
                        }
                        output.flush()
                    }
                }
            }
        } catch (error: ParkFailure) { target.delete(); throw error }
        catch (error: Exception) { target.delete(); throw ParkFailure.Detailed("INSTALL_FAILED", error.message ?: "环境下载失败") }
        val expected = env.sha256
        if (!expected.isNullOrBlank()) {
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!verifySha256(expected, actual)) { target.delete(); throw ParkFailure.ChecksumMismatch }
        }
        onProgress(100)
        return target
    }

    /** 已安装则按包名拉起；未安装返回 false，不抛。 */
    fun launch(context: Context = appContext): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(ParkApps.PACKAGE) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (error: Exception) {
            false
        }
    }

    /** 未知来源安装授权页（带 package: URI）。 */
    fun requestInstallPermissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            .setData(Uri.parse("package:" + context.packageName))

    fun canRequestPackageInstalls(context: Context = appContext): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.packageManager.canRequestPackageInstalls() else true

    /** 用 ACTION_VIEW 交系统安装器（FileProvider 授临时读权限）。 */
    fun install(context: Context, apk: File, onResult: (Boolean, String?) -> Unit) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                context.packageName + ParkApps.PROVIDER_SUFFIX,
                apk
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            onResult(true, "已交给系统安装器")
        } catch (error: Exception) {
            onResult(false, error.message ?: "无法启动系统安装器")
        }
    }

    /** 卸载只发 ACTION_DELETE，交系统卸载器执行。 */
    fun uninstallIntent(context: Context): Intent =
        Intent(Intent.ACTION_DELETE).setData(Uri.parse("package:" + ParkApps.PACKAGE))

    /** 读取内置清单；缺失时抛 ManifestMissing（界面显示「未配置清单」，不伪造 URL）。 */
    fun readManifest(context: Context = appContext): ParkRelease {
        val text = try {
            context.assets.open(ParkApps.ASSET_NAME).bufferedReader().use { it.readText() }
        } catch (error: Exception) {
            throw ParkFailure.ManifestMissing
        }
        return parseRelease(text)
    }

    fun hasManifest(context: Context = appContext): Boolean =
        try {
            context.assets.open(ParkApps.ASSET_NAME).close()
            true
        } catch (error: Exception) {
            false
        }

    private fun apkFileName(url: String): String {
        val name = url.substringAfterLast('/').substringBefore('?')
        return name.ifBlank { "park-" + System.currentTimeMillis() + ".apk" }
    }
}
