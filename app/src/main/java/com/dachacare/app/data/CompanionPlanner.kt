package com.dachacare.app.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Правила совместимости культур и локальный планировщик грядки.
 * Используется как основа для проверки ответа ИИ и как офлайн-режим,
 * когда сеть или ИИ (Groq + резервный провайдер) недоступны.
 */
object CompanionPlanner {

    private const val TALL = "tall"
    private const val MEDIUM = "medium"
    private const val LOW = "low"

    private val GROUPS: Map<String, List<String>> = mapOf(
        "solanaceae" to listOf("Томат", "Перец сладкий", "Баклажан", "Картофель"),
        "brassica" to listOf("Капуста белокочанная", "Редис"),
        "allium" to listOf("Лук репчатый", "Чеснок"),
        "apiaceae" to listOf("Морковь", "Сельдерей корневой", "Петрушка", "Укроп"),
        "cucurbitaceae" to listOf("Огурец", "Кабачок", "Тыква"),
        "legumes" to listOf("Горох", "Фасоль овощная"),
        "strawberry" to listOf("Клубника садовая")
    )

    private val HEIGHT: Map<String, String> = mapOf(
        "Томат" to TALL, "Кукуруза сахарная" to TALL, "Подсолнух декоративный" to TALL,
        "Горох" to TALL, "Фасоль овощная" to TALL, "Кабачок" to TALL, "Тыква" to TALL,
        "Огурец" to MEDIUM, "Перец сладкий" to MEDIUM, "Баклажан" to MEDIUM,
        "Капуста белокочанная" to MEDIUM, "Картофель" to MEDIUM, "Свёкла столовая" to MEDIUM,
        "Сельдерей корневой" to MEDIUM,
        "Морковь" to LOW, "Лук репчатый" to LOW, "Чеснок" to LOW, "Редис" to LOW,
        "Салат листовой" to LOW, "Петрушка" to LOW, "Укроп" to LOW, "Клубника садовая" to LOW,
        "Бархатцы" to LOW
    )

    /** Проверенные удачные соседи (симметричные пары). */
    private val GOOD: Set<String> = setOf(
        "Томат|Бархатцы", "Томат|Петрушка", "Томат|Укроп", "Томат|Морковь",
        "Томат|Лук репчатый", "Томат|Чеснок", "Томат|Салат листовой", "Томат|Редис",
        "Томат|Горох", "Томат|Фасоль овощная",
        "Огурец|Укроп", "Огурец|Горох", "Огурец|Фасоль овощная", "Огурец|Салат листовой",
        "Огурец|Редис", "Огурец|Морковь", "Огурец|Бархатцы", "Огурец|Петрушка",
        "Перец сладкий|Бархатцы", "Перец сладкий|Укроп", "Перец сладкий|Петрушка",
        "Перец сладкий|Морковь", "Перец сладкий|Лук репчатый", "Перец сладкий|Салат листовой",
        "Баклажан|Бархатцы", "Баклажан|Укроп", "Баклажан|Петрушка", "Баклажан|Морковь",
        "Баклажан|Лук репчатый", "Баклажан|Салат листовой",
        "Капуста белокочанная|Укроп", "Капуста белокочанная|Петрушка",
        "Капуста белокочанная|Морковь", "Капуста белокочанная|Свёкла столовая",
        "Капуста белокочанная|Лук репчатый", "Капуста белокочанная|Чеснок",
        "Капуста белокочанная|Бархатцы", "Капуста белокочанная|Горох",
        "Капуста белокочанная|Фасоль овощная", "Капуста белокочанная|Салат листовой",
        "Морковь|Лук репчатый", "Морковь|Чеснок", "Морковь|Укроп", "Морковь|Петрушка",
        "Морковь|Салат листовой", "Морковь|Редис", "Морковь|Горох", "Морковь|Бархатцы",
        "Свёкла столовая|Лук репчатый", "Свёкла столовая|Чеснок", "Свёкла столовая|Салат листовой",
        "Свёкла столовая|Горох", "Свёкла столовая|Бархатцы",
        "Лук репчатый|Чеснок", "Лук репчатый|Клубника садовая", "Лук репчатый|Салат листовой",
        "Чеснок|Клубника садовая", "Чеснок|Салат листовой",
        "Картофель|Бархатцы", "Картофель|Горох", "Картофель|Фасоль овощная",
        "Картофель|Капуста белокочанная", "Картофель|Укроп", "Картофель|Кукуруза сахарная",
        "Клубника садовая|Бархатцы", "Клубника садовая|Укроп", "Клубника садовая|Петрушка",
        "Клубника садовая|Салат листовой", "Клубника садовая|Редис",
        "Кабачок|Кукуруза сахарная", "Кабачок|Горох", "Кабачок|Фасоль овощная",
        "Кабачок|Бархатцы", "Кабачок|Укроп",
        "Тыква|Кукуруза сахарная", "Тыква|Горох", "Тыква|Фасоль овощная", "Тыква|Бархатцы",
        "Горох|Фасоль овощная", "Горох|Редис", "Горох|Салат листовой", "Горох|Бархатцы",
        "Фасоль овощная|Редис", "Фасоль овощная|Салат листовой", "Фасоль овощная|Бархатцы",
        "Кукуруза сахарная|Бархатцы", "Кукуруза сахарная|Салат листовой"
    )

    /** Несовместимые пары: общие болезни, конкуренция или выделения. */
    private val BAD: Map<String, String> = mapOf(
        "Томат|Капуста белокочанная" to "общие болезни крестоцветных и паслёновых, усиливают заражение",
        "Томат|Картофель" to "общая фитофтора и колорадский жук, быстро передаётся",
        "Томат|Огурец" to "разные требования к поливу и микроклимату, чаще болют",
        "Томат|Клубника садовая" to "томат привлекает вредителей клубники и затеняет её",
        "Томат|Свёкла столовая" to "свёкла угнетает томат при близком соседстве",
        "Томат|Тыква" to "тыква разрастается и затеняет томаты",
        "Огурец|Картофель" to "картофель провоцирует мучнистую росу на огурцах",
        "Огурец|Свёкла столовая" to "свёкла и огурец плохо переносят соседство",
        "Огурец|Перец сладкий" to "разный режим полива и несовместимость по влажности",
        "Огурец|Баклажан" to "разные требования к влажности и освещению",
        "Капуста белокочанная|Клубника садовая" to "капуста привлекает вредителей, опасных для клубники",
        "Капуста белокочанная|Тыква" to "крупные листья тыквы заглушают капусту",
        "Капуста белокочанная|Подсолнух декоративный" to "подсолнух угнетает капусту и затеняет её",
        "Лук репчатый|Горох" to "лук отпугивает бобовых и замедляет их рост",
        "Лук репчатый|Фасоль овощная" to "лук угнетает фасоль",
        "Чеснок|Горох" to "чеснок выделяет фитонциды, тормозящие горох",
        "Чеснок|Фасоль овощная" to "чеснок угнетает фасоль",
        "Клубника садовая|Картофель" to "общие вредители и риск фитофторы",
        "Картофель|Тыква" to "тыква и картофель усиленно конкурируют за питание",
        "Картофель|Кабачок" to "кабачок ухудшает состояние картофеля",
        "Морковь|Сельдерей корневой" to "близкие корнеплоды сильно конкурируют в одном ряду",
        "Петрушка|Морковь" to "родственные виды переопыляются и теряют сортовые признаки"
    )

    fun familyOf(name: String): String =
        GROUPS.entries.firstOrNull { (_, names) -> name in names }?.key ?: "other"

    fun heightOf(name: String): String = HEIGHT[name] ?: LOW

    /** Первое число из строки расстояния в см, например «40–50» → 40. */
    fun spacingCm(crop: Crop): Float {
        val match = Regex("\\d+").find(crop.spacingCm)
        return (match?.value?.toFloatOrNull() ?: 25f).coerceIn(3f, 120f)
    }

    fun rowSpacingCm(crop: Crop): Float {
        val match = Regex("\\d+").find(crop.rowSpacingCm)
        return (match?.value?.toFloatOrNull() ?: 35f).coerceIn(12f, 150f)
    }

    fun conflictBetween(a: String, b: String): String? {
        if (a == b) return null
        val key = pairKey(a, b)
        return BAD[key]
    }

    fun areFriends(a: String, b: String): Boolean = pairKey(a, b) in GOOD

    private fun pairKey(a: String, b: String): String =
        if (a <= b) "$a|$b" else "$b|$a"

    fun friendAdvice(crop: Crop, allCrops: List<Crop>): String {
        val friends = allCrops.filter { it.id != crop.id && areFriends(crop.name, it.name) }
            .map { it.name }.take(6)
        return if (friends.isEmpty()) "" else "Хорошие соседи: ${friends.joinToString(", ")}"
    }

    /**
     * Подбирает взаимосовместимый набор из запрошенных культур и раскладывает его
     * по рядкам: высокие — на север (верх грядки), низкие — на юг и по краям.
     */
    fun planLocally(
        requested: List<Crop>,
        bedWidth: Float,
        bedHeight: Float,
        allCrops: List<Crop> = emptyList()
    ): CompanionPlan {
        if (requested.isEmpty()) return CompanionPlan(summary = "Выберите хотя бы одну культуру.")
        val conflicts = mutableListOf<PlanConflict>()
        val chosen = mutableListOf<Crop>()
        // Сначала ставим самую «конфликтную» культуру, затем добавляем совместимые.
        val sorted = requested.sortedWith(
            compareByDescending<Crop> { c -> requested.count { other -> conflictBetween(c.name, other.name) != null } }
                .thenByDescending { heightOf(it.name) }
        )
        for (crop in sorted) {
            val badWith = chosen.firstOrNull { conflictBetween(crop.name, it.name) != null }
            if (badWith != null) {
                conflicts.add(
                    PlanConflict(
                        cropName = crop.name,
                        withName = badWith.name,
                        reason = conflictBetween(crop.name, badWith.name).orEmpty()
                    )
                )
            } else {
                chosen.add(crop)
            }
        }
        if (chosen.isEmpty()) {
            return CompanionPlan(
                conflicts = conflicts,
                summary = "Эти культуры не сажают в одну грядку. Уберите конфликтующие пары."
            )
        }

        val rows = chosen.sortedWith(compareByDescending { heightOf(it.name) })
            .groupBy { heightOf(it.name) }
        val rowOrder = listOf(TALL, MEDIUM, LOW)
        val slots = mutableListOf<PlantedSlot>()
        val rowGap = 0.12f
        val usableHeight = max(0.4f, bedHeight - 2 * rowGap)
        val activeRows = rowOrder.mapNotNull { rows[it]?.takeIf { r -> r.isNotEmpty() } }
        val totalRowCm = activeRows.sumOf { row -> row.maxOf { rowSpacingCm(it) }.toDouble() }.toFloat()
            .coerceAtLeast(1f)
        val heightScale = min(1f, usableHeight / (totalRowCm / 100f))
        var cursorY = rowGap

        for (row in activeRows) {
            val rowHeight = (row.maxOf { rowSpacingCm(it) } / 100f * heightScale)
                .coerceIn(0.16f, max(0.18f, usableHeight / activeRows.size))
            val centerY = min(bedHeight - rowGap - rowHeight / 2f, cursorY + rowHeight / 2f)
            // Внутри ряда чередуем культуры для равномерного использования площади.
            val spacing = row.maxOf { spacingCm(it) } / 100f
            val step = spacing.coerceIn(0.08f, max(0.12f, bedWidth / max(1, row.size)))
            val count = ((bedWidth - 0.2f) / step).toInt().coerceIn(row.size, 24)
            for (i in 0 until count) {
                val crop = row[i % row.size]
                val x = (bedWidth - (count - 1) * step) / 2f + i * step
                val jitter = (((i * 37 + crop.id.toInt() * 13) % 7) - 3) * 0.012f
                val plantRadius = min(spacingCm(crop) / 200f, 0.18f).coerceIn(0.07f, 0.18f)
                val reason = when {
                    row.size > 1 -> {
                        val neighbor = row[(i + 1) % row.size]
                        if (areFriends(crop.name, neighbor.name)) "соседствует с ${neighbor.name} — взаимная польза"
                        else "в одном ряду с ${neighbor.name}, без конфликтов"
                    }
                    rowOrder.indexOf(heightOf(crop.name)) == 0 -> "высокая культура на северной стороне, не затеняет соседей"
                    rowOrder.indexOf(heightOf(crop.name)) == 2 -> "низкая культура на южной стороне"
                    else -> "средний ярус грядки"
                }
                slots.add(
                    PlantedSlot(
                        cropId = crop.id,
                        name = crop.name,
                        x = x.coerceIn(0.12f, bedWidth - 0.12f),
                        y = (centerY + jitter).coerceIn(0.12f, bedHeight - 0.12f),
                        radius = plantRadius,
                        rowLabel = when (heightOf(crop.name)) {
                            TALL -> "Северный ряд"
                            MEDIUM -> "Средний ряд"
                            else -> "Южный ряд"
                        },
                        reason = reason
                    )
                )
            }
            cursorY += rowHeight + rowGap
        }
        val summaryParts = mutableListOf<String>()
        summaryParts.add("Рассадка по ярусам: высокие на севере, низкие на юге.")
        if (conflicts.isEmpty()) summaryParts.add("Все выбранные культуры совместимы.")
        else summaryParts.add("Исключено из грядки: ${conflicts.joinToString(", ") { it.cropName }}.")
        val companions = allCrops.filter { it.category == "flower" && areFriends(it.name, chosen.first().name) }
            .take(2).map { it.name }
        if (companions.isNotEmpty()) {
            summaryParts.add("Для отпугивания вредителей рядом уместны: ${companions.joinToString(", ")}.")
        }
        return CompanionPlan(
            slots = slots,
            conflicts = conflicts,
            summary = summaryParts.joinToString(" "),
            online = false
        )
    }

    /** Проверяет предложенный ИИ план: убирает известные плохие пары и нормализует координаты. */
    fun validateAiPlan(
        rawSlots: List<PlantedSlot>,
        cropsById: Map<Long, Crop>,
        bedWidth: Float,
        bedHeight: Float
    ): Pair<List<PlantedSlot>, List<PlanConflict>> {
        val accepted = mutableListOf<PlantedSlot>()
        val conflicts = mutableListOf<PlanConflict>()
        for (slot in rawSlots) {
            val crop = cropsById[slot.cropId]
            val bad = accepted.firstOrNull { other ->
                val otherCrop = cropsById[other.cropId]
                otherCrop != null && crop != null && conflictBetween(crop.name, otherCrop.name) != null
            }
            if (bad != null && crop != null) {
                val otherCrop = cropsById[bad.cropId]
                conflicts.add(
                    PlanConflict(
                        cropName = crop.name,
                        withName = otherCrop?.name.orEmpty(),
                        reason = conflictBetween(crop.name, otherCrop?.name.orEmpty()).orEmpty()
                    )
                )
                continue
            }
            accepted.add(
                slot.copy(
                    x = abs(slot.x).coerceIn(0.08f, (bedWidth - 0.08f).coerceAtLeast(0.08f)),
                    y = abs(slot.y).coerceIn(0.08f, (bedHeight - 0.08f).coerceAtLeast(0.08f)),
                    radius = slot.radius.coerceIn(0.06f, 0.2f)
                )
            )
        }
        return accepted to conflicts
    }

    fun uniqueCropNames(): List<String> = GROUPS.values.flatten().distinct().sorted()

    fun rowCounts(slots: List<PlantedSlot>): Map<String, Int> =
        slots.groupingBy { it.rowLabel.ifBlank { "Грядка" } }.eachCount()

    fun normalizeName(raw: String): String {
        val lower = raw.trim().lowercase()
        return uniqueCropNames().firstOrNull { it.lowercase() == lower }
            ?: uniqueCropNames().firstOrNull { lower.contains(it.lowercase()) || it.lowercase().contains(lower) }
            ?: raw.trim()
    }

    fun roundDim(value: Float): Float = (value * 10).roundToInt() / 10f
}
