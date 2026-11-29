package com.folioplus.fork.spotlight

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal enum class ByokProvider {
    OFF,
    GEMINI,
    OPENAI_COMPATIBLE,
}

internal data class ByokConfig(
    val provider: ByokProvider = ByokProvider.OFF,
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val openAiBaseUrl: String = DEFAULT_OPENAI_BASE_URL,
    val openAiModel: String = DEFAULT_OPENAI_MODEL,
    val systemPrompt: String = "",
    val clipboardQuickChips: Boolean = true,
) {
    fun activeModel(): String = when (provider) {
        ByokProvider.OFF -> ""
        ByokProvider.GEMINI -> geminiModel.trim().ifEmpty { DEFAULT_GEMINI_MODEL }
        ByokProvider.OPENAI_COMPATIBLE -> openAiModel.trim().ifEmpty { DEFAULT_OPENAI_MODEL }
    }

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
        const val DEFAULT_GEMINI_PRO_MODEL = "gemini-2.5-pro"
        const val DEFAULT_OPENAI_BASE_URL = "https://api.openai.com/v1"
        const val DEFAULT_OPENAI_MODEL = "gpt-4o-mini"
    }
}

/** Encryption primitive abstraction enabling hardware Keystore in production and deterministic AES-GCM in JVM tests. */
internal interface ByokCipherBox {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(payload: ByteArray): ByteArray?
}

internal object AndroidKeyStoreCipherBox : ByokCipherBox {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "folio_byok_aes256_gcm_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    @Synchronized
    private fun resetKey() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
        }
    }

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        try {
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        } catch (_: KeyPermanentlyInvalidatedException) {
            resetKey()
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        }
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return ByteBuffer.allocate(1 + iv.size + ciphertext.size)
            .put(iv.size.toByte())
            .put(iv)
            .put(ciphertext)
            .array()
    }

    override fun decrypt(payload: ByteArray): ByteArray? {
        if (payload.size < 2) return null
        val ivLen = payload[0].toInt() and 0xFF
        if (ivLen !in 12..32 || payload.size <= 1 + ivLen) return null
        val iv = payload.copyOfRange(1, 1 + ivLen)
        val ciphertext = payload.copyOfRange(1 + ivLen, payload.size)
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        } catch (_: AEADBadTagException) {
            null
        } catch (_: KeyPermanentlyInvalidatedException) {
            resetKey()
            null
        } catch (_: Throwable) {
            null
        }
    }
}

/**
 * Hardware-backed AndroidKeyStore AES-256-GCM vault & isolated non-secret config store (#Track D1).
 * Keys live strictly inside private `folio_byok_vault` and are NEVER written into `LauncherState`,
 * Backup/Restore JSON, Themes, Diagnostics, or Logcat.
 */
internal object ByokKeyVault {
    private const val VAULT_PREFS = "folio_byok_vault"
    private const val CONFIG_PREFS = "folio_byok_config"

    private const val KEY_PROVIDER = "provider"
    private const val KEY_GEMINI_MODEL = "gemini_model"
    private const val KEY_OPENAI_URL = "openai_base_url"
    private const val KEY_OPENAI_MODEL = "openai_model"
    private const val KEY_SYSTEM_PROMPT = "system_prompt"
    private const val KEY_CLIPBOARD_CHIPS = "clipboard_quick_chips"

    private const val VAULT_KEY_GEMINI = "enc_gemini_key"
    private const val VAULT_KEY_OPENAI = "enc_openai_compat_key"

    val version = MutableStateFlow(0)

    private fun vaultKeyFor(provider: ByokProvider): String? = when (provider) {
        ByokProvider.OFF -> null
        ByokProvider.GEMINI -> VAULT_KEY_GEMINI
        ByokProvider.OPENAI_COMPATIBLE -> VAULT_KEY_OPENAI
    }

    fun loadConfig(context: Context): ByokConfig {
        val p = context.getSharedPreferences(CONFIG_PREFS, Context.MODE_PRIVATE)
        val provider = runCatching {
            ByokProvider.valueOf(p.getString(KEY_PROVIDER, ByokProvider.OFF.name) ?: ByokProvider.OFF.name)
        }.getOrDefault(ByokProvider.OFF)
        return ByokConfig(
            provider = provider,
            geminiModel = p.getString(KEY_GEMINI_MODEL, ByokConfig.DEFAULT_GEMINI_MODEL)
                ?.trim()?.ifEmpty { ByokConfig.DEFAULT_GEMINI_MODEL } ?: ByokConfig.DEFAULT_GEMINI_MODEL,
            openAiBaseUrl = p.getString(KEY_OPENAI_URL, ByokConfig.DEFAULT_OPENAI_BASE_URL)
                ?.trim()?.ifEmpty { ByokConfig.DEFAULT_OPENAI_BASE_URL } ?: ByokConfig.DEFAULT_OPENAI_BASE_URL,
            openAiModel = p.getString(KEY_OPENAI_MODEL, ByokConfig.DEFAULT_OPENAI_MODEL)
                ?.trim()?.ifEmpty { ByokConfig.DEFAULT_OPENAI_MODEL } ?: ByokConfig.DEFAULT_OPENAI_MODEL,
            systemPrompt = p.getString(KEY_SYSTEM_PROMPT, "") ?: "",
            clipboardQuickChips = p.getBoolean(KEY_CLIPBOARD_CHIPS, true),
        )
    }

    fun saveConfig(context: Context, config: ByokConfig) {
        context.getSharedPreferences(CONFIG_PREFS, Context.MODE_PRIVATE).edit {
            putString(KEY_PROVIDER, config.provider.name)
            putString(KEY_GEMINI_MODEL, config.geminiModel.trim().ifEmpty { ByokConfig.DEFAULT_GEMINI_MODEL })
            putString(KEY_OPENAI_URL, config.openAiBaseUrl.trim().ifEmpty { ByokConfig.DEFAULT_OPENAI_BASE_URL })
            putString(KEY_OPENAI_MODEL, config.openAiModel.trim().ifEmpty { ByokConfig.DEFAULT_OPENAI_MODEL })
            putString(KEY_SYSTEM_PROMPT, config.systemPrompt.trim())
            putBoolean(KEY_CLIPBOARD_CHIPS, config.clipboardQuickChips)
        }
        version.value += 1
    }

    fun saveApiKey(
        context: Context,
        provider: ByokProvider,
        rawKey: String,
        cipherBox: ByokCipherBox = AndroidKeyStoreCipherBox,
    ): Boolean {
        val prefKey = vaultKeyFor(provider) ?: return false
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) {
            clearApiKey(context, provider)
            return true
        }
        val encrypted = runCatching {
            val bytes = cipherBox.encrypt(trimmed.toByteArray(StandardCharsets.UTF_8))
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }.getOrNull() ?: return false
        context.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE).edit {
            putString(prefKey, encrypted)
        }
        version.value += 1
        return true
    }

    fun readApiKey(
        context: Context,
        provider: ByokProvider,
        cipherBox: ByokCipherBox = AndroidKeyStoreCipherBox,
    ): String? {
        val prefKey = vaultKeyFor(provider) ?: return null
        val encoded = context.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE).getString(prefKey, null)
            ?.takeIf { it.isNotBlank() } ?: return null
        val payload = runCatching { Base64.decode(encoded, Base64.NO_WRAP) }.getOrNull()
        val plaintext = payload?.let { runCatching { cipherBox.decrypt(it) }.getOrNull() }
        if (plaintext == null) {
            clearApiKey(context, provider)
            return null
        }
        return String(plaintext, StandardCharsets.UTF_8).takeIf { it.isNotBlank() }
    }

    fun hasApiKey(context: Context, provider: ByokProvider): Boolean {
        val prefKey = vaultKeyFor(provider) ?: return false
        val stored = context.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE).getString(prefKey, null)
        return !stored.isNullOrBlank()
    }

    fun clearApiKey(context: Context, provider: ByokProvider) {
        val prefKey = vaultKeyFor(provider) ?: return
        context.getSharedPreferences(VAULT_PREFS, Context.MODE_PRIVATE).edit {
            remove(prefKey)
        }
        version.value += 1
    }
}
