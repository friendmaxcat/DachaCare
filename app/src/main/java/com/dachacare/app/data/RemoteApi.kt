package com.dachacare.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Клиент серверного API: https://pubcraft.gt.tc/dacha.php (MySQL на хостинге). */
class RemoteApi(private val endpoint: String = DEFAULT_ENDPOINT) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** Cookie проверки браузера InfinityFree (aes.js), решается автоматически. */
    private var testCookie: String = ""

    suspend fun call(action: String, vararg params: Pair<String, String>): JSONObject =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().put("action", action)
            params.forEach { (key, value) -> payload.put(key, value) }
            val body = payload.toString().toRequestBody(JSON_MEDIA)
            var attempts = 0
            while (attempts < 3) {
                attempts++
                val url = if (testCookie.isNotBlank()) {
                    if (endpoint.contains("?")) "$endpoint&i=1" else "$endpoint?i=1"
                } else endpoint
                val builder = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .post(body)
                if (testCookie.isNotBlank()) {
                    builder.header("Cookie", "__test=$testCookie")
                }
                val response = client.newCall(builder.build()).execute()
                try {
                    val text = response.body?.string().orEmpty()
                    if (text.contains("/aes.js") || text.contains("slowAES")) {
                        if (!solveChallenge(text)) {
                            throw IOException("Сервер требует проверку браузера")
                        }
                        continue
                    }
                    val json = runCatching { JSONObject(text) }.getOrElse {
                        throw IOException("Ошибка сервера (HTTP ${response.code}): ${text.take(160)}")
                    }
                    if (!json.optBoolean("ok", false)) {
                        throw IOException(json.optString("error", "Ошибка сервера"))
                    }
                    return@withContext json
                } finally {
                    response.close()
                }
            }
            throw IOException("Сервер требует проверку браузера")
        }

    /** Решает JS-проверку InfinityFree: AES-128/CBC (/aes.js) → cookie __test. */
    private fun solveChallenge(html: String): Boolean {
        val parts = HEX_ARG_REGEX.findAll(html).map { it.groupValues[1] }.toList()
        if (parts.size < 3) return false
        val (aHex, bHex, cHex) = parts
        return runCatching {
            val cipher = Cipher.getInstance("AES/CBC/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(hexToBytes(aHex), "AES"),
                IvParameterSpec(hexToBytes(bHex))
            )
            testCookie = bytesToHex(cipher.doFinal(hexToBytes(cHex)))
            testCookie.isNotBlank()
        }.getOrDefault(false)
    }

    suspend fun register(login: String, password: String): RemoteAuth = authCall("register", login, password)

    suspend fun login(login: String, password: String): RemoteAuth = authCall("login", login, password)

    suspend fun me(token: String): RemoteAuth = authCall("me", token)

    private suspend fun authCall(action: String, login: String, password: String): RemoteAuth {
        val res = call(action, "login" to login, "password" to password)
        return RemoteAuth(
            token = res.optString("token"),
            user = parseUser(res.getJSONObject("user")),
            price = res.optString("price", GardenDatabaseHelper.DEFAULT_SUB_PRICE),
            card = res.optString("card", GardenDatabaseHelper.PAYMENT_CARD),
            grokKey = res.optString("grok_key")
        )
    }

    private suspend fun authCall(action: String, token: String): RemoteAuth {
        val res = call(action, "token" to token)
        return RemoteAuth(
            token = token,
            user = parseUser(res.getJSONObject("user")),
            price = res.optString("price", GardenDatabaseHelper.DEFAULT_SUB_PRICE),
            card = res.optString("card", GardenDatabaseHelper.PAYMENT_CARD),
            grokKey = res.optString("grok_key")
        )
    }

    suspend fun logout(token: String) {
        call("logout", "token" to token)
    }

    suspend fun setRegion(token: String, region: String): UserAccount {
        val res = call("set_region", "token" to token, "region" to region)
        return parseUser(res.getJSONObject("user"))
    }

    suspend fun getPrice(): String =
        call("get_price").optString("price", GardenDatabaseHelper.DEFAULT_SUB_PRICE)

    suspend fun setPrice(token: String, price: String): String =
        call("set_price", "token" to token, "price" to price)
            .optString("price", GardenDatabaseHelper.DEFAULT_SUB_PRICE)

    suspend fun getGrokKey(token: String): String =
        call("get_grok_key", "token" to token).optString("grok_key", "")

    suspend fun setGrokKey(token: String, key: String): String =
        call("set_grok_key", "token" to token, "key" to key).optString("grok_key", "")

    suspend fun requestSubscription(token: String, comment: String): JSONObject =
        call("request_subscription", "token" to token, "comment" to comment)

    suspend fun myRequests(token: String): List<SubscriptionRequest> =
        parseRequests(call("my_requests", "token" to token).optJSONArray("requests"))

    suspend fun listRequests(token: String): List<SubscriptionRequest> =
        parseRequests(call("list_requests", "token" to token).optJSONArray("requests"))

    suspend fun reviewRequest(token: String, id: Long, approve: Boolean) {
        call(
            "review_request",
            "token" to token,
            "id" to id.toString(),
            "approve" to if (approve) "1" else "0"
        )
    }

    data class RemoteAuth(
        val token: String,
        val user: UserAccount,
        val price: String,
        val card: String,
        val grokKey: String = ""
    )

    companion object {
        const val DEFAULT_ENDPOINT = "https://pubcraft.gt.tc/dacha.php"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val HEX_ARG_REGEX = Regex("toNumbers\\(\\s*[\"']([0-9a-fA-F]+)[\"']\\s*\\)")

        private fun hexToBytes(hex: String): ByteArray {
            val out = ByteArray(hex.length / 2)
            for (i in out.indices) {
                out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            return out
        }

        private fun bytesToHex(bytes: ByteArray): String =
            bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }

        fun parseUser(o: JSONObject): UserAccount = UserAccount(
            id = o.optLong("id"),
            login = o.optString("login"),
            role = o.optString("role", "user"),
            region = o.optString("region"),
            subscriptionUntil = o.optLong("subscription_until"),
            createdAt = o.optLong("created_at")
        )

        fun parseRequests(array: JSONArray?): List<SubscriptionRequest> {
            if (array == null) return emptyList()
            val result = mutableListOf<SubscriptionRequest>()
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                result.add(
                    SubscriptionRequest(
                        id = o.optLong("id"),
                        userId = o.optLong("user_id"),
                        userLogin = o.optString("user_login"),
                        amount = o.optString("amount"),
                        card = o.optString("card"),
                        comment = o.optString("comment"),
                        status = o.optString("status", "pending"),
                        createdAt = o.optLong("created_at"),
                        reviewedAt = o.optLong("reviewed_at")
                    )
                )
            }
            return result
        }
    }
}
