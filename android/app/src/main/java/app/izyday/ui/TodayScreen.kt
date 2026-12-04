package app.izyday.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.izyday.R
import app.izyday.core.BishkekTime
import app.izyday.core.ShownLesson
import app.izyday.core.nowAndNext
import app.izyday.core.leaveFor
import app.izyday.core.Road
import app.izyday.widget.Widgets
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Текущее время, обновляется раз в 30 секунд, пока экран открыт. */
@Composable
fun rememberNow(): Instant {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = Instant.now() } }
    return now
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(vm: AppViewModel, onOpen: (String) -> Unit) {
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val now = rememberNow()
    val today = BishkekTime.today(now).toString()
    val (current, next) = nowAndNext(lessons, now)
    val todays = lessons.filter { it.date == today }
    val buildings by vm.buildings.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val leave = next?.let { leaveFor(it, lessons, buildings, settings?.road ?: Road()) }

    PullToRefreshBox(isRefreshing = syncing, onRefresh = { vm.sync() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item { SyncStatus(vm) }
            item { LicenseBanner(vm) }
            item {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (current != null) BigCard(
                        label = stringResource(R.string.now_label), l = current, onOpen = onOpen,
                        extra = stringResource(R.string.until, current.endTime) + " · " + stringResource(
                            R.string.left_minutes, durationText(minutesUntil(now, current.date, current.endTime)),
                        ),
                    )
                    if (current != null && (next == null || next.date != today))
                        Text(stringResource(R.string.last_today), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (next != null && next.date == today) BigCard(
                        label = stringResource(R.string.next_label), l = next, onOpen = onOpen,
                        extra = next.startTime + " · " + stringResource(R.string.in_minutes, durationText(minutesUntil(now, next.date, next.startTime))),
                        leave = leave?.let {
                            val inMin = java.time.Duration.between(now, it.at).toMinutes()
                            stringResource(R.string.leave_at, Widgets.fmt(it.at)) +
                                (if (inMin > 0) " (" + stringResource(R.string.in_minutes, durationText(inMin)) + ")" else "") +
                                (it.routes?.let { r -> " · $r" } ?: "")
                        },
                        onRoute = next.address?.let { a -> { openAddress(context, a) } },
                    )
                    if (current == null && (next == null || next.date != today)) Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.no_more_today), style = MaterialTheme.typography.titleLarge)
                            val nd = next?.let { LocalDate.parse(it.date) }
                            Text(
                                when {
                                    next == null -> stringResource(R.string.no_lessons_ahead)
                                    nd == LocalDate.parse(today).plusDays(1) -> stringResource(R.string.next_day_first, stringResource(R.string.tomorrow), next.startTime)
                                    else -> stringResource(R.string.next_day_first, dayTitle(next.date).replaceFirstChar { it.uppercase() }, next.startTime)
                                },
                            )
                        }
                    }
                }
            }
            if (todays.isNotEmpty()) {
                item { Text(stringResource(R.string.today_all), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                items(todays, key = { it.id }) { LessonRow(it) { onOpen(it.id) } }
            }
        }
    }
}

private fun minutesUntil(now: Instant, date: String, time: String) =
    Duration.between(now, BishkekTime.instantOf(date, time)).toMinutes().coerceAtLeast(0) + 1

@Composable
private fun BigCard(label: String, l: ShownLesson, extra: String, onOpen: (String) -> Unit, leave: String? = null, onRoute: (() -> Unit)? = null) {
    Card(onClick = { onOpen(l.id) }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(l.subject, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (l.place().isNotEmpty()) Text(l.place())
            Text(extra, style = MaterialTheme.typography.bodyLarge)
            leave?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
            Badges(l)
            onRoute?.let { OutlinedButton(onClick = it) { Text(stringResource(R.string.route)) } }
        }
    }
}

/** «Обновлено: …», предупреждение о старых данных, ошибка синхронизации, объявление. */
@Composable
fun SyncStatus(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val meta by vm.meta.collectAsStateWithLifecycle()
    val last = settings?.lastSync ?: 0
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            if (last == 0L) stringResource(R.string.never_updated) else stringResource(R.string.updated_at, dateTime(last)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (last != 0L && System.currentTimeMillis() - last > 8 * 86400_000L)
            Text(stringResource(R.string.stale_warning), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        error?.let { Text(stringResource(R.string.sync_failed, it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        meta?.announcement?.takeIf { it.isNotBlank() }?.let {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(it, Modifier.padding(12.dp)) }
        }
    }
}
