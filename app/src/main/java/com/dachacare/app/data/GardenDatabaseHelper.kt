package com.dachacare.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Локальная база данных: справочник культур, календарь сроков и журнал событий. */
class GardenDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "dacha_care.db"
        private const val DATABASE_VERSION = 3
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE crops (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL UNIQUE,
                latin TEXT NOT NULL DEFAULT '',
                category TEXT NOT NULL,
                spacing_cm TEXT NOT NULL DEFAULT '',
                row_spacing_cm TEXT NOT NULL DEFAULT '',
                planting_depth_cm TEXT NOT NULL DEFAULT '',
                sunlight TEXT NOT NULL DEFAULT '',
                soil TEXT NOT NULL DEFAULT '',
                variety TEXT NOT NULL DEFAULT '',
                spacing_notes TEXT NOT NULL DEFAULT '',
                care_notes TEXT NOT NULL DEFAULT '',
                seed_months TEXT NOT NULL DEFAULT '',
                harvest_months TEXT NOT NULL DEFAULT '',
                icon_key TEXT NOT NULL DEFAULT 'ic_sprout',
                updated_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE crop_calendar (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                crop_id INTEGER NOT NULL,
                action TEXT NOT NULL,
                months TEXT NOT NULL DEFAULT '',
                description TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_calendar_crop ON crop_calendar(crop_id)")
        db.execSQL(
            """
            CREATE TABLE treatments (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                crop_id INTEGER NOT NULL,
                purpose TEXT NOT NULL,
                target TEXT NOT NULL DEFAULT '',
                product TEXT NOT NULL DEFAULT '',
                timing TEXT NOT NULL DEFAULT '',
                notes TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_treatments_crop ON treatments(crop_id)")
        db.execSQL(
            """
            CREATE TABLE events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                crop_id INTEGER NOT NULL,
                action TEXT NOT NULL,
                fertilizer TEXT NOT NULL DEFAULT '',
                event_date TEXT NOT NULL,
                notes TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_events_crop_date ON events(crop_id, event_date)")
        db.execSQL(
            """
            CREATE TABLE settings (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )

        db.beginTransaction()
        try {
            for (crop in SeedData.CROPS) {
                val values = ContentValues().apply {
                    put("name", crop.name)
                    put("latin", crop.latin)
                    put("category", crop.category)
                    put("spacing_cm", crop.spacingCm)
                    put("row_spacing_cm", crop.rowSpacingCm)
                    put("planting_depth_cm", crop.plantingDepthCm)
                    put("sunlight", crop.sunlight)
                    put("soil", crop.soil)
                    put("variety", crop.variety)
                    put("spacing_notes", crop.spacingNotes)
                    put("care_notes", crop.careNotes)
                    put("seed_months", crop.seedMonths)
                    put("harvest_months", crop.harvestMonths)
                    put("icon_key", crop.iconKey)
                }
                val cropId = db.insert("crops", null, values)
                if (cropId <= 0) continue

                val treatmentMonths = if (crop.category == "fruit") "4,5,6,7,8" else "5,6,7,8"
                insertCalendar(db, cropId, ActionType.SEEDLING.key, crop.seedMonths,
                    "Посев / посадка по рекомендуемым срокам")
                insertCalendar(db, cropId, ActionType.PRICKING.key, crop.seedMonths,
                    if (crop.category == "fruit") "Для саженцев пикировка не требуется" else "Через 2–3 недели после всходов")
                insertCalendar(db, cropId, ActionType.PLANTING.key,
                    if (crop.category == "fruit") crop.seedMonths else harvestMonthsForPlanting(crop.seedMonths),
                    if (crop.category == "fruit") "Высадка саженца на постоянное место" else "Высадка рассады в открытый грунт или теплицу")
                insertCareCalendar(db, cropId, crop)
                insertCalendar(db, cropId, ActionType.TREATMENT.key, treatmentMonths,
                    "Профилактическая обработка и подкормка по потребности")
                insertCalendar(db, cropId, ActionType.HARVEST.key, crop.harvestMonths,
                    if (crop.category == "flower") "Срезка цветов / цветение" else "Уборка урожая")
            }
            seedTreatments(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Календарные записи про обрезку, прищипывание и пасынкование из офлайн-справочника. */
    private fun insertCareCalendar(db: SQLiteDatabase, cropId: Long, crop: Crop) {
        val guide = CareSeedData.guideFor(crop)
        db.delete("crop_calendar", "crop_id = ? AND action IN (?, ?)", arrayOf(
            cropId.toString(),
            ActionType.PRUNING.key,
            ActionType.GROWTH_CARE.key
        ))
        insertCalendar(db, cropId, ActionType.GROWTH_CARE.key, guide.growthMonths, guide.growthCare)
        insertCalendar(db, cropId, ActionType.PRUNING.key, guide.pruningMonths, guide.pruning)
    }

    private fun seedTreatments(db: SQLiteDatabase) {
        db.delete("treatments", null, null)
        db.query("crops", arrayOf("id", "name", "category"), null, null, null, null, "id ASC").use { c ->
            while (c.moveToNext()) {
                val cropId = c.getLong(0)
                val crop = Crop(
                    id = cropId,
                    name = c.getString(1),
                    category = c.getString(2)
                )
                for (tr in TreatmentSeedData.treatmentsFor(crop)) {
                    db.insert("treatments", null, ContentValues().apply {
                        put("crop_id", cropId)
                        put("purpose", tr.purpose)
                        put("target", tr.target)
                        put("product", tr.product)
                        put("timing", tr.timing)
                        put("notes", tr.notes)
                    })
                }
            }
        }
    }

    private fun harvestMonthsForPlanting(seedMonths: String): String {
        val months = seedMonths.split(",").mapNotNull { it.trim().toIntOrNull() }
        if (months.isEmpty()) return ""
        return months.map { (it + 1).coerceAtMost(12) }.distinct().joinToString(",")
    }

    private fun insertCalendar(
        db: SQLiteDatabase,
        cropId: Long,
        action: String,
        months: String,
        description: String
    ) {
        db.insert("crop_calendar", null, ContentValues().apply {
            put("crop_id", cropId)
            put("action", action)
            put("months", months)
            put("description", description)
        })
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS treatments (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    crop_id INTEGER NOT NULL,
                    purpose TEXT NOT NULL,
                    target TEXT NOT NULL DEFAULT '',
                    product TEXT NOT NULL DEFAULT '',
                    timing TEXT NOT NULL DEFAULT '',
                    notes TEXT NOT NULL DEFAULT ''
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_treatments_crop ON treatments(crop_id)")
            db.beginTransaction()
            try {
                seedTreatments(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        if (oldVersion < 3) {
            db.beginTransaction()
            try {
                db.query("crops", arrayOf("id", "name", "category"), null, null, null, null, "id ASC").use { c ->
                    while (c.moveToNext()) {
                        insertCareCalendar(db, c.getLong(0), Crop(
                            name = c.getString(1),
                            category = c.getString(2)
                        ))
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun getAllCrops(): List<Crop> {
        val result = mutableListOf<Crop>()
        readableDatabase.query("crops", null, null, null, null, null, "name COLLATE NOCASE").use { c ->
            val iName = c.getColumnIndex("name")
            while (c.moveToNext()) {
                result.add(
                    Crop(
                        id = c.getLong(c.getColumnIndex("id")),
                        name = c.getString(iName),
                        latin = c.getString(c.getColumnIndex("latin")),
                        category = c.getString(c.getColumnIndex("category")),
                        spacingCm = c.getString(c.getColumnIndex("spacing_cm")),
                        rowSpacingCm = c.getString(c.getColumnIndex("row_spacing_cm")),
                        plantingDepthCm = c.getString(c.getColumnIndex("planting_depth_cm")),
                        sunlight = c.getString(c.getColumnIndex("sunlight")),
                        soil = c.getString(c.getColumnIndex("soil")),
                        variety = c.getString(c.getColumnIndex("variety")),
                        spacingNotes = c.getString(c.getColumnIndex("spacing_notes")),
                        careNotes = c.getString(c.getColumnIndex("care_notes")),
                        seedMonths = c.getString(c.getColumnIndex("seed_months")),
                        harvestMonths = c.getString(c.getColumnIndex("harvest_months")),
                        iconKey = c.getString(c.getColumnIndex("icon_key"))
                    )
                )
            }
        }
        return result
    }

    fun getCrop(cropId: Long): Crop? = getAllCrops().firstOrNull { it.id == cropId }

    fun updateCropSpacing(cropId: Long, spacingCm: String, notes: String? = null) {
        writableDatabase.update("crops", ContentValues().apply {
            put("spacing_cm", spacingCm)
            if (notes != null) put("spacing_notes", notes)
            put("updated_at", System.currentTimeMillis())
        }, "id = ?", arrayOf(cropId.toString()))
    }

    fun updateCropVariety(cropId: Long, variety: String) {
        writableDatabase.update("crops", ContentValues().apply {
            put("variety", variety)
            put("updated_at", System.currentTimeMillis())
        }, "id = ?", arrayOf(cropId.toString()))
    }

    fun getEvents(cropId: Long? = null, action: String? = null): List<GardenEvent> {
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (cropId != null && cropId > 0) {
            where.add("crop_id = ?")
            args.add(cropId.toString())
        }
        if (action != null) {
            where.add("action = ?")
            args.add(action)
        }
        val clause = if (where.isEmpty()) null else where.joinToString(" AND ")
        val result = mutableListOf<GardenEvent>()
        readableDatabase.query(
            "events", null, clause, args.toTypedArray(), null, null,
            "event_date DESC, id DESC"
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    GardenEvent(
                        id = c.getLong(c.getColumnIndex("id")),
                        cropId = c.getLong(c.getColumnIndex("crop_id")),
                        action = c.getString(c.getColumnIndex("action")),
                        fertilizer = c.getString(c.getColumnIndex("fertilizer")),
                        eventDate = c.getString(c.getColumnIndex("event_date")),
                        notes = c.getString(c.getColumnIndex("notes"))
                    )
                )
            }
        }
        return result
    }

    /** Журнал сразу по нескольким выбранным культурам. */
    fun getEventsForCrops(cropIds: Collection<Long>, action: String? = null): List<GardenEvent> {
        if (cropIds.isEmpty()) return emptyList()
        val ids = cropIds.distinct()
        val placeholders = ids.joinToString(",") { "?" }
        val where = mutableListOf("crop_id IN ($placeholders)")
        val args = ids.map { it.toString() }.toMutableList()
        if (action != null) {
            where.add("action = ?")
            args.add(action)
        }
        val result = mutableListOf<GardenEvent>()
        readableDatabase.query(
            "events", null, where.joinToString(" AND "), args.toTypedArray(), null, null,
            "event_date DESC, id DESC"
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    GardenEvent(
                        id = c.getLong(c.getColumnIndex("id")),
                        cropId = c.getLong(c.getColumnIndex("crop_id")),
                        action = c.getString(c.getColumnIndex("action")),
                        fertilizer = c.getString(c.getColumnIndex("fertilizer")),
                        eventDate = c.getString(c.getColumnIndex("event_date")),
                        notes = c.getString(c.getColumnIndex("notes"))
                    )
                )
            }
        }
        return result
    }

    fun addEvent(event: GardenEvent): Long = writableDatabase.insert("events", null, ContentValues().apply {
        put("crop_id", event.cropId)
        put("action", event.action)
        put("fertilizer", event.fertilizer)
        put("event_date", event.eventDate)
        put("notes", event.notes)
        put("created_at", System.currentTimeMillis())
    })

    fun deleteEvent(eventId: Long): Int =
        writableDatabase.delete("events", "id = ?", arrayOf(eventId.toString()))

    fun getCalendar(cropId: Long): List<CalendarEntry> {
        val result = mutableListOf<CalendarEntry>()
        readableDatabase.query(
            "crop_calendar", null, "crop_id = ?", arrayOf(cropId.toString()),
            null, null, "id ASC"
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    CalendarEntry(
                        id = c.getLong(c.getColumnIndex("id")),
                        cropId = c.getLong(c.getColumnIndex("crop_id")),
                        action = c.getString(c.getColumnIndex("action")),
                        months = c.getString(c.getColumnIndex("months")),
                        description = c.getString(c.getColumnIndex("description"))
                    )
                )
            }
        }
        return result
    }

    fun getCalendarForCrops(cropIds: Collection<Long>): List<CalendarEntry> =
        cropIds.distinct().flatMap { getCalendar(it) }

    fun getTreatments(cropId: Long): List<Treatment> {
        val result = mutableListOf<Treatment>()
        readableDatabase.query(
            "treatments", null, "crop_id = ?", arrayOf(cropId.toString()),
            null, null, "id ASC"
        ).use { c ->
            while (c.moveToNext()) {
                result.add(
                    Treatment(
                        id = c.getLong(c.getColumnIndex("id")),
                        cropId = c.getLong(c.getColumnIndex("crop_id")),
                        purpose = c.getString(c.getColumnIndex("purpose")),
                        target = c.getString(c.getColumnIndex("target")),
                        product = c.getString(c.getColumnIndex("product")),
                        timing = c.getString(c.getColumnIndex("timing")),
                        notes = c.getString(c.getColumnIndex("notes"))
                    )
                )
            }
        }
        return result
    }

    fun getTreatmentsForCrops(cropIds: Collection<Long>): List<Treatment> =
        cropIds.distinct().flatMap { getTreatments(it) }

    fun getSetting(key: String, default: String = ""): String {
        readableDatabase.query(
            "settings", arrayOf("value"), "key = ?", arrayOf(key),
            null, null, null
        ).use { c ->
            return if (c.moveToFirst()) c.getString(0) else default
        }
    }

    fun putSetting(key: String, value: String) {
        writableDatabase.insertWithOnConflict(
            "settings", null, ContentValues().apply {
                put("key", key)
                put("value", value)
            }, SQLiteDatabase.CONFLICT_REPLACE
        )
    }
}
