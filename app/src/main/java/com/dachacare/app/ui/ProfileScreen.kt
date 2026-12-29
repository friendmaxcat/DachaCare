package com.dachacare.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dachacare.app.AppContainer
import com.dachacare.app.R
import com.dachacare.app.data.GardenDatabaseHelper
import com.dachacare.app.data.SubscriptionRequest
import com.dachacare.app.data.UserAccount
import com.dachacare.app.ui.components.MessageBanner
import com.dachacare.app.ui.components.SectionHeader
import com.dachacare.app.ui.theme.NightSurface
import com.dachacare.app.ui.theme.NightSurfaceVariant
import com.dachacare.app.ui.theme.SageLight
import com.dachacare.app.ui.theme.SagePrimary
import com.dachacare.app.ui.theme.TextPrimary
import com.dachacare.app.ui.theme.TextSecondary
import com.dachacare.app.util.formatMillis
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    container: AppContainer,
    user: UserAccount,
    onUserChanged: (UserAccount) -> Unit,
    onLogout: () -> Unit
) {
    var region by remember { mutableStateOf(user.region.ifBlank { container.prefs.region }) }
    var groqKey by remember { mutableStateOf("") }
    var aiStatus by remember { mutableStateOf("") }
    var price by remember { mutableStateOf(GardenDatabaseHelper.DEFAULT_SUB_PRICE) }
    var notice by remember { mutableStateOf<String?>(null) }
    var requests by remember { mutableStateOf(emptyList<SubscriptionRequest>()) }
    val scope = rememberCoroutineScope()
    val token = container.prefs.authToken

    fun refresh() {
        scope.launch {
            runCatching {
                price = container.api.getPrice()
                requests = if (user.isAdmin) container.api.listRequests(token) else container.api.myRequests(token)
                if (user.isAdmin) {
                    val status = container.api.aiStatus(token)
                    aiStatus = "Groq: ${if (status.optBoolean("groq_configured")) "подключён" else "не задан"} · " +
                        "резерв pubex5: ${if (status.optBoolean("fallback_configured")) "подключён" else "не задан"}"
                }
            }.onFailure { e ->
                notice = e.message ?: "Не удалось загрузить данные с сервера"
            }
        }
    }

    LaunchedEffect(user.id) { refresh() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(R.drawable.ic_sprout, "Профиль", Modifier.fillMaxWidth())

        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = NightSurface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${user.login}${if (user.isAdmin) " · администратор" else ""}",
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (user.isAdmin) {
                        "Доступ без ограничений"
                    } else {
                        "Подписка активна до ${formatMillis(user.subscriptionUntil)}"
                    },
                    color = SageLight,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        SectionHeader(R.drawable.ic_globe, "Область выращивания", Modifier.fillMaxWidth())
        OutlinedTextField(
            value = region,
            onValueChange = { region = it },
            label = { Text("Область / регион") },
            placeholder = { Text("Например: Ленинградская область") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = "По указанной области автоматически подбираются данные в карточке культуры: сроки, расстояние, сорта, уход и рекомендации из интернета (без Википедии).",
            color = TextSecondary,
            style = MaterialTheme.typography.bodySmall
        )
        Button(
            onClick = {
                scope.launch {
                    runCatching { container.api.setRegion(token, region) }
                        .onSuccess { updated ->
                            container.prefs.region = updated.region
                            onUserChanged(updated)
                            notice = "Область сохранена на сервере"
                        }
                        .onFailure { e -> notice = e.message ?: "Не удалось сохранить область" }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(painter = painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Сохранить область")
        }

        if (user.isAdmin) {
            HorizontalDivider(color = NightSurfaceVariant)
            SectionHeader(R.drawable.ic_shield, "Панель администратора", Modifier.fillMaxWidth())
            Text(
                text = "Реквизиты для оплаты подписки: карта ${GardenDatabaseHelper.PAYMENT_CARD}",
                color = SageLight,
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = price,
                onValueChange = { price = it },
                label = { Text("Сумма подписки, ₽") },
                placeholder = { Text(GardenDatabaseHelper.DEFAULT_SUB_PRICE) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    scope.launch {
                        runCatching { container.api.setPrice(token, price) }
                            .onSuccess { saved ->
                                price = saved
                                notice = "Сумма подписки установлена: $saved ₽"
                            }
                            .onFailure { e -> notice = e.message ?: "Не удалось сохранить сумму" }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Сохранить сумму подписки")
            }

            HorizontalDivider(color = NightSurfaceVariant)
            SectionHeader(R.drawable.ic_chat, "API-ключ Groq для ИИ", Modifier.fillMaxWidth())
            if (aiStatus.isNotBlank()) {
                Text(aiStatus, color = SageLight, style = MaterialTheme.typography.bodySmall)
            }
            Text(
                text = "Ключ Groq (console.groq.com/keys) хранится ТОЛЬКО на сервере и не передаётся в приложение. Если Groq недоступен или ключ отклонён, автоматически включается резервный ИИ pubex5. Пустое поле не меняет текущий ключ.",
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = groqKey,
                onValueChange = { groqKey = it },
                label = { Text("Ключ Groq (gsk_...)") },
                placeholder = { Text("gsk_...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        scope.launch {
                            runCatching { container.api.setGrokKey(token, groqKey.trim()) }
                                .onSuccess { status ->
                                    groqKey = ""
                                    aiStatus = "Groq: ${if (status.optBoolean("groq_configured")) "подключён" else "не задан"} · " +
                                        "резерв pubex5: ${if (status.optBoolean("fallback_configured")) "подключён" else "не задан"}"
                                    notice = "Ключ Groq сохранён на сервере"
                                }
                                .onFailure { e -> notice = e.message ?: "Не удалось сохранить ключ" }
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(painter = painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Сохранить ключ")
                }
                TextButton(
                    onClick = { groqKey = "" },
                    modifier = Modifier.align(Alignment.CenterVertically)
                ) {
                    Text("Очистить", color = TextSecondary)
                }
            }

            SectionHeader(R.drawable.ic_database, "Заявки на подписку (${requests.size})", Modifier.fillMaxWidth())
            if (requests.isEmpty()) {
                Text("Заявок пока нет", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    requests.forEach { req ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = NightSurfaceVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "${req.userLogin} · ${req.amount} ₽ · ${formatMillis(req.createdAt)}",
                                    color = TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = when (req.status) {
                                        "approved" -> "Одобрена"
                                        "rejected" -> "Отклонена"
                                        else -> "Ожидает решения"
                                    },
                                    color = SageLight,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                if (req.comment.isNotBlank()) {
                                    Text(req.comment, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                                }
                                if (req.status == "pending") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    runCatching {
                                                        container.api.reviewRequest(token, req.id, true)
                                                    }.onSuccess {
                                                        notice = "Подписка для «${req.userLogin}» одобрена"
                                                        refresh()
                                                    }.onFailure { e ->
                                                        notice = e.message ?: "Не удалось одобрить"
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Одобрить")
                                        }
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    runCatching {
                                                        container.api.reviewRequest(token, req.id, false)
                                                    }.onSuccess {
                                                        notice = "Заявка «${req.userLogin}» отклонена"
                                                        refresh()
                                                    }.onFailure { e ->
                                                        notice = e.message ?: "Не удалось отклонить"
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Отклонить")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        notice?.let { MessageBanner(it) }

        HorizontalDivider(color = NightSurfaceVariant)
        TextButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) {
            Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Выйти из аккаунта")
        }
        Spacer(Modifier.height(12.dp))
    }
}
