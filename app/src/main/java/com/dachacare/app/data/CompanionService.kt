package com.dachacare.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Автоподбор соседей в одной грядке: сверяется с агрономическими правилами,
 * параллельно ищет советы в интернете и запрашивает план у ИИ через сервер (Groq + резерв).
 * Если сеть недоступна, работает проверенная локальная раскладка.
 */
class CompanionService(
    private val searchRepository: WebSearchRepository,
    private val grok: GroqAiApi
) {

    suspend fun buildPlan(
        requested: List<Crop>,
        bedWidth: Float,
        bedHeight: Float,
        region: String
    ): CompanionPlan = withContext(Dispatchers.IO) {
        if (requested.isEmpty()) return@withContext CompanionPlan(summary = "Выберите культуры для грядки.")

        val byId = requested.associateBy { it.id }
        val local = CompanionPlanner.planLocally(requested, bedWidth, bedHeight)

        if (!grok.hasKey()) {
            val sources = fetchWebSources(requested)
            return@withContext local.copy(
                sources = sources,
                summary = local.summary + if (sources.isNotEmpty()) " Проверено по источникам из интернета." else ""
            )
        }

        val prompt = buildPrompt(requested, bedWidth, bedHeight, region)
        coroutineScope {
            val webJob = async(Dispatchers.IO) { fetchWebSources(requested) }
            val grokJob = async(Dispatchers.IO) {
                runCatching {
                    grok.ask(
                        prompt = prompt,
                        system = SYSTEM_PROMPT,
                        useWebSearch = true,
                        temperature = 0.2
                    )
                }.getOrNull()
            }
            val webSources = webJob.await()
            val reply = grokJob.await()
            val json = reply?.let { GroqAiApi.extractJsonObject(it.text) }
            if (json == null) {
                return@coroutineScope local.copy(
                    sources = (webSources + reply?.citations.orEmpty()).distinct(),
                    online = webSources.isNotEmpty(),
                    summary = local.summary +
                        if (webSources.isNotEmpty()) " Дополнительно учтены данные из интернета." else ""
                )
            }

            val slots = mutableListOf<PlantedSlot>()
            val rawSlots = json.optJSONArray("slots")
            if (rawSlots != null) {
                for (i in 0 until rawSlots.length()) {
                    val o = rawSlots.optJSONObject(i) ?: continue
                    val name = CompanionPlanner.normalizeName(o.optString("crop"))
                    val crop = requested.firstOrNull { it.name.equals(name, ignoreCase = true) }
                        ?: continue
                    slots.add(
                        PlantedSlot(
                            cropId = crop.id,
                            name = crop.name,
                            x = o.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f) * bedWidth,
                            y = o.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f) * bedHeight,
                            radius = minOf(0.18f, CompanionPlanner.spacingCm(crop) / 200f).coerceIn(0.07f, 0.18f),
                            rowLabel = o.optString("row").ifBlank { "Ряд" },
                            reason = o.optString("reason")
                        )
                    )
                }
            }
            val (validSlots, localConflicts) =
                CompanionPlanner.validateAiPlan(slots, byId, bedWidth, bedHeight)
            val conflicts = mutableListOf<PlanConflict>()
            conflicts.addAll(localConflicts)
            val aiConflicts = json.optJSONArray("conflicts")
            if (aiConflicts != null) {
                for (i in 0 until aiConflicts.length()) {
                    val o = aiConflicts.optJSONObject(i) ?: continue
                    val crop = CompanionPlanner.normalizeName(o.optString("crop"))
                    val with = CompanionPlanner.normalizeName(o.optString("with"))
                    val reason = o.optString("reason")
                    if (crop.isBlank() || conflicts.any { it.cropName.equals(crop, true) }) continue
                    conflicts.add(PlanConflict(crop, with, reason))
                }
            }
            val citations = reply?.citations.orEmpty()
            // Если ИИ не разместил ни одной культуры, оставляем проверенную локальную раскладку.
            if (validSlots.isEmpty()) {
                return@coroutineScope local.copy(
                    conflicts = (local.conflicts + conflicts).distinctBy { it.cropName + it.withName },
                    sources = (webSources + citations).distinct(),
                    online = true
                )
            }
            CompanionPlan(
                slots = validSlots,
                conflicts = conflicts.distinctBy { it.cropName + it.withName },
                summary = json.optString("summary").ifBlank { local.summary },
                sources = (webSources + citations).distinct().take(5),
                online = true
            )
        }
    }

    private suspend fun fetchWebSources(requested: List<Crop>): List<String> {
        if (!searchRepository.isOnline()) return emptyList()
        val query = "совместимость культур в одной грядке " +
            requested.take(4).joinToString(" ") { it.name.lowercase() }
        return runCatching {
            searchRepository.searchGeneral(query).results.take(3).map { it.source }
        }.getOrDefault(emptyList())
    }

    private fun buildPrompt(
        requested: List<Crop>,
        width: Float,
        height: Float,
        region: String
    ): String = buildString {
        append("Грядка ${CompanionPlanner.roundDim(width)} × ${CompanionPlanner.roundDim(height)} м")
        if (region.isNotBlank()) append(", регион: $region")
        append(".\nНужно разместить культуры, чтобы они дружили в одной грядке:\n")
        requested.forEach { crop ->
            append("- ${crop.name}: ${crop.spacingCm} см между растениями, " +
                "${crop.rowSpacingCm} см между рядами, ярус: ${CompanionPlanner.heightOf(crop.name)}\n")
        }
        append("\nВерни JSON с рассадкой (slots), конфликтами (conflicts) и кратким итогом (summary).")
    }

    companion object {
        private val SYSTEM_PROMPT = """
Ты опытный агроном-огородник. Подбираешь совместимые культуры для одной грядки.
Проверяй совместимость по своим знаниям и найденным источникам.
Отвечай ТОЛЬКО JSON без текста до и после, без markdown-блоков:
{
  "slots": [{"crop": "точное название из списка", "x": 0.1, "y": 0.2, "row": "Северный ряд", "reason": "почему здесь"}],
  "conflicts": [{"crop": "название", "with": "название", "reason": "почему несовместимы"}],
  "summary": "краткое пояснение на русском, 1-2 предложения"
}
x и y — доли от 0 до 1 относительно ширины и высоты грядки (0,0 — северо-западный угол).
Высокие культуры ставь ближе к северу (малый y), низкие — к югу (большой y).
Не ставь в одну грядку несовместимые пары: томат с капустой/картофелем/огурцом/клубникой,
лук и чеснок с горохом и фасолью, клубнику с капустой и картофелем, огурец с картофелем и свёклой.
Если запрошенные культуры несовместимы, не размещай конфликтующую пару, а опиши её в conflicts.
        """.trimIndent()
    }
}
