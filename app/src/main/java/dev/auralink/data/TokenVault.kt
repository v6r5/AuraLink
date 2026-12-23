package dev.auralink.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Android Keystore 中的设备 token 加解密入口（G-24 / A8 / O3）。
 *
 * - 密钥别名 `auralink_token_vault_v1`，AES-256-GCM，随机 IV，密钥不可导出；
 * - 不申请任何生物/锁屏认证，保证后台重连可用；
 * - Keystore 不可用（模拟器/异常设备）时 [available] 为 false，由 HostStore 降级为内存态并显式提示。
 */
class TokenVault(context: Context) {
    private val appContext = context.applicationContext

    val available: Boolean
        get() = try {
            getOrCreateKey()
            true
        } catch (e: Exception) {
            // 曾经用 runCatching 静默吞掉原因，界面只能看到「安全存储不可用」而无法定位。
            // 这里只记异常类型与消息，不打印任何 token 内容。
            Log.w(LOG_TAG, "Keystore 不可用，token 降级为内存态：" + e.javaClass.simpleName + ": " + e.message, e)
            false
        }

    fun seal(plaintext: String): String = TokenCipher.encrypt(plaintext, getOrCreateKey())

    fun open(sealed: String): String? = runCatching { TokenCipher.decrypt(sealed, getOrCreateKey()) }.getOrNull()

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val LOG_TAG = "TokenVault"
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "auralink_token_vault_v1"
    }
}
