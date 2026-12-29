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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.dachacare.app.AppContainer
import com.dachacare.app.R
import com.dachacare.app.data.GardenDatabaseHelper
import com.dachacare.app.data.UserAccount
import kotlinx.coroutines.launch
import com.dachacare.app.ui.components.MessageBanner
import com.dachacare.app.ui.theme.NightSurface
import com.dachacare.app.ui.theme.SageLight
import com.dachacare.app.ui.theme.SagePrimary
import com.dachacare.app.ui.theme.TextPrimary
import com.dachacare.app.ui.theme.TextSecondary

@Composable
fun AuthScreen(
    container: AppContainer,
    onAuthenticated: (UserAccount) -> Unit
) {
    var register by remember { mutableStateOf(false) }
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = NightSurface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sprout),
                    contentDescription = null,
                    modifier = Modifier.size(44.dp),
                    tint = SagePrimary
                )
                Text(
                    text = if (register) "Регистрация" else "Вход в аккаунт",
                    color = TextPrimary,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Доступ к справочнику, поиску и журналу событий предоставляется пользователям с аккаунтом и активной подпиской.",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        OutlinedTextField(
            value = login,
            onValueChange = { login = it; error = null },
            label = { Text("Логин") },
            placeholder = { Text("Например: Gardener") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; error = null },
            label = { Text("Пароль") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        if (register) {
            OutlinedTextField(
                value = confirm,
                onValueChange = { confirm = it; error = null },
                label = { Text("Повторите пароль") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Button(
            onClick = {
                if (login.isBlank() || password.isBlank()) {
                    error = "Введите логин и пароль"
                    return@Button
                }
                if (register && password != confirm) {
                    error = "Пароли не совпадают"
                    return@Button
                }
                busy = true
                error = null
                scope.launch {
                    runCatching {
                        if (register) container.api.register(login.trim(), password)
                        else container.api.login(login.trim(), password)
                    }.onSuccess { auth ->
                        container.prefs.authToken = auth.token
                        container.prefs.currentUserId = auth.user.id
                        container.prefs.grokKey = auth.grokKey
                        if (auth.user.region.isNotBlank()) container.prefs.region = auth.user.region
                        onAuthenticated(auth.user)
                    }.onFailure { e ->
                        error = e.message ?: "Не удалось связаться с сервером"
                    }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(painter = painterResource(if (register) R.drawable.ic_plus else R.drawable.ic_check),
                contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(if (busy) "Загрузка..." else if (register) "Зарегистрироваться" else "Войти")
        }

        if (register) {
            Text(
                text = "При регистрации с логином ${GardenDatabaseHelper.ADMIN_LOGIN} создаётся аккаунт администратора.",
                color = SageLight,
                style = MaterialTheme.typography.bodySmall
            )
        }

        error?.let { MessageBanner(it, isError = true) }

        TextButton(onClick = {
            register = !register
            error = null
        }) {
            Text(if (register) "Уже есть аккаунт? Войти" else "Нет аккаунта? Зарегистрироваться")
        }
        Spacer(Modifier.height(12.dp))
    }
}
