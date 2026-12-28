package com.dachacare.app.data

data class Crop(
    val id: Long = 0,
    val name: String,
    val latin: String = "",
    val category: String = "vegetable",
    val spacingCm: String = "",
    val rowSpacingCm: String = "",
    val plantingDepthCm: String = "",
    val sunlight: String = "",
    val soil: String = "",
    val variety: String = "",
    val spacingNotes: String = "",
    val careNotes: String = "",
    val seedMonths: String = "",
    val harvestMonths: String = "",
    val iconKey: String = "ic_sprout"
)

data class GardenEvent(
    val id: Long = 0,
    val cropId: Long,
    val action: String,
    val fertilizer: String = "",
    val eventDate: String,
    val notes: String = ""
)

data class CalendarEntry(
    val id: Long = 0,
    val cropId: Long,
    val action: String,
    val months: String,
    val description: String = ""
)

data class SearchResult(
    val title: String,
    val snippet: String,
    val url: String,
    val source: String,
    val spacing: String? = null,
    /** Тема готового ответа, например «От болезней». */
    val label: String = ""
)

data class SearchOutcome(
    val results: List<SearchResult> = emptyList(),
    val suggestedSpacing: String? = null,
    val error: String? = null,
    val offline: Boolean = false
)

/** Рекомендация по обработке: цель, объект воздействия, препарат и сроки. */
data class Treatment(
    val id: Long = 0,
    val cropId: Long,
    val purpose: String = "growth",
    val target: String = "",
    val product: String = "",
    val timing: String = "",
    val notes: String = ""
)

data class TreatmentSeed(
    val purpose: String,
    val target: String,
    val product: String,
    val timing: String,
    val notes: String = ""
)

data class UserAccount(
    val id: Long = 0,
    val login: String,
    val passwordHash: String = "",
    val role: String = "user",
    val region: String = "",
    val subscriptionUntil: Long = 0,
    val createdAt: Long = 0
) {
    val isAdmin: Boolean get() = role == "admin"
}

data class SubscriptionRequest(
    val id: Long = 0,
    val userId: Long,
    val userLogin: String = "",
    val amount: String,
    val card: String,
    val comment: String = "",
    val status: String = "pending",
    val createdAt: Long = 0,
    val reviewedAt: Long = 0
)
