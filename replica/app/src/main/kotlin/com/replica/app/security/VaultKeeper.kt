package com.replica.app.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/**
 * 保险库（SPEC「其他」）：用 AndroidKeyStore 中"需用户认证"的 AES 密钥加密文本条目。
 *
 * 关键点：主密钥 `setUserAuthenticationRequired(true)` 且有效期 -1（每次使用都要
 * 生物识别/PIN 认证），密钥永不出 TEE；密文（IV+body）存 SharedPreferences，
 * 经 data_extraction_rules 排除出备份。UI 用 BiometricPrompt 拿到认证后的 Cipher
 * 再调用 [encryptWith]/[decryptWith]。
 */
class VaultKeeper(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    /** 生成加密用的 Cipher（已 init、但未认证）；交给 BiometricPrompt 认证后使用。 */
    fun cipherForEncrypt(): Cipher {
        ensureKey()
        return createCipher().also { it.init(Cipher.ENCRYPT_MODE, key()) }
    }

    /** 生成解密用的 Cipher（未认证）；IV 来自密文。 */
    fun cipherForDecrypt(payload: String): Cipher {
        val (iv, _) = splitPayload(payload)
        val cipher = createCipher()
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher
    }

    /** 用已认证 cipher 加密明文，返回 Base64(IV+body)。 */
    fun encryptWith(cipher: Cipher, plain: String): String {
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        return Base64.getEncoder().encodeToString(iv + body)
    }

    /** 用已认证 cipher 解密密文。 */
    fun decryptWith(cipher: Cipher, payload: String): String {
        val (_, body) = splitPayload(payload)
        return String(cipher.doFinal(body), Charsets.UTF_8)
    }

    fun put(label: String, payload: String) {
        prefs.edit().putString(KEY_PREFIX + label, payload).apply()
    }

    fun get(label: String): String? = prefs.getString(KEY_PREFIX + label, null)

    fun labels(): List<String> = prefs.all.keys.filter { it.startsWith(KEY_PREFIX) }.map { it.removePrefix(KEY_PREFIX) }.sorted()

    fun remove(label: String) {
        prefs.edit().remove(KEY_PREFIX + label).apply()
    }

    /** 是否存在可使用生物识别的密钥（设备支持且已 enroll）。 */
    fun hasBiometricKey(): Boolean = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        ks.containsAlias(KEY_ALIAS)
    }.getOrDefault(false)

    private fun key() = runCatching {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.getKey(KEY_ALIAS, null)
    }.getOrThrow()

    private fun ensureKey() {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (ks.containsAlias(KEY_ALIAS)) return
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationValidityDurationSeconds(-1) // 每次使用都需认证
            .setInvalidatedByBiometricEnrollment(true)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply {
            init(spec)
            generateKey()
        }
    }

    private fun createCipher(): Cipher =
        Cipher.getInstance("${KeyProperties.KEY_ALGORITHM_AES}/${KeyProperties.BLOCK_MODE_GCM}/${KeyProperties.ENCRYPTION_PADDING_NONE}")

    companion object {
        /** 纯函数：把 Base64(IV+body) 拆成 (iv, body)，含 Base64。 */
        fun splitPayload(payload: String): Pair<ByteArray, ByteArray> {
            val all = Base64.getDecoder().decode(payload)
            require(all.size > GCM_IV_BYTES) { "密文太短" }
            return all.copyOfRange(0, GCM_IV_BYTES) to all.copyOfRange(GCM_IV_BYTES, all.size)
        }

        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "subplayer_vault_key"
        private const val FILE_NAME = "subplayer_vault"
        private const val KEY_PREFIX = "item_"
    }
}
