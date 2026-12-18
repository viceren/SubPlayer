package com.replica.app.security

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.replica.core.subtitle.ApiKeyStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 用户自备的 provider key 存储（复刻文档第 5、15 节）：一律加密，不进 Room、不进日志。
 * 加密用 AndroidKeyStore 里的 AES/GCM 主密钥（不实现密钥库托管，密钥永不出 TEE），
 * 备份时按 data_extraction_rules 排除。
 *
 * 说明：这里没有引入 androidx.security:security-crypto（该坐标在当前依赖源不可用），
 * 直接用平台 KeyStore API，依赖更少、语义更可控。
 */
class EncryptedApiKeyStore(context: Context) : ApiKeyStore {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    override suspend fun get(providerId: String): String? {
        val payload = prefs.getString(keyFor(providerId), null) ?: return null
        return runCatching { decrypt(payload) }.getOrNull()
    }

    override suspend fun put(providerId: String, key: String) {
        // 空值（匿名凭据 / 清除）不需要加密：直接移除，避免对空明文做 GCM 初始化
        if (key.isEmpty()) {
            prefs.edit().remove(keyFor(providerId)).apply()
            return
        }
        prefs.edit().putString(keyFor(providerId), encrypt(key)).apply()
    }

    private fun encrypt(plain: String): String {
        // 不能传显式 IV：AndroidKeyStore 的 AES/GCM 默认 setRandomizedEncryptionRequired=true，
        // 调用方自带 IV 会在 init 时抛 InvalidAlgorithmParameterException（真机存 key 必挂）。
        // 让 Keystore 生成随机 IV，再把 cipher.iv 一起存进密文。
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + body, Base64.NO_WRAP)
    }

    private fun decrypt(payload: String): String {
        val bytes = Base64.decode(payload, Base64.NO_WRAP)
        require(bytes.size > IV_SIZE) { "密文过短" }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(128, bytes.copyOfRange(0, IV_SIZE)))
        }
        return String(cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE), Charsets.UTF_8)
    }

    private fun masterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun keyFor(providerId: String): String = PREFIX + providerId

    private companion object {
        const val FILE_NAME = "subtitle_provider_keys"
        const val PREFIX = "key_"
        const val KEY_ALIAS = "subplayer_master_key"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
