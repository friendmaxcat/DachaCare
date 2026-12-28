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
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * Поиск в интернете выполняется ТОЛЬКО по явному запросу пользователя.
 * Приложение полностью работает офлайн: база культур и календарь хранятся в SQLite.
 *
 *Онлайн-поиск не использует API-ключи и не привязан к Википедии:
 * Яндекс → Google → Bing → DuckDuckGo. Все результаты проходят проверку на соответствие
 * запросу, чтобы не показывать случайные страницы («фигню не по теме»).
 */
class WebSearchRepository(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun searchSpacing(crop: Crop, region: String = ""): SearchOutcome {
        val topics = listOf(
            "${crop.name} расстояние между растениями при посадке схема посадки",
            "${crop.name} схема посадки расстояние см",
            "${crop.name} посадка расстояние между кустами"
        )
        return searchCropTopics(crop, region, topics)
    }

    suspend fun searchVarieties(crop: Crop, region: String): SearchOutcome {
        val where = region.ifBlank { "средняя полоса" }
        val topics = listOf(
            "лучшие сорта ${crop.name} для $where отзывы",
            "какие сорта ${crop.name} выбрать для $where"
        )
        return search(listOf("${crop.name} лучшие сорта $where"), crop.name)
    }

    /** Информация о выращивании конкретной культуры: уход, схема, лучшие практики. */
    suspend fun searchCropAdvice(crop: Crop, region: String): SearchOutcome {
        val topics = listOf(
            "${crop.name} выращивание уход посадка советы",
            "${crop.name} уход в открытом грунте и теплице",
            "${crop.name} агротехника выращивания"
        )
        return searchCropTopics(crop, region, topics)
    }

    /** Поиск рекомендаций по обрезке конкретной культуры. */
    suspend fun searchPruning(crop: Crop, region: String): SearchOutcome {
        val topics = listOf(
            "${crop.name} обрезка когда как правильно схема сроки",
            "${crop.name} формирующая и санитарная обрезка",
            "${crop.name} обрезка весной осенью советы"
        )
        return searchCropTopics(crop, region, topics)
    }

    /** Поиск по уходу в период роста: прищипывание, пасынкование, пикировка. */
    suspend fun searchGrowthCare(crop: Crop, region: String): SearchOutcome {
        val topics = listOf(
            "${crop.name} прищипывание пасынкование уход во время роста",
            "${crop.name} пасынки прищипка формирование куста",
            "${crop.name} пикировка уход рассада рост"
        )
        return searchCropTopics(crop, region, topics)
    }

    /** Поиск лучшей обработки для культуры: цель роста / вредители / болезни. */
    suspend fun searchTreatment(crop: Crop, region: String, purpose: String = ""): SearchOutcome {
        val goal = when (purpose) {
            "growth" -> "удобрение для роста и развития"
            "pests" -> "обработка от вредителей"
            "diseases" -> "обработка от болезней"
            else -> "обработка удобрение и защита от вредителей"
        }
        return searchCropTopics(crop, region, listOf("${crop.name} $goal что лучше"))
    }

    suspend fun searchGeneral(query: String): SearchOutcome = search(listOf(query.trim()), null)

    suspend fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /**
     * Сначала пробуем точный запрос с регионом; если по теме ничего не нашлось —
     * повторяем более короткие формулировки (слишком длинный запрос часто даёт 0 результатов).
     */
    private suspend fun searchCropTopics(
        crop: Crop,
        region: String,
        topics: List<String>
    ): SearchOutcome = withContext(Dispatchers.IO) {
        if (!isOnline()) return@withContext offlineOutcome()

        val queries = linkedSetOf<String>()
        if (region.isNotBlank()) {
            topics.forEach { queries.add("$it ${region.trim()}") }
        }
        topics.forEach { queries.add(it) }

        var lastError: String? = null
        var sawCaptcha = false
        for (q in queries) {
            val outcome = runSearch(listOf(q), crop.name)
            if (outcome.results.isNotEmpty()) return@withContext outcome
            if (outcome.error != null) lastError = outcome.error
            if (outcome.error?.contains("проверку браузера", ignoreCase = true) == true) {
                sawCaptcha = true
            }
        }
        SearchOutcome(
            error = when {
                lastError != null -> lastError
                sawCaptcha -> "Поисковые системы требуют проверку браузера. Повторите попытку позже; офлайн-данные доступны в справочнике."
                else -> "По теме «${crop.name}» ничего не найдено. Попробуйте укоротить запрос или уточнить регион."
            }
        )
    }

    private suspend fun search(queries: List<String>, cropName: String?): SearchOutcome =
        withContext(Dispatchers.IO) {
            if (!isOnline()) return@withContext offlineOutcome()
            runSearch(queries, cropName)
        }

    private fun runSearch(queries: List<String>, cropName: String?): SearchOutcome {
        val query = queries.firstOrNull().orEmpty()
        if (query.isBlank()) return SearchOutcome(error = "Введите запрос для поиска")

        val queryTokens = keywords(query)
        val found = mutableListOf<SearchResult>()
        var lastError: String? = null
        var captchaSeen = false

        val providers: List<Pair<String, (String) -> List<SearchResult>>> = listOf(
            "Yandex" to { q -> yandex(q) },
            "Google" to { q -> google(q) },
            "Bing" to { q -> bing(q) },
            "DuckDuckGo" to { q -> duckDuckGoHtml(q) },
            "DuckDuckGo Lite" to { q -> duckDuckGoLite(q) }
        )

        for ((_, provider) in providers) {
            try {
                val raw = provider(query)
                val relevant = raw.filter { isRelevant(it, queryTokens, cropName) }
                found.addAll(relevant)
                // Этого достаточно: не дёргаем остальные поисковики без нужды.
                if (found.distinctBy { it.url }.size >= 5) break
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                if (msg.contains("проверку браузера", ignoreCase = true)) captchaSeen = true
                if (lastError == null && msg.isNotBlank()) lastError = msg
            }
        }

        val unique = found
            .distinctBy { normalizeUrl(it.url) }
            .take(14)
        if (unique.isEmpty()) {
            return SearchOutcome(
                error = when {
                    lastError != null && captchaSeen ->
                        "Поисковики требуют проверку браузера ($lastError). Повторите позже; встроенный справочник доступен офлайн."
                    captchaSeen ->
                        "Поисковики требуют проверку браузера. Повторите попытку позже; офлайн-данные доступны в справочнике."
                    else -> "По запросу «$query» ничего подходящего не найдено. Попробуйте укоротить запрос."
                }
            )
        }
        SearchOutcome(
            results = unique,
            suggestedSpacing = extractBestSpacing(unique, cropName)
        )
    }

    private fun offlineOutcome() = SearchOutcome(
        offline = true,
        error = "Нет подключения к интернету. Доступны данные из встроенной базы."
    )

    // ---------- Поисковые системы ----------

    private fun yandex(query: String): List<SearchResult> {
        val url = "https://yandex.ru/search/?text=" + enc(query) + "&lr=213"
        val doc = Jsoup.parse(fetchText(url), "https://yandex.ru/")
        rejectCaptcha(doc.text())
        val results = mutableListOf<SearchResult>()
        for (item in doc.select("li.serp-item")) {
            var title = ""
            var snippet = ""
            var href = ""
            val bem = item.attr("data-bem")
            if (bem.isNotBlank()) {
                runCatching {
                    val sn = JSONObject(bem)
                        .optJSONObject("serp-item")
                        ?.optJSONObject("snippet") ?: return@runCatching
                    title = Jsoup.parseBodyFragment(sn.optString("title")).text().trim()
                    snippet = plain(sn.optString("text"))
                    href = sn.optString("url")
                    if (href.startsWith("//")) href = "https:$href"
                }
            }
            if (title.isEmpty()) {
                val link = item.selectFirst("a.organic__url-link, h2 a, a.Link_theme_normal")
                    ?: continue
                title = link.text().trim()
                href = link.absUrl("href")
                snippet = item.selectFirst(
                    "div.organic__text, span.organic__snippet, div.OrganicSnippet, div.snippet"
                )?.text()?.trim().orEmpty()
            }
            if (title.isBlank() || !href.startsWith("http")) continue
            results.add(SearchResult(title, snippet, href, hostOf(href), extractFirstSpacing(snippet)))
            if (results.size >= 10) break
        }
        return results
    }

    private fun google(query: String): List<SearchResult> {
        val url = "https://www.google.com/search?q=" + enc(query) + "&hl=ru&num=10&gbv=1"
        val doc = Jsoup.parse(fetchText(url), "https://www.google.com/")
        rejectCaptcha(doc.text())
        val results = mutableListOf<SearchResult>()
        for (block in doc.select("div.MjjYud, div.g, div.tF2Cxc")) {
            val h3 = block.selectFirst("h3") ?: continue
            val link = h3.parent()?.takeIf { it.tagName() == "a" }
                ?: block.selectFirst("a[href]") ?: continue
            val title = h3.text().trim()
            var href = link.absUrl("href")
            if (href.contains("/url?q=")) {
                val raw = href.substringAfter("/url?q=").substringBefore('&')
                href = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(href)
            }
            if (title.isBlank() || !href.startsWith("http") || href.contains("google.com/search")) continue
            val snippet = block.selectFirst(
                "div.VwiC3b, div.IsZvec, span.aCOpRe, div.st, span.st"
            )?.text()?.trim().orEmpty()
            results.add(SearchResult(title, snippet, href, hostOf(href), extractFirstSpacing(snippet)))
            if (results.size >= 10) break
        }
        return results.distinctBy { normalizeUrl(it.url) }
    }

    private fun bing(query: String): List<SearchResult> {
        val url = "https://www.bing.com/search?q=" + enc(query) + "&mkt=ru-RU&setlang=ru&cc=RU"
        val doc = Jsoup.parse(fetchText(url), "https://www.bing.com/")
        rejectCaptcha(doc.text())
        val results = mutableListOf<SearchResult>()
        for (block in doc.select("li.b_algo")) {
            val link = block.selectFirst("h2 a") ?: continue
            val title = link.text().trim()
            val href = resolveBingLink(link.absUrl("href"))
            if (title.isBlank() || !href.startsWith("http") || href.contains("bing.com/ck/a")) continue
            val snippet = block.selectFirst("div.b_caption p, p.b_lineclamp2, div.b_snippet")
                ?.text()?.trim().orEmpty()
            results.add(SearchResult(title, snippet, href, hostOf(href), extractFirstSpacing(snippet)))
            if (results.size >= 10) break
        }
        return results
    }

    private fun duckDuckGoHtml(query: String): List<SearchResult> {
        val url = "https://html.duckduckgo.com/html/?q=" + enc(query)
        val doc = Jsoup.parse(fetchText(url), "https://html.duckduckgo.com/html/")
        rejectCaptcha(doc.text())
        val results = mutableListOf<SearchResult>()
        for (block in doc.select("div.result")) {
            val link = block.selectFirst("a.result__a") ?: continue
            val title = link.text().trim()
            val href = resolveLink(link)
            if (title.isEmpty() || !href.startsWith("http")) continue
            val snippet = block.selectFirst("a.result__snippet, .result__snippet")?.text()?.trim().orEmpty()
            results.add(SearchResult(title, snippet, href, hostOf(href), extractFirstSpacing(snippet)))
            if (results.size >= 8) break
        }
        return results
    }

    private fun duckDuckGoLite(query: String): List<SearchResult> {
        val url = "https://lite.duckduckgo.com/lite/?q=" + enc(query)
        val doc = Jsoup.parse(fetchText(url), "https://lite.duckduckgo.com/lite/")
        rejectCaptcha(doc.text())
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
            results.add(SearchResult(title, snippet, href, hostOf(href), extractFirstSpacing(snippet)))
            if (results.size >= 8) break
        }
        return results
    }

    private fun fetchText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.5")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return response.body?.string() ?: throw IOException("Пустой ответ сервера")
        }
    }

    private fun rejectCaptcha(text: String) {
        val lower = text.lowercase()
        if (CAPTCHA_MARKERS.any { lower.contains(it) }) {
            throw IOException("поисковая система требует проверку браузера")
        }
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
                val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull()
                if (!decoded.isNullOrBlank() && decoded.startsWith("http")) return decoded
            }
        }
        return link.absUrl("href")
    }

    private fun resolveBingLink(raw: String): String {
        if (!raw.contains("bing.com/ck/a")) return raw
        val u = runCatching {
            java.net.URL(raw).query?.split('&')
                ?.firstOrNull { it.startsWith("u=a1") }
                ?.removePrefix("u=a1")
        }.getOrNull() ?: return raw
        val decoded = runCatching {
            String(Base64.getUrlDecoder().decode(u), Charsets.UTF_8)
        }.getOrNull()
        return if (decoded != null && decoded.startsWith("http")) decoded else raw
    }

    // ---------- Фильтрация по теме ----------

    /** Убираем Википедию, служебные страницы поисковиков и нерелевантные результаты. */
    private fun isRelevant(result: SearchResult, queryTokens: Set<String>, cropName: String?): Boolean {
        val host = hostOf(result.url).lowercase()
        if (host.contains("wikipedia.org") || result.title.contains("Википедия", ignoreCase = true)) {
            return false
        }
        if (host.contains("duckduckgo.com") || host.contains("bing.com") ||
            host.contains("yandex.ru/search") || host.contains("google.com/search")
        ) return false
        if (result.title.isBlank()) return false

        val haystack = normalize("${result.title} ${result.snippet} ${host.replace('.', ' ')}")
        if (haystack.isBlank()) return false

        if (cropName != null) {
            val cropTokens = keywords(cropName)
            val cropHits = cropTokens.count { containsStem(haystack, it) }
            if (cropTokens.isNotEmpty() && cropHits == 0) return false
            val topicTokens = queryTokens.filterNot { it in cropTokens }
            val topicHits = topicTokens.count { containsStem(haystack, it) }
            return topicTokens.isEmpty() || topicHits > 0
        }

        val required = minOf(2, queryTokens.size)
        return queryTokens.count { containsStem(haystack, it) } >= required.coerceAtLeast(1)
    }

    private fun keywords(text: String): Set<String> =
        normalize(text)
            .split(' ')
            .filter { it.length >= 3 && it !in STOPWORDS }
            .toSet()

    private fun containsStem(haystack: String, token: String): Boolean {
        val stem = token.take(maxOf(3, minOf(token.length, 6)))
        return haystack.contains(stem)
    }

    private fun normalize(text: String): String =
        text.lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^a-zа-я0-9]+"), " ")
            .trim()

    private fun plain(html: String): String =
        Jsoup.parseBodyFragment(html).text().replace('\u00a0', ' ').trim()

    private fun hostOf(url: String): String =
        runCatching { java.net.URL(url).host }.getOrDefault("")

    private fun normalizeUrl(url: String): String =
        url.substringBefore('#').substringBefore('?').trimEnd('/').lowercase()

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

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
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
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
        private val CAPTCHA_MARKERS = listOf(
            "anomaly-modal", "challenge-form", "bots use duckduckgo",
            "подтвердите, что вы не робот", "проверка браузера", "проверку браузера",
            "verifying your browser", "checking your browser", "javascript is required to complete this challenge",
            "sorry/index", "security check", "captcha", "robot check"
        )
        private val STOPWORDS = setOf(
            "и", "в", "на", "при", "для", "с", "по", "к", "от", "до", "о", "об", "а",
            "или", "что", "как", "этот", "эта", "эти", "лучший", "лучшие", "лучшая",
            "лучше", "какой", "какая", "какие", "когда", "где", "можно", "нужно",
            "стоит", "все", "сам", "сама", "само", "том", "год", "лет"
        )
    }
}
