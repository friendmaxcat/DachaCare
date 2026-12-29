package com.dachacare.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import com.dachacare.app.ui.theme.SagePrimary
import com.dachacare.app.ui.theme.TextPrimary

private val TAB_ICONS = listOf(
    R.drawable.ic_sprout to "Культуры",
    R.drawable.ic_map to "Карта участка",
    R.drawable.ic_chat to "ИИ-чат",
    R.drawable.ic_search to "Поиск",
    R.drawable.ic_calendar to "События",
    R.drawable.ic_info to "Профиль"
)

private const val TAB_CROPS = 0
private const val TAB_MAP = 1
private const val TAB_CHAT = 2
private const val TAB_SEARCH = 3
private const val TAB_EVENTS = 4
private const val TAB_PROFILE = 5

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

@Composable
private fun DachaAppUi(container: AppContainer) {
    var account by remember { mutableStateOf<UserAccount?>(null) }
    var checking by remember { mutableStateOf(true) }
    var tab by remember { mutableStateOf(TAB_CROPS) }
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
            }
            .onFailure { container.prefs.authToken = "" }
        checking = false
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .background(NightSurface)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (tab != TAB_CROPS) {
                    IconButton(onClick = { tab = TAB_CROPS }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Назад к культурам",
                            tint = SagePrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.app_name),
                    color = TextPrimary,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = NightSurface,
                modifier = Modifier.height(54.dp)
            ) {
                TAB_ICONS.forEachIndexed { index, (icon, description) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = {
                            Icon(
                                painter = painterResource(icon),
                                contentDescription = description,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                TAB_CROPS -> CropsScreen(
                    container = container,
                    onOpenSearch = { cropId, mode ->
                        searchSeed = cropId to mode
                        tab = TAB_SEARCH
                    },
                    onOpenEvents = { cropId ->
                        eventsSeed = cropId
                        tab = TAB_EVENTS
                    }
                )
                TAB_MAP -> MapScreen(container = container)
                TAB_CHAT -> ChatScreen(container = container)
                TAB_SEARCH -> androidx.compose.runtime.key(searchSeed) {
                    SearchScreen(
                        container = container,
                        initialCropId = searchSeed?.first ?: 0L,
                        initialMode = searchSeed?.second ?: 0
                    )
                }
                TAB_EVENTS -> androidx.compose.runtime.key(eventsSeed) {
                    EventsScreen(
                        container = container,
                        initialCropId = eventsSeed
                    )
                }
                TAB_PROFILE -> ProfileScreen(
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
