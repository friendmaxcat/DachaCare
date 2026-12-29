package com.dachacare.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException

/**
 * Клиент ИИ через серверный прокси dacha.php (action=ai_chat).
 * Основной провайдер — **Groq** (НЕ x.ai), резервный — pubex5 (pbai.gt.tc).
 * Ключи находятся только на сервере и никогда не попадают в приложение.
 */
class GroqAiApi(
    private val api: RemoteApi,
    private val tokenProvider: () -> String
) {

    data class AiReply(
        val text: String = "",
        val citations: List<String> = emptyList(),
        val model: String = "",
        val provider: String = ""
    ) {
        val providerLabel: String
            get() = when (provider) {
                "groq" -> "Groq${if (model.isNotBlank()) " · $model" else ""}"
                "pubai" -> "Резервный ИИ${if (model.isNotBlank()) " · $model" else ""}"
                else -> "ИИ"
            }
    }

    /** Серверный прокси доступен при активной сессии; ключ проверяется на сервере. */
    fun hasKey(): Boolean = tokenProvider().isNotBlank()

    suspend fun ask(
        prompt: String,
        system: String? = null,
        imageBase64: String? = null,
        useWebSearch: Boolean = false,
        temperature: Double = 0.4
    ): AiReply = withContext(Dispatchers.IO) {
        val token = tokenProvider()
        if (token.isBlank()) throw IOException("Требуется вход в аккаунт")

        val res = api.call(
            "ai_chat",
            "token" to token,
            "message" to prompt,
            "system" to system.orEmpty(),
            "image_base64" to imageBase64.orEmpty(),
            "use_web_search" to if (useWebSearch) "1" else "0",
            "temperature" to temperature.toString()
        )
        val citations = res.optJSONArray("citations")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        } ?: emptyList()
        AiReply(
            text = res.optString("answer"),
            citations = citations,
            model = res.optString("model"),
            provider = res.optString("provider")
        )
    }

    companion object {
        /** Извлекает первый валидный JSON-объект из ответа (включая обёртку ```json). */
        fun extractJsonObject(text: String): JSONObject? {
            val cleaned = text.substringAfter("```json").substringBefore("```")
            val start = cleaned.indexOf('{')
            val end = cleaned.lastIndexOf('}')
            if (start < 0 || end <= start) return null
            return runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull()
        }
    }
}
