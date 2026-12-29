package com.dachacare.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dachacare.app.data.UserAccount
import com.dachacare.app.ui.AuthScreen
import com.dachacare.app.ui.ChatScreen
import com.dachacare.app.ui.CropsScreen
import com.dachacare.app.ui.EventsScreen
import com.dachacare.app.ui.MapScreen
import com.dachacare.app.ui.ProfileScreen
import com.dachacare.app.ui.SearchScreen
import com.dachacare.app.ui.SubscriptionScreen
import com.dachacare.app.ui.theme.DachaTheme
import com.dachacare.app.ui.theme.NightSurface
import com.dachacare.app.ui.theme.TextPrimary

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.parseColor("#0F1512")
        window.navigationBarColor = android.graphics.Color.parseColor("#0F1512")
        val container = (application as DachaApp).container
        setContent {
            DachaTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    DachaAppUi(container)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DachaAppUi(container: AppContainer) {
    var account by remember { mutableStateOf<UserAccount?>(null) }
    var checking by remember { mutableStateOf(true) }
    var tab by remember { mutableStateOf(0) }
    var searchSeed by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    var eventsSeed by remember { mutableStateOf(0L) }
    val user: UserAccount? = account

    LaunchedEffect(Unit) {
        val token = container.prefs.authToken
        if (token.isBlank()) {
            checking = false
            return@LaunchedEffect
        }
        runCatching { container.api.me(token) }
            .onSuccess {
                account = it.user
                if (it.user.region.isNotBlank()) container.prefs.region = it.user.region
                container.prefs.grokKey = it.grokKey
            }
            .onFailure { container.prefs.authToken = "" }
        checking = false
    }

    // Админ может сменить ключ на сервере — подхватываем его при переходе на Карту или ИИ-чат.
    LaunchedEffect(tab) {
        if (tab != 1 && tab != 2) return@LaunchedEffect
        val token = container.prefs.authToken
        if (token.isBlank()) return@LaunchedEffect
        runCatching { container.api.getGrokKey(token) }
            .onSuccess { container.prefs.grokKey = it }
    }

    if (checking) {
        Text(
            text = "Подключение к серверу...",
            color = TextPrimary,
            modifier = Modifier.padding(24.dp)
        )
        return
    }

    if (user == null) {
        AuthScreen(
            container = container,
            onAuthenticated = { account = it }
        )
        return
    }
    if (!container.db.hasActiveSubscription(user)) {
        SubscriptionScreen(
            container = container,
            user = user,
            onAccessGranted = { account = it },
            onLogout = {
                container.prefs.authToken = ""
                container.prefs.currentUserId = 0L
                account = null
            }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        color = TextPrimary
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = NightSurface
                ),
                navigationIcon = {
                    if (tab != 0) {
                        IconButton(onClick = { tab = 0 }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = "Назад к культурам"
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = NightSurface) {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_sprout),
                            contentDescription = null
                        )
                    },
                    label = { Text("Культуры") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_map),
                            contentDescription = null
                        )
                    },
                    label = { Text("Карта") }
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_chat),
                            contentDescription = null
                        )
                    },
                    label = { Text("ИИ-чат") }
                )
                NavigationBarItem(
                    selected = tab == 3,
                    onClick = { tab = 3 },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null
                        )
                    },
                    label = { Text("Поиск") }
                )
                NavigationBarItem(
                    selected = tab == 4,
                    onClick = { tab = 4 },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_calendar),
                            contentDescription = null
                        )
                    },
                    label = { Text("События") }
                )
                NavigationBarItem(
                    selected = tab == 5,
                    onClick = { tab = 5 },
                    icon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_info),
                            contentDescription = null
                        )
                    },
                    label = { Text("Профиль") }
                )
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> CropsScreen(
                    container = container,
                    onOpenSearch = { cropId, mode ->
                        searchSeed = cropId to mode
                        tab = 3
                    },
                    onOpenEvents = { cropId ->
                        eventsSeed = cropId
                        tab = 4
                    }
                )
                1 -> MapScreen(container = container)
                2 -> ChatScreen(container = container)
                3 -> androidx.compose.runtime.key(searchSeed) {
                    SearchScreen(
                        container = container,
                        initialCropId = searchSeed?.first ?: 0L,
                        initialMode = searchSeed?.second ?: 0
                    )
                }
                4 -> androidx.compose.runtime.key(eventsSeed) {
                    EventsScreen(
                        container = container,
                        initialCropId = eventsSeed
                    )
                }
                5 -> ProfileScreen(
                    container = container,
                    user = user,
                    onUserChanged = { account = it },
                    onLogout = {
                        container.prefs.currentUserId = 0L
                        account = null
                    }
                )
            }
        }
    }
}
