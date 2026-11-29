package com.folioplus.fork.spotlight

import android.os.SystemClock
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.net.ssl.HttpsURLConnection

internal enum class ByokRole {
    USER,
    ASSISTANT,
}

@Immutable
internal data class ByokTurn(
    val role: ByokRole,
    val text: String,
)

internal enum class ByokErrorKind {
    MISSING_KEY,
    INVALID_KEY,
    INVALID_MODEL_OR_URL,
    RATE_LIMITED,
    SERVER_ERROR,
    NETWORK_ERROR,
    INVALID_RESPONSE,
}

internal sealed interface ByokStreamEvent {
    data class Token(val text: String) : ByokStreamEvent
    data object Done : ByokStreamEvent
    data class Error(val kind: ByokErrorKind, val detail: String? = null) : ByokStreamEvent
}

internal sealed interface ByokOpenAiLine {
    data class Delta(val text: String) : ByokOpenAiLine
    data object Done : ByokOpenAiLine
    data object Ignore : ByokOpenAiLine
}

internal sealed interface ByokTestResult {
    data class Success(val latencyMs: Long) : ByokTestResult
    data class Failure(val kind: ByokErrorKind, val detail: String? = null) : ByokTestResult
}

/**
 * Zero-dependency HTTPS SSE streaming BYOK client for Google Gemini & OpenAI-Compatible endpoints (#Track D2).
 * Built strictly on `HttpsURLConnection` + `org.json`; adheres to HTTPS-only policy (`instanceFollowRedirects = false`)
 * and never logs API keys or Authorization headers.
 */
internal object ByokClient {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 45_000

    fun buildGeminiUrl(model: String): String {
        val cleanModel = model.trim().ifEmpty { ByokConfig.DEFAULT_GEMINI_MODEL }
        val encoded = URLEncoder.encode(cleanModel, "UTF-8").replace("+", "%20")
        return "https://generativelanguage.googleapis.com/v1beta/models/$encoded:streamGenerateContent?alt=sse" // english-only
    }

    /**
     * Validates an OpenAI-compatible base URL: must be `https://`, non-blank host, zero embedded `userInfo`,
     * and appends `/chat/completions` if not already present. Returns `null` when unsafe or invalid.
     */
    fun normalizeOpenAiEndpoint(baseUrl: String): String? {
        val raw = baseUrl.trim()
        if (raw.isEmpty()) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (!"https".equals(uri.scheme, ignoreCase = true)) return null
        if (uri.host.isNullOrBlank()) return null
        if (uri.userInfo != null) return null
        val clean = raw.trimEnd('/')
        return if (clean.endsWith("/chat/completions")) clean else "$clean/chat/completions" // english-only
    }

    const val MAX_HISTORY_TURNS = 6

    fun capHistory(turns: List<ByokTurn>, maxTurns: Int = MAX_HISTORY_TURNS): List<ByokTurn> {
        val cleaned = turns.filter { it.text.isNotBlank() }
        val limit = maxTurns.coerceAtLeast(1)
        return if (cleaned.size <= limit) cleaned else cleaned.takeLast(limit)
    }

    fun buildGeminiRequestBody(
        turns: List<ByokTurn>,
        systemPrompt: String,
        maxOutputTokens: Int? = null,
    ): String = JSONObject().apply {
        val sys = systemPrompt.trim()
        if (sys.isNotEmpty()) {
            put(
                "system_instruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))),
            )
        }
        val capped = capHistory(turns)
        val contents = JSONArray()
        capped.forEach { turn ->
            contents.put(
                JSONObject()
                    .put("role", if (turn.role == ByokRole.ASSISTANT) "model" else "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", turn.text))),
            )
        }
        put("contents", contents)
        if (maxOutputTokens != null && maxOutputTokens > 0) {
            put("generationConfig", JSONObject().put("maxOutputTokens", maxOutputTokens))
        }
    }.toString()

    fun buildGeminiRequestBody(
        query: String,
        systemPrompt: String,
        maxOutputTokens: Int? = null,
    ): String = buildGeminiRequestBody(
        turns = listOf(ByokTurn(ByokRole.USER, query)),
        systemPrompt = systemPrompt,
        maxOutputTokens = maxOutputTokens,
    )

    fun buildOpenAiRequestBody(
        model: String,
        turns: List<ByokTurn>,
        systemPrompt: String,
        maxTokens: Int? = null,
    ): String = JSONObject().apply {
        put("model", model.trim().ifEmpty { ByokConfig.DEFAULT_OPENAI_MODEL })
        put("stream", true)
        val msgs = JSONArray()
        val sys = systemPrompt.trim()
        if (sys.isNotEmpty()) {
            msgs.put(JSONObject().put("role", "system").put("content", sys))
        }
        capHistory(turns).forEach { turn ->
            msgs.put(
                JSONObject()
                    .put("role", if (turn.role == ByokRole.ASSISTANT) "assistant" else "user")
                    .put("content", turn.text),
            )
        }
        put("messages", msgs)
        if (maxTokens != null && maxTokens > 0) {
            put("max_tokens", maxTokens)
        }
    }.toString()

    fun buildOpenAiRequestBody(
        model: String,
        query: String,
        systemPrompt: String,
        maxTokens: Int? = null,
    ): String = buildOpenAiRequestBody(
        model = model,
        turns = listOf(ByokTurn(ByokRole.USER, query)),
        systemPrompt = systemPrompt,
        maxTokens = maxTokens,
    )

    fun parseGeminiSseLine(line: String): List<String> {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return emptyList()
        val jsonText = trimmed.removePrefix("data:").trim()
        if (jsonText.isEmpty() || jsonText == "[DONE]") return emptyList()
        return runCatching {
            val root = JSONObject(jsonText)
            val candidates = root.optJSONArray("candidates") ?: return emptyList()
            if (candidates.length() == 0) return emptyList()
            val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return emptyList()
            val parts = content.optJSONArray("parts") ?: return emptyList()
            buildList {
                for (i in 0 until parts.length()) {
                    val txt = parts.optJSONObject(i)?.optString("text", "").orEmpty()
                    if (txt.isNotEmpty()) add(txt)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun parseOpenAiSseLine(line: String): ByokOpenAiLine {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return ByokOpenAiLine.Ignore
        val payload = trimmed.removePrefix("data:").trim()
        if (payload == "[DONE]") return ByokOpenAiLine.Done
        if (payload.isEmpty()) return ByokOpenAiLine.Ignore
        return runCatching {
            val root = JSONObject(payload)
            val choices = root.optJSONArray("choices") ?: return ByokOpenAiLine.Ignore
            if (choices.length() == 0) return ByokOpenAiLine.Ignore
            val choice = choices.optJSONObject(0) ?: return ByokOpenAiLine.Ignore
            val delta = choice.optJSONObject("delta") ?: choice.optJSONObject("message")
            val text = delta?.optString("content")?.takeIf { it.isNotEmpty() && !delta.isNull("content") }
            if (text != null) ByokOpenAiLine.Delta(text) else ByokOpenAiLine.Ignore
        }.getOrDefault(ByokOpenAiLine.Ignore)
    }

    fun mapHttpStatusToError(statusCode: Int): ByokErrorKind = when (statusCode) {
        401, 403 -> ByokErrorKind.INVALID_KEY
        404 -> ByokErrorKind.INVALID_MODEL_OR_URL
        429 -> ByokErrorKind.RATE_LIMITED
        in 500..599 -> ByokErrorKind.SERVER_ERROR
        else -> ByokErrorKind.INVALID_RESPONSE
    }

    fun streamAnswer(
        config: ByokConfig,
        apiKey: String,
        query: String,
        systemPromptOverride: String? = null,
        maxTokens: Int? = null,
    ): Flow<ByokStreamEvent> = streamConversation(
        config = config,
        apiKey = apiKey,
        turns = listOf(ByokTurn(ByokRole.USER, query)),
        systemPromptOverride = systemPromptOverride,
        maxTokens = maxTokens,
    )

    fun streamConversation(
        config: ByokConfig,
        apiKey: String,
        turns: List<ByokTurn>,
        systemPromptOverride: String? = null,
        maxTokens: Int? = null,
    ): Flow<ByokStreamEvent> = flow {
        val key = apiKey.trim()
        val cappedTurns = capHistory(turns)
        if (config.provider == ByokProvider.OFF || key.isEmpty() || cappedTurns.isEmpty()) {
            emit(ByokStreamEvent.Error(ByokErrorKind.MISSING_KEY))
            return@flow
        }
        val endpointUrl = when (config.provider) {
            ByokProvider.OFF -> {
                emit(ByokStreamEvent.Error(ByokErrorKind.MISSING_KEY))
                return@flow
            }
            ByokProvider.GEMINI -> buildGeminiUrl(config.activeModel())
            ByokProvider.OPENAI_COMPATIBLE -> normalizeOpenAiEndpoint(config.openAiBaseUrl) ?: run {
                emit(ByokStreamEvent.Error(ByokErrorKind.INVALID_MODEL_OR_URL))
                return@flow
            }
        }
        val effectiveSystem = (systemPromptOverride ?: config.systemPrompt).trim()
        val requestBody = when (config.provider) {
            ByokProvider.GEMINI -> buildGeminiRequestBody(cappedTurns, effectiveSystem, maxTokens)
            ByokProvider.OPENAI_COMPATIBLE -> buildOpenAiRequestBody(config.activeModel(), cappedTurns, effectiveSystem, maxTokens)
            ByokProvider.OFF -> return@flow
        }

        var conn: HttpsURLConnection? = null
        try {
            val url = URL(endpointUrl)
            conn = (url.openConnection() as? HttpsURLConnection) ?: run {
                emit(ByokStreamEvent.Error(ByokErrorKind.INVALID_MODEL_OR_URL))
                return@flow
            }
            conn.requestMethod = "POST"
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.instanceFollowRedirects = false
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8") // english-only
            conn.setRequestProperty("Accept", "text/event-stream") // english-only
            when (config.provider) {
                ByokProvider.GEMINI -> conn.setRequestProperty("x-goog-api-key", key) // english-only
                ByokProvider.OPENAI_COMPATIBLE -> conn.setRequestProperty("Authorization", "Bearer $key") // english-only
                ByokProvider.OFF -> Unit
            }

            conn.outputStream.use { os ->
                os.write(requestBody.toByteArray(StandardCharsets.UTF_8))
                os.flush()
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }
                }.getOrNull()?.take(180)
                emit(ByokStreamEvent.Error(mapHttpStatusToError(code), errBody))
                return@flow
            }

            var emittedDone = false
            BufferedReader(InputStreamReader(conn.inputStream, StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    when (config.provider) {
                        ByokProvider.GEMINI -> {
                            parseGeminiSseLine(line).forEach { chunk ->
                                emit(ByokStreamEvent.Token(chunk))
                            }
                        }
                        ByokProvider.OPENAI_COMPATIBLE -> {
                            when (val parsed = parseOpenAiSseLine(line)) {
                                is ByokOpenAiLine.Delta -> emit(ByokStreamEvent.Token(parsed.text))
                                ByokOpenAiLine.Done -> {
                                    emit(ByokStreamEvent.Done)
                                    emittedDone = true
                                    return@use
                                }
                                ByokOpenAiLine.Ignore -> Unit
                            }
                        }
                        ByokProvider.OFF -> break
                    }
                }
            }
            if (!emittedDone) emit(ByokStreamEvent.Done)
        } catch (_: IOException) {
            emit(ByokStreamEvent.Error(ByokErrorKind.NETWORK_ERROR))
        } finally {
            conn?.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    suspend fun testConnection(config: ByokConfig, apiKey: String): ByokTestResult = withContext(Dispatchers.IO) {
        val started = SystemClock.elapsedRealtime()
        var failure: ByokStreamEvent.Error? = null
        streamAnswer(
            config = config,
            apiKey = apiKey,
            query = "Hi", // english-only
            systemPromptOverride = "",
            maxTokens = 8,
        ).collect { event ->
            if (event is ByokStreamEvent.Error && failure == null) {
                failure = event
            }
        }
        val err = failure
        if (err != null) {
            ByokTestResult.Failure(err.kind, err.detail)
        } else {
            ByokTestResult.Success((SystemClock.elapsedRealtime() - started).coerceAtLeast(1L))
        }
    }
}
