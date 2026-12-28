package com.dachacare.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import kotlinx.coroutines.launch
import com.dachacare.app.ui.components.SectionHeader
import com.dachacare.app.ui.theme.NightSurface
import com.dachacare.app.ui.theme.NightSurfaceVariant
import com.dachacare.app.ui.theme.SageLight
import com.dachacare.app.ui.theme.SagePrimary
import com.dachacare.app.ui.theme.TextPrimary
import com.dachacare.app.ui.theme.TextSecondary
import com.dachacare.app.util.formatMillis

@Composable
fun SubscriptionScreen(
    container: AppContainer,
    user: UserAccount,
    onAccessGranted: (UserAccount) -> Unit,
    onLogout: () -> Unit
) {
    var price by remember { mutableStateOf(GardenDatabaseHelper.DEFAULT_SUB_PRICE) }
    var comment by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    var requests by remember { mutableStateOf(emptyList<SubscriptionRequest>()) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val token = container.prefs.authToken

    fun refresh() {
        scope.launch {
            runCatching {
                price = container.api.getPrice()
                requests = container.api.myRequests(token)
            }.onFailure { e ->
                notice = e.message ?: "Не удалось загрузить данные с сервера"
            }
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = NightSurface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield),
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = SagePrimary
                )
                Text(
                    "Подписка для «${user.login}»",
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Переведите ${price} ₽ на карту ${GardenDatabaseHelper.PAYMENT_CARD}, затем отправьте заявку. Администратор проверит оплату и одобрит доступ.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "Карта: ${GardenDatabaseHelper.PAYMENT_CARD}\nСумма: $price ₽ (устанавливает администратор)",
                    color = SageLight,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        OutlinedTextField(
            value = comment,
            onValueChange = { comment = it },
            label = { Text("Подтверждение оплаты (необязательно)") },
            placeholder = { Text("Последние 4 цифры перевода, дата, имя плательщика") },
            modifier = Modifier.fillMaxWidth(),
            maxLines = 2
        )

        Button(
            onClick = {
                busy = true
                scope.launch {
                    runCatching {
                        container.api.requestSubscription(token, comment)
                    }.onSuccess {
                        comment = ""
                        notice = "Заявка отправлена. Ожидайте одобрения администратором"
                        refresh()
                    }.onFailure { e ->
                        notice = e.message ?: "Не удалось отправить заявку"
                    }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(painter = painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(if (busy) "Отправка..." else "Отправить заявку на подписку")
        }

        Button(
            onClick = {
                busy = true
                scope.launch {
                    runCatching { container.api.me(token) }
                        .onSuccess { auth ->
                            if (container.db.hasActiveSubscription(auth.user)) {
                                onAccessGranted(auth.user)
                            } else {
                                notice = "Подписка ещё не одобрена"
                            }
                            refresh()
                        }
                        .onFailure { e -> notice = e.message ?: "Не удалось проверить статус" }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Проверить статус подписки")
        }

        notice?.let { MessageBanner(it) }

        SectionHeader(R.drawable.ic_database, "Ваши заявки (${requests.size})", Modifier.fillMaxWidth())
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
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = when (req.status) {
                                    "approved" -> "Одобрена"
                                    "rejected" -> "Отклонена"
                                    else -> "На рассмотрении"
                                } + " · ${req.amount} ₽ · ${formatMillis(req.createdAt)}",
                                color = TextPrimary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (req.comment.isNotBlank()) {
                                Text(req.comment, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        TextButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) {
            Text("Выйти из аккаунта")
        }
        Spacer(Modifier.height(12.dp))
    }
}
