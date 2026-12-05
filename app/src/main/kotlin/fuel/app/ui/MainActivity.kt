package fuel.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fuel.app.Graph
import fuel.app.tracking.TripService
import fuel.app.tracking.TripSource

class MainActivity : ComponentActivity() {
    companion object {
        const val ACTION_START_TRIP = "fuel.app.START_TRIP"
        const val EXTRA_SOURCE = "source"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Graph.init(this)
        if (savedInstanceState == null) handle(intent)
        setContent { App() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i?.action == ACTION_START_TRIP) {
            val src = i.getStringExtra(EXTRA_SOURCE)?.let { runCatching { TripSource.valueOf(it) }.getOrNull() }
            TripService.start(this, src ?: TripSource.MANUAL)
        }
    }
}

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("الرئيسية", Icons.Filled.Home),
    Log("السجل", Icons.Filled.DateRange),
    Maintenance("الصيانة", Icons.Filled.Build),
    Settings("الإعدادات", Icons.Filled.Settings),
}

@Composable
fun App() {
    FuelTheme {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            val s by Graph.settings.flow.collectAsStateWithLifecycle()
            Surface(color = MaterialTheme.colorScheme.background) {
                if (!s.onboarded) OnboardingScreen() else MainScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen() {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (tab == Tab.Home) "بنزيني" else tab.label) },
                actions = {
                    IconButton(onClick = { tab = Tab.Settings }) { Icon(Tab.Settings.icon, contentDescription = "الإعدادات") }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                listOf(Tab.Home, Tab.Log, Tab.Maintenance).forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                Tab.Home -> HomeScreen()
                Tab.Log -> LogScreen()
                Tab.Maintenance -> MaintenanceScreen()
                Tab.Settings -> SettingsScreen()
            }
        }
    }
}
