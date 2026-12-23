package dev.auralink.data

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 设备 token 加解密（AES-256-GCM，随机 IV）。
 * 纯 JVM 可测；密钥由 [TokenVault] 从 Android Keystore 提供（不落盘、不可导出）。
 * 密文格式：`enc:v1:<Base64(IV(12B) || ciphertext+tag)>`。
 * 老版本明文 token 不带前缀，由 HostStore 在首次读取时迁移为密文。
 */
object TokenCipher {
    const val PREFIX = "enc:v1:"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun isSealed(value: String): Boolean = value.startsWith(PREFIX)

    fun encrypt(plaintext: String, key: SecretKey): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // 不传 IV：AndroidKeyStore 的密钥默认 randomizedEncryptionRequired=true，
        // 调用方自带 IV 会抛 InvalidAlgorithmParameterException（Z-06 根因）。
        // 由底层生成 12B 随机 IV，再随密文一起保存；解密时仍用保存的 IV。
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return PREFIX + Base64.getEncoder().encodeToString(combined)
    }

    /** 解密失败（格式错误、密钥不对、密文被篡改）返回 null，不抛出。 */
    fun decrypt(sealed: String, key: SecretKey): String? {
        if (!isSealed(sealed)) return null
        return try {
            val combined = Base64.getDecoder().decode(sealed.removePrefix(PREFIX))
            if (combined.size <= IV_BYTES) return null
            val iv = combined.copyOfRange(0, IV_BYTES)
            val ciphertext = combined.copyOfRange(IV_BYTES, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }
}
