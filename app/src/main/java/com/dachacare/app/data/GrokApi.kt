package com.dachacare.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Клиент xAI Grok API (OpenAI-совместимый): текст, зрение по фото и поиск в интернете. */
class GrokApi(private val keyProvider: () -> String) {

    data class GrokReply(
        val text: String = "",
        val citations: List<String> = emptyList(),
        val model: String = ""
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private var cachedModels: List<String>? = null

    /** Ключ можно заменить в профиле; по умолчанию используется ключ приложения. */
    fun hasKey(): Boolean = keyProvider().isNotBlank()

    suspend fun availableModels(): List<String> = withContext(Dispatchers.IO) {
        cachedModels?.let { return@withContext it }
        val key = keyProvider()
        if (key.isBlank()) return@withContext emptyList()
        val request = Request.Builder()
            .url("$BASE_URL/models")
            .header("Authorization", "Bearer $key")
            .get()
            .build()
        val models = runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList<String>()
                val body = response.body?.string().orEmpty()
                val arr = JSONObject(body).optJSONArray("data") ?: return@use emptyList<String>()
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("id") }
                    .filter { it.contains("grok", ignoreCase = true) }
            }
        }.getOrDefault(emptyList())
        if (models.isNotEmpty()) cachedModels = models
        models
    }

    /**
     * Запрос к Grok. При useWebSearch подключается встроенный поиск xAI (актуальные данные из интернета).
     * При imageBase64 отправляется фото (data:image/jpeg;base64,...) для распознавания.
     */
    suspend fun ask(
        prompt: String,
        system: String? = null,
        imageBase64: String? = null,
        useWebSearch: Boolean = false,
        temperature: Double = 0.4
    ): GrokReply = withContext(Dispatchers.IO) {
        val key = keyProvider()
        if (key.isBlank()) throw IOException("Не указан ключ Grok. Добавьте его в профиле.")

        val models = candidateModels(forVision = !imageBase64.isNullOrBlank())
        var lastError: IOException = IOException("Сервис Grok недоступен")
        for (model in models) {
            for (withSearch in if (useWebSearch) listOf(true, false) else listOf(false)) {
                val payload = buildPayload(
                    model = model,
                    prompt = prompt,
                    system = system,
                    imageBase64 = imageBase64,
                    withSearch = withSearch,
                    temperature = temperature
                )
                val request = Request.Builder()
                    .url("$BASE_URL/chat/completions")
                    .header("Authorization", "Bearer $key")
                    .header("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(JSON_MEDIA))
                    .build()
                val response = client.newCall(request).execute()
                val text = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val json = runCatching { JSONObject(text) }.getOrNull()
                        ?: throw IOException("Некорректный ответ сервера Grok")
                    val choices = json.optJSONArray("choices")
                    val message = choices?.optJSONObject(0)?.optJSONObject("message")
                    val content = message?.optString("content").orEmpty().ifBlank {
                        message?.optString("reasoning_content").orEmpty()
                    }
                    if (content.isNotBlank()) {
                        val citations = json.optJSONArray("citations")?.let { arr ->
                            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
                        } ?: emptyList()
                        return@withContext GrokReply(content.trim(), citations, model)
                    }
                    lastError = IOException("Grok вернул пустой ответ")
                    continue
                }
                val apiError = runCatching {
                    JSONObject(text).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                lastError = IOException("Grok (HTTP ${response.code}): ${apiError.ifBlank { text.take(180) }}")
                // Если модель не поддерживает зрение/поиск или её нет — пробуем следующую.
                if (response.code == 401 || response.code == 403) {
                    throw IOException("Ключ Grok отклонён сервером. Проверьте ключ в профиле.")
                }
                if (!withSearch && response.code in 400..404 && looksLikeModelError(apiError)) {
                    break
                }
            }
        }
        throw lastError
    }

    private fun buildPayload(
        model: String,
        prompt: String,
        system: String?,
        imageBase64: String?,
        withSearch: Boolean,
        temperature: Double
    ): JSONObject {
        val messages = JSONArray()
        if (!system.isNullOrBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", system))
        }
        val userContent: Any = if (!imageBase64.isNullOrBlank()) {
            JSONArray().apply {
                put(JSONObject().put("type", "text").put("text", prompt))
                put(
                    JSONObject().put("type", "image_url").put(
                        "image_url",
                        JSONObject().put("url", "data:image/jpeg;base64,$imageBase64")
                    )
                )
            }
        } else {
            prompt
        }
        messages.put(JSONObject().put("role", "user").put("content", userContent))
        return JSONObject()
            .put("model", model)
            .put("messages", messages)
            .put("temperature", temperature)
            .put("max_tokens", 1400)
            .apply {
                if (withSearch) {
                    put("tools", JSONArray().put(JSONObject().put("type", "web_search")))
                    put("return_citations", true)
                }
            }
    }

    private suspend fun candidateModels(forVision: Boolean): List<String> {
        val available = availableModels()
        val preferred = listOf(
            "grok-4-fast-non-reasoning", "grok-4-fast-reasoning", "grok-4-0709",
            "grok-4", "grok-3", "grok-3-fast", "grok-3-mini",
            "grok-2-vision-1212", "grok-2-1212", "grok-vision-beta"
        )
        val candidates = if (available.isNotEmpty()) {
            available.sortedBy(::modelRank) + preferred.filterNot { available.contains(it) }
        } else {
            preferred
        }
        // Для фото обязательно держим в списке модель с явной поддержкой зрения.
        val visionExtras = if (forVision) {
            candidates.filter { it.contains("vision", ignoreCase = true) }.take(2)
        } else emptyList()
        return (candidates.take(5) + visionExtras).distinct()
    }

    private fun modelRank(id: String): Int {
        val generation = when {
            id.contains("grok-4", ignoreCase = true) -> 0
            id.contains("grok-3", ignoreCase = true) -> 1
            id.contains("vision", ignoreCase = true) -> 2
            id.contains("grok-2", ignoreCase = true) -> 3
            else -> 4
        }
        val speed = when {
            id.contains("non-reasoning", ignoreCase = true) -> 0
            id.contains("fast", ignoreCase = true) -> 1
            id.contains("mini", ignoreCase = true) -> 2
            else -> 3
        }
        return generation * 10 + speed
    }

    private fun looksLikeModelError(message: String): Boolean {
        val m = message.lowercase()
        return m.contains("model") || m.contains("not found") || m.contains("does not exist") ||
            m.contains("unsupported") || m.contains("vision") || m.contains("tool")
    }

    companion object {
        private const val BASE_URL = "https://api.x.ai/v1"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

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
