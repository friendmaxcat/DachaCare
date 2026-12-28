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

/** Клиент серверного API: https://pubcraft.gt.tc/dacha.php (MySQL на хостинге). */
class RemoteApi(private val endpoint: String = DEFAULT_ENDPOINT) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun call(action: String, vararg params: Pair<String, String>): JSONObject =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().put("action", action)
            params.forEach { (key, value) -> payload.put(key, value) }
            val request = Request.Builder()
                .url(endpoint)
                .post(payload.toString().toRequestBody(JSON_MEDIA))
                .build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrElse {
                    throw IOException("Ошибка сервера (HTTP ${response.code}): ${text.take(160)}")
                }
                if (!json.optBoolean("ok", false)) {
                    throw IOException(json.optString("error", "Ошибка сервера"))
                }
                json
            }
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
            card = res.optString("card", GardenDatabaseHelper.PAYMENT_CARD)
        )
    }

    private suspend fun authCall(action: String, token: String): RemoteAuth {
        val res = call(action, "token" to token)
        return RemoteAuth(
            token = token,
            user = parseUser(res.getJSONObject("user")),
            price = res.optString("price", GardenDatabaseHelper.DEFAULT_SUB_PRICE),
            card = res.optString("card", GardenDatabaseHelper.PAYMENT_CARD)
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
        val card: String
    )

    companion object {
        const val DEFAULT_ENDPOINT = "https://pubcraft.gt.tc/dacha.php"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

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
