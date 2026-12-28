package com.dachacare.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
 * Онлайн-поиск не использует API-ключи и не привязан к Википедии:
 * Яндекс → DuckDuckGo → Bing → DuckDuckGo Lite → Google.
 * Результаты ранжируются по совпадению с культурой (с учётом синонимов и форм слова)
 * и темой запроса, чтобы не показывать страницы не по теме.
 */
class WebSearchRepository(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun searchSpacing(crop: Crop, region: String = ""): SearchOutcome {
        val topics = listOf(
            "${crop.name} расстояние между растениями",
            "${crop.name} схема посадки см",
            "${crop.name} посадка расстояние между кустами"
        )
        return searchCropTopics(crop, region, topics)
    }

    suspend fun searchVarieties(crop: Crop, region: String): SearchOutcome {
        val where = region.ifBlank { "средняя полоса" }
        val topics = listOf(
            "лучшие сорта ${crop.name} для $where",
            "сорта ${crop.name} $where",
            "лучшие сорта ${crop.name}"
        )
        return searchCropTopics(crop, "", topics)
    }

    /** Информация о выращивании конкретной культуры: уход, схема, лучшие практики. */
    suspend fun searchCropAdvice(crop: Crop, region: String): SearchOutcome {
        val topics = listOf(
            "${crop.name} выращивание уход",
            "${crop.name} агротехника выращивания",
            "${crop.name} уход в открытом грунте"
        )
        return searchCropTopics(crop, region, topics)
    }

    /** Поиск рекомендаций по обрезке конкретной культуры. */
    suspend fun searchPruning(crop: Crop, region: String): SearchOutcome {
        val topics = listOf(
            "${crop.name} обрезка сроки схема",
            "${crop.name} обрезка весной",
            "${crop.name} правильная обрезка"
        )
        return searchCropTopics(crop, region, topics)
    }

    /** Поиск по уходу в период роста: прищипывание, пасынкование, пикировка. */
    suspend fun searchGrowthCare(crop: Crop, region: String): SearchOutcome {
        val topics = listOf(
            "${crop.name} прищипывание пасынки",
            "${crop.name} пасынкование",
            "${crop.name} прищипка уход во время роста"
        )
        return searchCropTopics(crop, region, topics)
    }

    /**
     * Готовые ответы по обработке и удобрениям: болезни, вредители, удобрения для плодов
     * и скорости созревания. Из страниц достаются нужные предложения — переходить по ссылке не нужно.
     */
    suspend fun searchTreatment(crop: Crop, region: String, purpose: String = ""): SearchOutcome {
        val goals: List<Triple<String, String, String>> = when (purpose) {
            "growth" -> listOf(Triple("growth", "Для роста и развития", "чем подкормить удобрение для роста"))
            "pests" -> listOf(Triple("pests", "От вредителей", "чем обработать от вредителей препараты"))
            "diseases" -> listOf(Triple("diseases", "От болезней", "чем обработать от болезней препараты"))
            "ripening" -> listOf(Triple("ripening", "Удобрения для плодов и созревания", "удобрение для созревания и улучшения плодов"))
            else -> listOf(
                Triple("diseases", "От болезней", "чем обработать от болезней препараты"),
                Triple("pests", "От вредителей", "чем обработать от вредителей препараты"),
                Triple("ripening", "Удобрения для плодов и созревания", "удобрение для созревания и улучшения плодов")
            )
        }
        val perGoal = if (goals.size > 1) 2 else 5
        val merged = mutableListOf<SearchResult>()
        var lastError: String? = null
        for ((_, label, query) in goals) {
            val out = searchCropTopics(crop, region, listOf("${crop.name} $query"))
            if (out.offline) return out
            if (out.error != null) lastError = out.error
            out.results.take(perGoal).forEach { merged.add(it.copy(label = label)) }
        }
        if (merged.isEmpty()) {
            return SearchOutcome(error = lastError ?: "По теме «${crop.name}» ничего не найдено.")
        }
        return SearchOutcome(results = merged)
    }


    // ---------- Готовые ответы из найденных страниц ----------

    /** Заменяет короткий сниппет готовым ответом: лучшими предложениями со страницы. */
    private suspend fun withAnswers(outcome: SearchOutcome, query: String): SearchOutcome {
        if (outcome.results.isEmpty()) return outcome
        val tokens = keywords(query)
        val head = outcome.results.take(6)
        val enriched = coroutineScope {
            head.map { r -> async(Dispatchers.IO) { r.copy(snippet = extractAnswer(r, tokens)) } }.awaitAll()
        }
        return outcome.copy(results = enriched + outcome.results.drop(head.size))
    }

    private fun extractAnswer(result: SearchResult, tokens: Set<String>): String {
        val fallback = result.snippet
        return runCatching {
            val request = Request.Builder()
                .url(result.url)
                .header("User-Agent", USER_AGENT)
                .header("Accept-Language", "ru-RU,ru;q=0.9")
                .build()
            val html = pageClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching fallback
                response.body?.string().orEmpty().take(600_000)
            }
            val doc = Jsoup.parse(html, result.url)
            doc.select("script, style, nav, footer, header, aside, form, noscript, iframe, button").remove()
            val seen = LinkedHashSet<String>()
            val scored = mutableListOf<Triple<Int, Int, String>>()
            var order = 0
            for (block in doc.select("p, li")) {
                val text = block.text().replace('\u00a0', ' ').trim()
                if (text.length < 40) continue
                for (sentence in text.split(SENTENCE_SPLIT)) {
                    val sn = sentence.trim()
                    if (sn.length !in 40..320 || !seen.add(sn)) continue
                    val hay = normalize(sn)
                    val hits = tokens.count { containsAnyVariant(hay, it) }
                    val bonus = ANSWER_HINTS.count { hay.contains(it) }
                    val score = hits * 2 + bonus
                    if (hits >= minOf(2, tokens.size) && score >= 3) {
                        scored.add(Triple(score, order, sn))
                    }
                    order++
                }
            }
            if (scored.isEmpty()) return@runCatching fallback
            val best = scored.sortedByDescending { it.first }.take(4).sortedBy { it.second }
            val sb = StringBuilder()
            for ((_, _, sn) in best) {
                if (sb.length + sn.length > 620) break
                if (sb.isNotEmpty()) sb.append(' ')
                sb.append(sn)
            }
            sb.toString().ifBlank { fallback }
        }.getOrDefault(fallback)
    }

    private val pageClient: OkHttpClient by lazy {
        client.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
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
     * Сначала пробуем короткий запрос с укороченным названием региона (одно слово),
     * затем те же формулировки без региона: длинные запросы часто дают 0 результатов.
     */
    private suspend fun searchCropTopics(
        crop: Crop,
        region: String,
        topics: List<String>
    ): SearchOutcome = withContext(Dispatchers.IO) {
        if (!isOnline()) return@withContext offlineOutcome()

        val queries = linkedSetOf<String>()
        val shortRegion = region.trim().split(' ').firstOrNull { it.length >= 4 }
        if (!shortRegion.isNullOrBlank()) {
            topics.forEach { queries.add("$it $shortRegion") }
        }
        topics.forEach { queries.add(it) }

        var lastError: String? = null
        var sawCaptcha = false
        for (q in queries) {
            val outcome = runSearch(listOf(q), crop.name)
            if (outcome.results.isNotEmpty()) return@withContext withAnswers(outcome, q)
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
            withAnswers(runSearch(queries, cropName), queries.firstOrNull().orEmpty())
        }

    private fun runSearch(queries: List<String>, cropName: String?): SearchOutcome {
        val query = queries.firstOrNull().orEmpty()
        if (query.isBlank()) return SearchOutcome(error = "Введите запрос для поиска")

        val queryTokens = keywords(query)
        val scored = LinkedHashMap<String, Pair<Int, SearchResult>>()
        var lastError: String? = null
        var captchaSeen = false

        val providers: List<Pair<String, (String) -> List<SearchResult>>> = listOf(
            "Yandex" to { q -> yandex(q) },
            "DuckDuckGo" to { q -> duckDuckGoHtml(q) },
            "Bing" to { q -> bing(q) },
            "DuckDuckGo Lite" to { q -> duckDuckGoLite(q) },
            "Google" to { q -> google(q) }
        )

        for ((_, provider) in providers) {
            try {
                val raw = provider(query)
                for (item in raw) {
                    val score = relevanceScore(item, queryTokens, cropName)
                    if (score <= 0) continue
                    val key = normalizeUrl(item.url)
                    val enriched = item.copy(
                        spacing = item.spacing ?: extractFirstSpacing("${item.title}. ${item.snippet}")
                    )
                    val prev = scored[key]
                    if (prev == null || score > prev.first) {
                        scored[key] = score to enriched
                    }
                }
                if (scored.size >= 6) break
            } catch (e: Exception) {
                val msg = e.message.orEmpty()
                if (msg.contains("проверку браузера", ignoreCase = true)) captchaSeen = true
                if (lastError == null && msg.isNotBlank()) lastError = msg
            }
        }

        val unique = scored.entries
            .sortedByDescending { it.value.first }
            .take(14)
            .map { it.value.second }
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
        return SearchOutcome(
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
        val items = doc.select("li.serp-item")
        rejectCaptcha(doc.text(), items.size)
        val results = mutableListOf<SearchResult>()
        for (item in items) {
            if (item.attr("data-fast") == "2") continue // рекламные блоки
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
            if (href.isEmpty()) {
                val link = item.selectFirst(
                    "a.OrganicTitle-Link, a.organic__url-link, h2 a, a.Link_theme_normal"
                ) ?: continue
                href = link.absUrl("href")
                title = (link.selectFirst("h2") ?: link).text().trim()
                val clean = item.clone() as Element
                clean.select("script, style, button, nav, aside").remove()
                val fullText = clean.text().replace('\u00a0', ' ').trim()
                snippet = if (title.isNotBlank() && fullText.startsWith(title)) {
                    fullText.removePrefix(title).trim()
                } else {
                    fullText
                }
                if (snippet.length > 400) snippet = snippet.take(400)
            }
            if (title.isBlank() || !href.startsWith("http")) continue
            val host = hostOf(href)
            if (host.contains("yandex.ru")) continue
            results.add(SearchResult(title, snippet, href, host, extractFirstSpacing("$title. $snippet")))
            if (results.size >= 10) break
        }
        return results
    }

    private fun google(query: String): List<SearchResult> {
        val url = "https://www.google.com/search?q=" + enc(query) + "&hl=ru&num=10&gbv=1"
        val doc = Jsoup.parse(fetchText(url), "https://www.google.com/")
        val blocks = doc.select("div.MjjYud, div.g, div.tF2Cxc")
        rejectCaptcha(doc.text(), blocks.size)
        val results = mutableListOf<SearchResult>()
        for (block in blocks) {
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
        val blocks = doc.select("li.b_algo")
        rejectCaptcha(doc.text(), blocks.size)
        val results = mutableListOf<SearchResult>()
        for (block in blocks) {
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
        val blocks = doc.select("div.result")
        rejectCaptcha(doc.text(), blocks.size)
        val results = mutableListOf<SearchResult>()
        for (block in blocks) {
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
        val links = doc.select("a.result-link")
        rejectCaptcha(doc.text(), links.size)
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

    /** Проверку браузера считаем причиной сбоя только если страница не содержит результатов. */
    private fun rejectCaptcha(text: String, resultElements: Int) {
        if (resultElements >= 3) return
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

    // ---------- Фильтрация и ранжирование по теме ----------

    /**
     * Убираем Википедию, служебные страницы поисковиков и нерелевантные результаты.
     * Возвращает 0, если результат нужно отбросить, или оценку соответствия (чем выше, тем лучше).
     */
    private fun relevanceScore(
        result: SearchResult,
        queryTokens: Set<String>,
        cropName: String?
    ): Int {
        val host = hostOf(result.url).lowercase()
        if (BLOCKED_HOST_PARTS.any { host.contains(it) }) return 0
        val lowerTitle = result.title.lowercase()
        if (lowerTitle.contains("википедия") || lowerTitle.contains("wikipedia")) return 0
        if (result.title.isBlank()) return 0

        val haystack = normalize("${result.title} ${result.snippet} ${host.replace('.', ' ')}")
        if (haystack.isBlank()) return 0

        if (cropName != null) {
            // Культура должна упоминаться в заголовке/описании — прямо, в другой форме
            // или под синонимом (томат ↔ помидор, огурец ↔ огурцы и т. д.).
            val cropTerms = cropTerms(cropName)
            val cropHits = cropTerms.count { haystack.contains(it) }
            if (cropHits == 0) return 0
            var score = 3 + minOf(cropHits, 2)

            val cropOwnVariants = cropName.split(' ')
                .flatMap { stemVariants(it) }
                .toSet()
            val topicTokens = queryTokens.filterNot { token ->
                cropOwnVariants.any { it == token || it.startsWith(token) || token.startsWith(it) } ||
                    isRegionToken(token)
            }
            // Регион влияет на порядок, но не отбрасывает полезную страницу.
            val topicHits = topicTokens.count { containsAnyVariant(haystack, it) }
            if (topicTokens.isNotEmpty() && topicHits == 0) return 0
            score += topicHits * 2
            val regionContext = normalize("$lowerTitle ${result.snippet}")
            if (REGION_HINTS.any { regionContext.contains(it) }) {
                score += 2
            }
            return score.coerceAtLeast(1)
        }

        val hits = queryTokens.count { containsAnyVariant(haystack, it) }
        val required = if (queryTokens.size <= 2) 1 else minOf(2, queryTokens.size)
        if (hits < required) return 0
        return 1 + hits * 2
    }

    /** Все формы слов названия культуры и их синонимы (нормализованные основы). */
    private fun cropTerms(cropName: String): Set<String> {
        val terms = mutableSetOf<String>()
        val words = normalize(cropName).split(' ').filter { it.length >= 3 }
        for (word in words) {
            val forms = stemVariants(word)
            terms.addAll(forms)
            SYNONYMS[word]?.let { terms.addAll(it) }
            for ((key, values) in SYNONYMS) {
                if (stemVariants(key).any { it in forms }) {
                    terms.addAll(values)
                }
            }
        }
        return terms.filter { it.length >= 3 }.toSet()
    }

    /** Основы слова для сопоставления падежей и числа: «огурец» ↔ «огурцы», «яблоня» ↔ «яблони». */
    private fun stemVariants(word: String): Set<String> {
        val w = normalize(word)
        if (w.length < 3) return emptySet()
        val result = mutableSetOf(w)
        for (ending in ENDINGS) {
            if (w.endsWith(ending) && w.length - ending.length >= 4) {
                result.add(w.dropLast(ending.length))
                break
            }
        }
        if (w.length >= 6) result.add(w.take(5))
        if (w.length >= 6 && (w.endsWith("ец") || w.endsWith("ок"))) result.add(w.dropLast(2))
        if (w.length >= 6 && w.endsWith("ц")) result.add(w.dropLast(1))
        return result
    }

    private fun containsAnyVariant(haystack: String, token: String): Boolean =
        stemVariants(token).any { haystack.contains(it) }

    private fun isRegionToken(token: String): Boolean =
        REGION_WORDS.any { region ->
            stemVariants(region).any { it == token || it.startsWith(token) || token.startsWith(it) }
        }

    private fun keywords(text: String): Set<String> =
        normalize(text)
            .split(' ')
            .filter { it.length >= 3 && it !in STOPWORDS }
            .toSet()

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
        private val SENTENCE_SPLIT = Regex("(?<=[.!?])\\s+")
        private val ANSWER_HINTS = listOf(
            "препарат", "обработ", "опрыск", "удобр", "подкорм", "калий", "фосфор",
            "фитоспорин", "актара", "фитоверм", "скор", "топаз", "профит", "бордос",
            "мл на", "г на", "литр", "раз в", "норма", "доз", "созрева", "плод", "срок"
        )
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
            "verifying your browser", "checking your browser",
            "javascript is required to complete this challenge",
            "sorry/index", "security check", "captcha", "robot check"
        )
        private val BLOCKED_HOST_PARTS = listOf(
            "wikipedia.org", "wikipedia", "wikimedia.org", "wiki.",
            "duckduckgo.com", "bing.com", "yandex.ru", "google.com",
            "pogoda", "gismeteo", "sinoptik"
        )
        private val REGION_WORDS = listOf(
            "область", "край", "республика", "сибирь", "урал", "москва", "ленинград",
            "средняя", "полоса"
        )
        private val REGION_HINTS = listOf(
            "област", "край", "республик", "сибир", "урал", "москв", "ленингр", "средн", "полос"
        )
        private val ENDINGS = listOf(
            "ами", "ями", "ах", "ях", "ов", "ев", "ей", "ом", "ем", "ам", "ям",
            "ый", "ий", "ой", "ая", "яя", "ое", "ее", "ые", "ие", "ую", "юю",
            "а", "я", "ы", "и", "о", "е", "у", "ю", "ь", "й"
        )
        private val SYNONYMS: Map<String, List<String>> = mapOf(
            "томат" to listOf("помидор"),
            "огурец" to listOf("огур"),
            "кабачок" to listOf("кабач", "цукини"),
            "картофель" to listOf("картошк"),
            "свекла" to listOf("свекл"),
            "клубника" to listOf("клубник", "земляник"),
            "капуста" to listOf("капуст"),
            "перец" to listOf("перц"),
            "яблоня" to listOf("яблок", "яблон"),
            "морковь" to listOf("морков"),
            "подсолнух" to listOf("подсолнечник"),
            "фасоль" to listOf("фасол"),
            "смородина" to listOf("смородин"),
            "ежевика" to listOf("ежевик"),
            "малина" to listOf("малин"),
            "хризантема" to listOf("хризантем"),
            "георгина" to listOf("георгин"),
            "петуния" to listOf("петун"),
            "бархатцы" to listOf("бархатц"),
            "клематис" to listOf("клематис"),
            "лаванда" to listOf("лаванд"),
            "облепиха" to listOf("облепих"),
            "слива" to listOf("слив"),
            "вишня" to listOf("вишн"),
            "груша" to listOf("груш"),
            "тыква" to listOf("тыкв"),
            "салат" to listOf("салат"),
            "лук" to listOf("луков"),
            "чеснок" to listOf("чеснок"),
            "горох" to listOf("горох"),
            "укроп" to listOf("укроп"),
            "петрушка" to listOf("петрушк"),
            "сельдерей" to listOf("сельдерей")
        )
        private val STOPWORDS = setOf(
            "и", "в", "на", "при", "для", "с", "по", "к", "от", "до", "о", "об", "а",
            "или", "что", "этот", "эта", "эти", "лучший", "лучшие", "лучшая",
            "лучше", "какой", "какая", "какие", "когда", "где", "можно", "нужно",
            "стоит", "все", "сам", "сама", "само", "том", "год", "лет", "как", "во", "время"
        )
    }
}
