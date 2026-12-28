package com.dachacare.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Поиск в интернете выполняется ТОЛЬКО по явному запросу пользователя.
 * Приложение полностью работает офлайн: база культур и календарь хранятся в SQLite.
 */
class WebSearchRepository(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun searchSpacing(crop: Crop, region: String = ""): SearchOutcome {
        val query = buildString {
            append(crop.name).append(" расстояние между растениями при посадке схема посадки")
            if (region.isNotBlank()) append(' ').append(region)
        }
        return search(query, crop.name)
    }

    suspend fun searchVarieties(crop: Crop, region: String): SearchOutcome {
        val where = region.ifBlank { "средняя полоса" }
        val query = "лучший сорт ${crop.name} для $where выращивание отзывы"
        return search(query, crop.name)
    }

    /** Информация о выращивании конкретной культуры: уход, схема, лучшие практики. */
    suspend fun searchCropAdvice(crop: Crop, region: String): SearchOutcome {
        val where = region.ifBlank { "" }
        val query = buildString {
            append(crop.name).append(" выращивание уход посадка советы как лучше")
            if (where.isNotBlank()) append(' ').append(where)
        }
        return search(query, crop.name)
    }

    /** Поиск лучшей обработки для культуры: цель роста / вредители / болезни. */
    suspend fun searchTreatment(crop: Crop, region: String, purpose: String = ""): SearchOutcome {
        val goal = when (purpose) {
            "growth" -> "удобрение для роста и развития"
            "pests" -> "обработка от вредителей"
            "diseases" -> "обработка от болезней"
            else -> "обработка удобрение и защита от вредителей"
        }
        val query = buildString {
            append(crop.name).append(' ').append(goal).append(" лучшие препараты что лучше")
            if (region.isNotBlank()) append(' ').append(region)
        }
        return search(query, crop.name)
    }

    suspend fun searchGeneral(query: String): SearchOutcome = search(query, null)

    suspend fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private suspend fun search(query: String, cropName: String?): SearchOutcome =
        withContext(Dispatchers.IO) {
            if (!isOnline()) {
                return@withContext SearchOutcome(
                    offline = true,
                    error = "Нет подключения к интернету. Доступны данные из встроенной базы."
                )
            }

            val found = mutableListOf<SearchResult>()
            var lastError: String? = null

            // 1) DuckDuckGo Lite — основной источник, без API-ключа
            try {
                found.addAll(duckDuckGoLite(query))
            } catch (e: Exception) {
                lastError = e.message
            }
            // 2) DuckDuckGo HTML — запасной endpoint, если Lite недоступен
            if (found.isEmpty()) {
                try {
                    found.addAll(duckDuckGoHtml(query))
                } catch (e: Exception) {
                    if (lastError == null) lastError = e.message
                }
            }
            // 3) Википедия (публичный API, без ключа) — всегда как дополнительный источник
            try {
                found.addAll(wikipedia(query))
            } catch (e: Exception) {
                if (lastError == null) lastError = e.message
            }

            val unique = found.distinctBy { it.url }.take(14)
            if (unique.isEmpty()) {
                return@withContext SearchOutcome(
                    error = lastError?.let { "Не удалось выполнить поиск: $it" }
                        ?: "Ничего не найдено. Попробуйте уточнить запрос."
                )
            }
            SearchOutcome(
                results = unique,
                suggestedSpacing = extractBestSpacing(unique, cropName)
            )
        }

    private fun fetchText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return response.body?.string() ?: throw IOException("Пустой ответ сервера")
        }
    }

    private fun duckDuckGoHtml(query: String): List<SearchResult> {
        val url = "https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(query, "UTF-8")
        val doc = Jsoup.parse(fetchText(url), "https://html.duckduckgo.com/html/")
        val results = mutableListOf<SearchResult>()
        for (block in doc.select("div.result")) {
            val link = block.selectFirst("a.result__a") ?: continue
            val title = link.text().trim()
            val href = resolveLink(link)
            if (title.isEmpty() || !href.startsWith("http")) continue
            val snippet = block.selectFirst("a.result__snippet, .result__snippet")?.text()?.trim().orEmpty()
            val host = runCatching { java.net.URL(href).host }.getOrDefault("DuckDuckGo")
            results.add(SearchResult(title, snippet, href, host, extractFirstSpacing(snippet)))
            if (results.size >= 8) break
        }
        return results
    }

    private fun duckDuckGoLite(query: String): List<SearchResult> {
        val url = "https://lite.duckduckgo.com/lite/?q=" + URLEncoder.encode(query, "UTF-8")
        val doc = Jsoup.parse(fetchText(url), "https://lite.duckduckgo.com/lite/")
        val rows = doc.select("tr")
        val results = mutableListOf<SearchResult>()
        for (i in rows.indices) {
            val link = rows[i].selectFirst("a.result-link") ?: continue
            val title = link.text().trim()
            val href = resolveLink(link)
            if (title.isEmpty() || !href.startsWith("http")) continue
            var snippet = rows[i].selectFirst("td.result-snippet")?.text()?.trim().orEmpty()
            if (snippet.isEmpty() && i + 1 < rows.size) {
                snippet = rows[i + 1].selectFirst("td.result-snippet")?.text()?.trim().orEmpty()
            }
            val host = runCatching { java.net.URL(href).host }.getOrDefault("DuckDuckGo")
            results.add(SearchResult(title, snippet, href, host, extractFirstSpacing(snippet)))
            if (results.size >= 8) break
        }
        return results
    }

    private fun resolveLink(link: Element): String {
        val raw = link.attr("href")
        if (raw.contains("uddg=")) {
            val full = when {
                raw.startsWith("http") -> raw
                raw.startsWith("//") -> "https:$raw"
                else -> "https://lite.duckduckgo.com$raw"
            }
            val encoded = runCatching {
                java.net.URL(full).query?.split('&')
                    ?.firstOrNull { it.startsWith("uddg=") }
                    ?.removePrefix("uddg=")
            }.getOrNull()
            if (!encoded.isNullOrBlank()) {
                val decoded = runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
                if (!decoded.isNullOrBlank() && decoded.startsWith("http")) return decoded
            }
        }
        return link.absUrl("href")
    }

    private fun wikipedia(query: String): List<SearchResult> {
        val url = "https://ru.wikipedia.org/w/api.php?action=query&list=search&srsearch=" +
            URLEncoder.encode(query, "UTF-8") + "&srlimit=6&format=json&utf8=1"
        val json = JSONObject(fetchText(url))
        val items = json.optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
        val results = mutableListOf<SearchResult>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val title = item.optString("title", "")
            if (title.isEmpty()) continue
            val snippet = Jsoup.parseBodyFragment(item.optString("snippet", ""))
                .text().replace('\u00a0', ' ').trim()
            val page = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
            results.add(
                SearchResult(
                    title = title,
                    snippet = snippet,
                    url = "https://ru.wikipedia.org/wiki/$page",
                    source = "Wikipedia",
                    spacing = extractFirstSpacing(snippet)
                )
            )
        }
        return results
    }

    private fun extractFirstSpacing(text: String): String? {
        RANGE_REGEX.find(text)?.let { m ->
            val a = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: 0.0
            val b = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: 0.0
            if (a in 1.0..300.0 && b in 1.0..300.0) return m.value
        }
        if (CONTEXT_REGEX.containsMatchIn(text.lowercase())) {
            SINGLE_REGEX.find(text)?.let { m ->
                val a = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: 0.0
                if (a in 1.0..300.0) return m.value
            }
        }
        return null
    }

    private fun extractBestSpacing(results: List<SearchResult>, cropName: String?): String? {
        val counts = mutableMapOf<String, Int>()
        for (r in results) {
            val text = "${r.title}. ${r.snippet}"
            val lower = text.lowercase()
            val candidate = r.spacing ?: extractFirstSpacing(text) ?: continue
            var score = 1
            if (cropName != null && lower.contains(cropName.lowercase())) score += 2
            if (CONTEXT_REGEX.containsMatchIn(lower)) score += 3
            if (RANGE_REGEX.containsMatchIn(candidate)) score += 1
            counts[candidate] = (counts[candidate] ?: 0) + score
        }
        return counts.entries.maxByOrNull { it.value }?.key
    }

    companion object {
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 DachaCare/1.0"
        private const val CONTEXT_KEYWORDS = "между|растени|посадк|схем|ряд|куст|расстояни"
        private val CONTEXT_REGEX = Regex(CONTEXT_KEYWORDS)
        private val RANGE_REGEX = Regex(
            "(\\d{1,3}(?:[.,]\\d+)?)\\s*(?:[-–—]|до|×|x|х)\\s*(\\d{1,3}(?:[.,]\\d+)?)\\s*(?:см|сантиметр)",
            RegexOption.IGNORE_CASE
        )
        private val SINGLE_REGEX = Regex(
            "(\\d{1,3}(?:[.,]\\d+)?)\\s*(?:см|сантиметр)",
            RegexOption.IGNORE_CASE
        )
    }
}
