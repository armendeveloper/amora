package amora.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class ApiKey { ANTHROPIC, ELEVENLABS }

/**
 * API keys, encrypted with an AES-GCM key that never leaves the Android Keystore.
 * Values are cached in memory after the first read.
 */
class KeyVault(context: Context) {

    private val prefs = context.getSharedPreferences("amora_keys", Context.MODE_PRIVATE)
    private val cache = mutableMapOf<ApiKey, String?>()
    private val _version = MutableStateFlow(0)
    /** Bumps whenever a key changes, so screens can refresh. */
    val version: StateFlow<Int> = _version.asStateFlow()

    @Synchronized
    fun get(k: ApiKey): String? = cache.getOrPut(k) {
        prefs.getString(k.name, null)?.let { runCatching { decrypt(it) }.getOrNull() }
    }

    @Synchronized
    fun set(k: ApiKey, value: String?) {
        val clean = value?.trim().orEmpty()
        if (clean.isEmpty()) {
            prefs.edit().remove(k.name).apply()
            cache[k] = null
        } else {
            prefs.edit().putString(k.name, encrypt(clean)).apply()
            cache[k] = clean
        }
        _version.value++
    }

    fun has(k: ApiKey): Boolean = !get(k).isNullOrBlank()

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val sealed = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(sealed, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val bytes = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, bytes, 0, IV_SIZE))
        return String(cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE), Charsets.UTF_8)
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "amora_keys"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
