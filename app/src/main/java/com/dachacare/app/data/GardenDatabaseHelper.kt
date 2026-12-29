package com.dachacare.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest

/** Локальная база данных: справочник культур, календарь сроков и журнал событий. */
class GardenDatabaseHelper(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "dacha_care.db"
        private const val DATABASE_VERSION = 6
        const val ADMIN_LOGIN = "PublicCat"
        const val PAYMENT_CARD = "2200150268588719"
        const val DEFAULT_SUB_PRICE = "500"
        private const val KEY_SUB_PRICE = "subscription_price"
        private const val KEY_SUB_DAYS = "subscription_days"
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
        createAccountTables(db)
        createMapAndChatTables(db)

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

    private fun createAccountTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS users (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                login TEXT NOT NULL UNIQUE,
                password_hash TEXT NOT NULL,
                role TEXT NOT NULL DEFAULT 'user',
                region TEXT NOT NULL DEFAULT '',
                subscription_until INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS subscription_requests (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id INTEGER NOT NULL,
                amount TEXT NOT NULL DEFAULT '',
                card TEXT NOT NULL DEFAULT '',
                comment TEXT NOT NULL DEFAULT '',
                status TEXT NOT NULL DEFAULT 'pending',
                created_at INTEGER NOT NULL DEFAULT 0,
                reviewed_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_requests_user ON subscription_requests(user_id)")
    }

    private fun createMapAndChatTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS plot_objects (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL,
                name TEXT NOT NULL,
                x REAL NOT NULL,
                y REAL NOT NULL,
                width REAL NOT NULL,
                height REAL NOT NULL,
                note TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS bed_plantings (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                bed_id INTEGER NOT NULL,
                crop_id INTEGER NOT NULL,
                x REAL NOT NULL,
                y REAL NOT NULL,
                radius REAL NOT NULL DEFAULT 0.14,
                note TEXT NOT NULL DEFAULT '',
                auto INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_plantings_bed ON bed_plantings(bed_id)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS chat_messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                text TEXT NOT NULL DEFAULT '',
                image_base64 TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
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
        if (oldVersion < 4) {
            createAccountTables(db)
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
        if (oldVersion < 5) {
            // Новые рекомендации: удобрения для плодов и созревания
            db.beginTransaction()
            try {
                seedTreatments(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        if (oldVersion < 6) {
            createMapAndChatTables(db)
        }
    }

    // ---------- Аккаунты, подписка и заявки ----------

    fun hashPassword(password: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(("dacha-care-salt:$password").toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun createUser(login: String, password: String): Long? {
        val clean = login.trim()
        if (clean.isBlank() || password.isBlank()) return null
        if (getUserByLogin(clean) != null) return null
        val role = if (clean == ADMIN_LOGIN) "admin" else "user"
        val id = writableDatabase.insert("users", null, ContentValues().apply {
            put("login", clean)
            put("password_hash", hashPassword(password))
            put("role", role)
            put("region", "")
            put("subscription_until", 0L)
            put("created_at", System.currentTimeMillis())
        })
        return if (id > 0) id else null
    }

    fun getUserByLogin(login: String): UserAccount? {
        readableDatabase.query(
            "users", null, "login = ?", arrayOf(login.trim()), null, null, null
        ).use { c ->
            return if (c.moveToFirst()) readUser(c) else null
        }
    }

    fun getUserById(userId: Long): UserAccount? {
        if (userId <= 0) return null
        readableDatabase.query(
            "users", null, "id = ?", arrayOf(userId.toString()), null, null, null
        ).use { c ->
            return if (c.moveToFirst()) readUser(c) else null
        }
    }

    private fun readUser(c: android.database.Cursor): UserAccount = UserAccount(
        id = c.getLong(c.getColumnIndex("id")),
        login = c.getString(c.getColumnIndex("login")),
        passwordHash = c.getString(c.getColumnIndex("password_hash")),
        role = c.getString(c.getColumnIndex("role")),
        region = c.getString(c.getColumnIndex("region")),
        subscriptionUntil = c.getLong(c.getColumnIndex("subscription_until")),
        createdAt = c.getLong(c.getColumnIndex("created_at"))
    )

    fun hasActiveSubscription(user: UserAccount): Boolean =
        user.isAdmin || user.subscriptionUntil > System.currentTimeMillis()

    fun updateUserRegion(userId: Long, region: String) {
        writableDatabase.update("users", ContentValues().apply {
            put("region", region.trim())
        }, "id = ?", arrayOf(userId.toString()))
    }

    fun getSubscriptionPrice(): String = getSetting(KEY_SUB_PRICE, DEFAULT_SUB_PRICE)

    fun setSubscriptionPrice(price: String) {
        putSetting(KEY_SUB_PRICE, price.trim().ifBlank { DEFAULT_SUB_PRICE })
    }

    fun getSubscriptionDays(): Int =
        getSetting(KEY_SUB_DAYS, "30").toIntOrNull()?.coerceIn(1, 3650) ?: 30

    fun addSubscriptionRequest(userId: Long, comment: String = ""): Long =
        writableDatabase.insert("subscription_requests", null, ContentValues().apply {
            put("user_id", userId)
            put("amount", getSubscriptionPrice())
            put("card", PAYMENT_CARD)
            put("comment", comment.trim())
            put("status", "pending")
            put("created_at", System.currentTimeMillis())
            put("reviewed_at", 0L)
        })

    fun getSubscriptionRequests(status: String? = null, userId: Long? = null): List<SubscriptionRequest> {
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (status != null) {
            where.add("r.status = ?")
            args.add(status)
        }
        if (userId != null) {
            where.add("r.user_id = ?")
            args.add(userId.toString())
        }
        val clause = if (where.isEmpty()) null else where.joinToString(" AND ")
        val sql = buildString {
            append("SELECT r.*, u.login FROM subscription_requests r ")
            append("JOIN users u ON u.id = r.user_id")
            if (clause != null) append(" WHERE ").append(clause)
            append(" ORDER BY r.created_at DESC")
        }
        val result = mutableListOf<SubscriptionRequest>()
        readableDatabase.rawQuery(sql, args.toTypedArray()).use { c ->
            val iLogin = c.getColumnIndex("login")
            while (c.moveToNext()) {
                result.add(
                    SubscriptionRequest(
                        id = c.getLong(c.getColumnIndex("id")),
                        userId = c.getLong(c.getColumnIndex("user_id")),
                        userLogin = c.getString(iLogin),
                        amount = c.getString(c.getColumnIndex("amount")),
                        card = c.getString(c.getColumnIndex("card")),
                        comment = c.getString(c.getColumnIndex("comment")),
                        status = c.getString(c.getColumnIndex("status")),
                        createdAt = c.getLong(c.getColumnIndex("created_at")),
                        reviewedAt = c.getLong(c.getColumnIndex("reviewed_at"))
                    )
                )
            }
        }
        return result
    }

    fun reviewSubscriptionRequest(requestId: Long, approve: Boolean, adminId: Long): Boolean {
        val admin = getUserById(adminId) ?: return false
        if (!admin.isAdmin) return false
        val request = getSubscriptionRequests().firstOrNull { it.id == requestId } ?: return false
        val user = getUserById(request.userId) ?: return false
        val now = System.currentTimeMillis()
        val newStatus = if (approve) "approved" else "rejected"
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.update("subscription_requests", ContentValues().apply {
                put("status", newStatus)
                put("reviewed_at", now)
            }, "id = ?", arrayOf(requestId.toString()))
            if (approve) {
                val base = maxOf(user.subscriptionUntil, now)
                val until = base + getSubscriptionDays() * 24L * 60L * 60L * 1000L
                db.update("users", ContentValues().apply {
                    put("subscription_until", until)
                }, "id = ?", arrayOf(request.userId.toString()))
            }
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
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

    // ---------- Карта участка ----------

    fun getPlotObjects(): List<PlotObject> {
        val result = mutableListOf<PlotObject>()
        readableDatabase.query("plot_objects", null, null, null, null, null, "id ASC").use { c ->
            while (c.moveToNext()) {
                result.add(
                    PlotObject(
                        id = c.getLong(c.getColumnIndex("id")),
                        type = c.getString(c.getColumnIndex("type")),
                        name = c.getString(c.getColumnIndex("name")),
                        x = c.getFloat(c.getColumnIndex("x")),
                        y = c.getFloat(c.getColumnIndex("y")),
                        width = c.getFloat(c.getColumnIndex("width")),
                        height = c.getFloat(c.getColumnIndex("height")),
                        note = c.getString(c.getColumnIndex("note"))
                    )
                )
            }
        }
        return result
    }

    fun savePlotObject(obj: PlotObject): Long {
        val values = ContentValues().apply {
            put("type", obj.type)
            put("name", obj.name)
            put("x", obj.x)
            put("y", obj.y)
            put("width", obj.width)
            put("height", obj.height)
            put("note", obj.note)
        }
        return if (obj.id > 0) {
            writableDatabase.update("plot_objects", values, "id = ?", arrayOf(obj.id.toString()))
            obj.id
        } else {
            writableDatabase.insert("plot_objects", null, values)
        }
    }

    fun deletePlotObject(id: Long) {
        writableDatabase.delete("bed_plantings", "bed_id = ?", arrayOf(id.toString()))
        writableDatabase.delete("plot_objects", "id = ?", arrayOf(id.toString()))
    }

    fun getAllBedPlantings(): List<BedPlanting> {
        val result = mutableListOf<BedPlanting>()
        readableDatabase.query("bed_plantings", null, null, null, null, null, "id ASC").use { c ->
            while (c.moveToNext()) {
                result.add(
                    BedPlanting(
                        id = c.getLong(c.getColumnIndex("id")),
                        bedId = c.getLong(c.getColumnIndex("bed_id")),
                        cropId = c.getLong(c.getColumnIndex("crop_id")),
                        x = c.getFloat(c.getColumnIndex("x")),
                        y = c.getFloat(c.getColumnIndex("y")),
                        radius = c.getFloat(c.getColumnIndex("radius")),
                        note = c.getString(c.getColumnIndex("note")),
                        auto = c.getInt(c.getColumnIndex("auto")) != 0
                    )
                )
            }
        }
        return result
    }

    fun replaceBedPlantings(bedId: Long, plantings: List<BedPlanting>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("bed_plantings", "bed_id = ?", arrayOf(bedId.toString()))
            for (p in plantings) {
                db.insert("bed_plantings", null, ContentValues().apply {
                    put("bed_id", bedId)
                    put("crop_id", p.cropId)
                    put("x", p.x)
                    put("y", p.y)
                    put("radius", p.radius)
                    put("note", p.note)
                    put("auto", if (p.auto) 1 else 0)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---------- ИИ-чат ----------

    fun getChatMessages(): List<ChatMessage> {
        val result = mutableListOf<ChatMessage>()
        readableDatabase.query("chat_messages", null, null, null, null, null, "id ASC").use { c ->
            while (c.moveToNext()) {
                result.add(
                    ChatMessage(
                        id = c.getLong(c.getColumnIndex("id")),
                        role = c.getString(c.getColumnIndex("role")),
                        text = c.getString(c.getColumnIndex("text")),
                        imageBase64 = c.getString(c.getColumnIndex("image_base64")),
                        createdAt = c.getLong(c.getColumnIndex("created_at"))
                    )
                )
            }
        }
        return result
    }

    fun addChatMessage(message: ChatMessage): Long =
        writableDatabase.insert("chat_messages", null, ContentValues().apply {
            put("role", message.role)
            put("text", message.text)
            put("image_base64", message.imageBase64)
            put("created_at", if (message.createdAt > 0) message.createdAt else System.currentTimeMillis())
        })

    fun clearChatMessages() {
        writableDatabase.delete("chat_messages", null, null)
    }
}
