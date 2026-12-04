package app.izyday.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.izyday.R

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    /** Каждое нажатие на виджет/уведомление увеличивает счётчик — экран переключается на «Сегодня». */
    private val todayRequests = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { IzyTheme { Root(vm, todayRequests.intValue) } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_TODAY, false)) todayRequests.intValue++
    }

    override fun onResume() {
        super.onResume()
        app.izyday.widget.Widgets.refreshLater(this) // заодно чиним виджет, если будильник опоздал
        vm.bumpClock()
    }

    companion object { const val EXTRA_TODAY = "today" }
}

private enum class Tab(val title: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    TODAY(R.string.tab_today, Icons.Filled.Today),
    WEEK(R.string.tab_week, Icons.Filled.CalendarViewWeek),
    BUILDINGS(R.string.tab_buildings, Icons.Filled.Place),
    SETTINGS(R.string.tab_settings, Icons.Filled.Settings),
}

@Composable
private fun Root(vm: AppViewModel, todayRequests: Int) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val license by vm.license.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val s = settings ?: return // DataStore ещё читается
    val l = license ?: return

    Surface(Modifier.fillMaxSize()) {
        when {
            s.groupId == null -> Onboarding(vm)
            picking -> GroupPicker(vm, onDone = { picking = false }, onBack = { picking = false })
            !s.setupDone -> SetupSteps(vm)
            // доступ закончился — расписание скрыто, но правки и настройки остаются в базе
            l !is app.izyday.core.LicenseStatus.Active -> Paywall(vm, l)
            else -> Tabs(vm, todayRequests, onChangeGroup = { picking = true })
        }
    }
}

@Composable
private fun Tabs(vm: AppViewModel, todayRequests: Int, onChangeGroup: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    LaunchedEffect(todayRequests) { if (todayRequests > 0) tab = Tab.TODAY }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var newLessonDate by rememberSaveable { mutableStateOf<String?>(null) }
    val lessons by vm.lessons.collectAsStateWithLifecycle()

    Scaffold(
        bottomBar = {
            NavigationBar {
                for (t in Tab.entries) NavigationBarItem(
                    selected = tab == t, onClick = { tab = t },
                    icon = { Icon(t.icon, null) }, label = { Text(stringResource(t.title)) },
                )
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                Tab.TODAY -> TodayScreen(vm, onOpen = { openId = it })
                Tab.WEEK -> WeekScreen(vm, onOpen = { openId = it }, onAdd = { newLessonDate = it })
                Tab.BUILDINGS -> BuildingsScreen(vm)
                Tab.SETTINGS -> SettingsScreen(vm, onChangeGroup)
            }
        }
    }

    lessons.find { it.id == openId }?.let { l ->
        LessonDialog(vm, l, onEdit = { editId = l.id; openId = null }, onClose = { openId = null })
    }
    lessons.find { it.id == editId }?.let { l ->
        EditLessonDialog(vm, l, newDate = null, onClose = { editId = null })
    }
    newLessonDate?.let { d -> EditLessonDialog(vm, null, newDate = d, onClose = { newLessonDate = null }) }
}
