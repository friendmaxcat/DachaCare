package com.dachacare.app.data

/** Объект на карте участка. Координаты и размеры задаются в метрах, север — вверху. */
data class PlotObject(
    val id: Long = 0,
    val type: String = TYPE_BED,
    val name: String = "Грядка",
    val x: Float = 1f,
    val y: Float = 1f,
    val width: Float = 3f,
    val height: Float = 1.2f,
    val note: String = ""
) {
    companion object {
        const val TYPE_BED = "bed"
        const val TYPE_HOUSE = "house"
        const val TYPE_GREENHOUSE = "greenhouse"

        fun defaultFor(type: String, x: Float, y: Float, index: Int): PlotObject = when (type) {
            TYPE_HOUSE -> PlotObject(
                type = TYPE_HOUSE,
                name = "Дом",
                x = x, y = y,
                width = 5f, height = 4f
            )
            TYPE_GREENHOUSE -> PlotObject(
                type = TYPE_GREENHOUSE,
                name = "Теплица",
                x = x, y = y,
                width = 4f, height = 2.4f
            )
            else -> PlotObject(
                type = TYPE_BED,
                name = "Грядка ${index + 1}",
                x = x, y = y,
                width = 3f, height = 1.2f
            )
        }
    }
}

/** Растение внутри грядки: координаты относительно левого верхнего угла грядки, в метрах. */
data class BedPlanting(
    val id: Long = 0,
    val bedId: Long,
    val cropId: Long,
    val x: Float,
    val y: Float,
    val radius: Float = 0.14f,
    val note: String = "",
    val auto: Boolean = false
)

data class ChatMessage(
    val id: Long = 0,
    val role: String = "user",
    val text: String = "",
    val imageBase64: String = "",
    val createdAt: Long = 0L
)

/** Одно растение в автоматическом плане рассадки (координаты в метрах внутри грядки). */
data class PlantedSlot(
    val cropId: Long,
    val name: String,
    val x: Float,
    val y: Float,
    val radius: Float = 0.14f,
    val rowLabel: String = "",
    val reason: String = ""
)

data class PlanConflict(
    val cropName: String,
    val withName: String = "",
    val reason: String
)

data class CompanionPlan(
    val slots: List<PlantedSlot> = emptyList(),
    val conflicts: List<PlanConflict> = emptyList(),
    val summary: String = "",
    val sources: List<String> = emptyList(),
    val online: Boolean = false
)
