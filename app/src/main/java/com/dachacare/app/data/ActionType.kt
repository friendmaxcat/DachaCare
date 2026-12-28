package com.dachacare.app.data

import com.dachacare.app.R

enum class ActionType(val key: String, val title: String, val iconRes: Int) {
    SEEDLING("seedling", "Высадка на рассаду", R.drawable.ic_seedling),
    PRICKING("pricking", "Пикировка", R.drawable.ic_transplant),
    PLANTING("planting", "Посадка в грунт", R.drawable.ic_sprout),
    GROWTH_CARE("growth_care", "Прищипка / пасынки", R.drawable.ic_pinching),
    PRUNING("pruning", "Обрезка", R.drawable.ic_pruning),
    TREATMENT("treatment", "Обработка", R.drawable.ic_flask),
    HARVEST("harvest", "Сбор урожая", R.drawable.ic_basket);

    companion object {
        fun fromKey(key: String): ActionType = entries.firstOrNull { it.key == key } ?: SEEDLING
    }
}
