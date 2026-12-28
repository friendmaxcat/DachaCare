package com.dachacare.app.util

import com.dachacare.app.R
import com.dachacare.app.data.ActionType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MONTHS_SHORT = listOf(
    "янв", "фев", "мар", "апр", "май", "июн",
    "июл", "авг", "сен", "окт", "ноя", "дек"
)

fun categoryTitle(category: String): String = when (category) {
    "vegetable" -> "Овощи"
    "fruit" -> "Фрукты и ягоды"
    "flower" -> "Цветы"
    else -> "Прочее"
}

fun categoryIcon(category: String): Int = when (category) {
    "fruit" -> R.drawable.ic_leaf
    "flower" -> R.drawable.ic_flower
    else -> R.drawable.ic_sprout
}

fun cropIcon(iconKey: String): Int = when (iconKey) {
    "ic_leaf" -> R.drawable.ic_leaf
    "ic_flower" -> R.drawable.ic_flower
    "ic_seedling" -> R.drawable.ic_seedling
    else -> R.drawable.ic_sprout
}

fun actionTitle(actionKey: String): String = ActionType.fromKey(actionKey).title

fun actionIcon(actionKey: String): Int = ActionType.fromKey(actionKey).iconRes

fun treatmentPurposeTitle(purpose: String): String = when (purpose) {
    "growth" -> "Для роста и развития"
    "pests" -> "От вредителей"
    "diseases" -> "От болезней"
    "ripening" -> "Удобрения для плодов и созревания"
    else -> "Обработка"
}

fun treatmentPurposeIcon(purpose: String): Int = when (purpose) {
    "growth" -> R.drawable.ic_sprout
    "pests" -> R.drawable.ic_bug
    "diseases" -> R.drawable.ic_shield
    "ripening" -> R.drawable.ic_basket
    else -> R.drawable.ic_flask
}

/** "2,3,8" -> "фев, мар, авг" */
fun formatMonths(months: String): String {
    val numbers = months.split(",", " ", ";")
        .mapNotNull { it.trim().toIntOrNull() }
        .filter { it in 1..12 }
        .distinct()
    if (numbers.isEmpty()) return "Сроки не указаны"
    return numbers.joinToString(", ") { MONTHS_SHORT[it - 1] }
}

fun formatIsoDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()

fun formatDisplayDate(iso: String): String = runCatching {
    LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ru")))
}.getOrDefault(iso)

fun formatMillis(millis: Long): String = formatDisplayDate(formatIsoDate(millis))
