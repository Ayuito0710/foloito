package com.mccal.folio

import android.content.Context
import com.folioplus.fork.spotlight.ByokCipherBox
import com.folioplus.fork.spotlight.ByokClient
import com.folioplus.fork.spotlight.ByokConfig
import com.folioplus.fork.spotlight.ByokKeyVault
import com.folioplus.fork.spotlight.ByokOpenAiLine
import com.folioplus.fork.spotlight.ByokProvider
import com.folioplus.fork.spotlight.SpotlightByokPolicy
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ByokClientTest {
    private lateinit var context: Context

    private class JvmAesGcmCipherBox : ByokCipherBox {
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        private val rng = SecureRandom()

        override fun encrypt(plaintext: ByteArray): ByteArray {
            val iv = ByteArray(12).also(rng::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val out = cipher.doFinal(plaintext)
            return ByteBuffer.allocate(1 + iv.size + out.size)
                .put(iv.size.toByte())
                .put(iv)
                .put(out)
                .array()
        }

        override fun decrypt(payload: ByteArray): ByteArray? {
            if (payload.size < 14) return null
            val ivLen = payload[0].toInt() and 0xFF
            if (payload.size <= 1 + ivLen) return null
            val iv = payload.copyOfRange(1, 1 + ivLen)
            val body = payload.copyOfRange(1 + ivLen, payload.size)
            return runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                cipher.doFinal(body)
            }.getOrNull()
        }
    }

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("folio_byok_vault", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("folio_byok_config", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(SettingKeys.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `sse parsers handle gemini and openai streams and reject noise safely`() {
        val geminiLine = """data: {"candidates":[{"content":{"parts":[{"text":"Hello "},{"text":"World"}]}}]}"""
        assertEquals(listOf("Hello ", "World"), ByokClient.parseGeminiSseLine(geminiLine))
        assertTrue(ByokClient.parseGeminiSseLine("event: ping").isEmpty())
        assertTrue(ByokClient.parseGeminiSseLine("data: [DONE]").isEmpty())
        assertTrue(ByokClient.parseGeminiSseLine("data: {broken").isEmpty())

        val openAiDelta = """data: {"choices":[{"delta":{"content":"Stream chunk"}}]}"""
        assertEquals(ByokOpenAiLine.Delta("Stream chunk"), ByokClient.parseOpenAiSseLine(openAiDelta))
        assertEquals(ByokOpenAiLine.Done, ByokClient.parseOpenAiSseLine("data: [DONE]"))
        assertEquals(
            ByokOpenAiLine.Ignore,
            ByokClient.parseOpenAiSseLine("""data: {"choices":[{"delta":{"role":"assistant"}}]}"""),
        )
        assertEquals(ByokOpenAiLine.Ignore, ByokClient.parseOpenAiSseLine("data: not-json"))
    }

    @Test
    fun `endpoint normalization enforces https and builds valid request payloads`() {
        assertNull(ByokClient.normalizeOpenAiEndpoint(""))
        assertNull(ByokClient.normalizeOpenAiEndpoint("http://localhost:11434/v1"))
        assertNull(ByokClient.normalizeOpenAiEndpoint("https://user:pass@api.openai.com/v1"))
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            ByokClient.normalizeOpenAiEndpoint("https://openrouter.ai/api/v1/"),
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            ByokClient.normalizeOpenAiEndpoint("https://api.openai.com/v1/chat/completions"),
        )

        val geminiUrl = ByokClient.buildGeminiUrl(ByokConfig.DEFAULT_GEMINI_MODEL)
        assertTrue(geminiUrl.startsWith("https://generativelanguage.googleapis.com/"))
        assertFalse(geminiUrl.contains("key="))

        val body = JSONObject(ByokClient.buildOpenAiRequestBody("gpt-4o-mini", "Explain", "Be brief", 32))
        assertEquals("gpt-4o-mini", body.getString("model"))
        assertTrue(body.getBoolean("stream"))
        assertEquals(32, body.getInt("max_tokens"))
        assertEquals(2, body.getJSONArray("messages").length())

        assertEquals("weather", SpotlightByokPolicy.stripQuestionPrefix("? weather"))
        assertNull(SpotlightByokPolicy.stripQuestionPrefix("weather"))
    }

    @Test
    fun `vault encrypts keys with aes gcm and never leaks secrets to launcher prefs or backups`() {
        val secret = "AIzaTestSecretKeyForUnitVerificationOnly99"
        val cipherBox = JvmAesGcmCipherBox()

        assertTrue(ByokKeyVault.saveApiKey(context, ByokProvider.GEMINI, secret, cipherBox))
        assertTrue(ByokKeyVault.hasApiKey(context, ByokProvider.GEMINI))
        assertEquals(secret, ByokKeyVault.readApiKey(context, ByokProvider.GEMINI, cipherBox))

        val rawVault = context.getSharedPreferences("folio_byok_vault", Context.MODE_PRIVATE).all
        assertFalse(rawVault.values.joinToString().contains(secret))

        // Tampering with ciphertext wipes compromised key and returns null
        context.getSharedPreferences("folio_byok_vault", Context.MODE_PRIVATE)
            .edit().putString("enc_gemini_key", "AAAA_corrupt_ciphertext").commit()
        assertNull(ByokKeyVault.readApiKey(context, ByokProvider.GEMINI, cipherBox))
        assertFalse(ByokKeyVault.hasApiKey(context, ByokProvider.GEMINI))

        // Re-save and verify LauncherState backup, Theme JSON, and main folio prefs never contain BYOK secrets
        assertTrue(ByokKeyVault.saveApiKey(context, ByokProvider.OPENAI_COMPATIBLE, secret, cipherBox))
        val backupJson = encodeLayoutBackup(LauncherState(), emptyList(), "test-scope", null)
        val themeJson = FolioTheme.of(LauncherState(), "AuditTheme").toJson().toString()
        val mainPrefs = context.getSharedPreferences(SettingKeys.PREFS, Context.MODE_PRIVATE).all.toString()

        assertFalse(backupJson.contains(secret))
        assertFalse(backupJson.contains("folio_byok"))
        assertFalse(themeJson.contains(secret))
        assertFalse(mainPrefs.contains(secret))
        assertNotNull(SpotlightByokPolicy.usableClipboardText("Hello Clipboard"))
        assertNull(SpotlightByokPolicy.usableClipboardText("hi"))
    }
}
