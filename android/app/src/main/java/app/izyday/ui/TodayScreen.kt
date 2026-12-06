package app.izyday.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.izyday.R
import app.izyday.core.BishkekTime
import app.izyday.core.Road
import app.izyday.core.ShownLesson
import app.izyday.core.leaveFor
import app.izyday.core.nowAndNext
import app.izyday.widget.Widgets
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

private fun minutesUntil(now: Instant, target: Instant) = Duration.between(now, target).toMinutes().coerceAtLeast(0) + 1

/** Заголовок экрана: крупное приветствие/название, подзаголовок, кнопка «обновить». */
@Composable
fun ScreenHeader(title: String, sub: String, vm: AppViewModel, chip: String? = null) {
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 16.dp, top = 16.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                chip?.let {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
        FilledTonalIconButton(onClick = { vm.sync() }, enabled = !syncing, shape = RoundedCornerShape(14.dp),
            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
            if (syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Icon(Icons.Outlined.Refresh, stringResource(R.string.sync_now))
        }
    }
}

@Composable
private fun greeting(now: Instant): String {
    val h = now.atZone(BishkekTime.ZONE).hour
    return stringResource(when { h < 5 -> R.string.greet_night; h < 12 -> R.string.greet_morning; h < 18 -> R.string.greet_day; else -> R.string.greet_evening })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(vm: AppViewModel, onOpen: (String) -> Unit) {
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val buildings by vm.buildings.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val now = rememberNow()
    val today = BishkekTime.today(now).toString()
    val (current, next) = nowAndNext(lessons, now)
    val nextToday = next?.takeIf { it.date == today }
    val todays = lessons.filter { it.date == today }
    val road = settings?.road ?: Road()
    val leaveOf = { l: ShownLesson -> leaveFor(l, lessons, buildings, road) }

    PullToRefreshBox(isRefreshing = syncing, onRefresh = { vm.sync() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { ScreenHeader(greeting(now), longDayTitle(today), vm, chip = settings?.groupTitle) }
            item { SyncStatus(vm) }
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    when {
                        current != null -> NowHero(current, now, onOpen)
                        nextToday != null -> NextHero(nextToday, leaveOf(nextToday), now, onOpen) { a -> openAddress(context, a) }
                        else -> FreeHero(todays.isNotEmpty(), next, today)
                    }
                }
            }
            if (current != null) item {
                if (nextToday != null) {
                    SectionTitle(stringResource(R.string.later))
                    val lv = leaveOf(nextToday)
                    SoftCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp), onClick = { onOpen(nextToday.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(nextToday.startTime, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(nextToday.subject, fontWeight = FontWeight.Bold)
                                if (nextToday.place().isNotEmpty()) Text(nextToday.place(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                lv?.let { Text(stringResource(R.string.leave_at, Widgets.fmt(it.at)), color = Izy.Accent, fontWeight = FontWeight.ExtraBold) }
                            }
                        }
                    }
                } else Text(stringResource(R.string.last_today), Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                val last = settings?.lastSync ?: 0
                SectionTitle(stringResource(R.string.today_section), if (last > 0) stringResource(R.string.updated_short, Widgets.fmt(Instant.ofEpochMilli(last))) else null)
            }
            if (todays.isEmpty()) item { EmptyState("☕️", stringResource(R.string.no_lessons_today)) }
            items(todays, key = { it.id }) { LessonRow(it, now) { onOpen(it.id) } }
        }
    }
}

@Composable
fun SectionTitle(text: String, aside: String? = null) = Row(
    Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
    aside?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
fun EmptyState(emoji: String, text: String) = Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(emoji, fontSize = 42.sp)
    Spacer(Modifier.height(6.dp))
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun HeroPlace(l: ShownLesson) {
    if (l.place().isEmpty()) return
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Place, null, Modifier.size(17.dp), tint = Color.White.copy(alpha = .9f))
        Spacer(Modifier.width(6.dp))
        Text(l.place(), color = Color.White.copy(alpha = .92f))
    }
}

@Composable
private fun HeroBig(value: String, caption: String) = Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.Bottom) {
    Text(value, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.2).sp, lineHeight = 42.sp)
    Spacer(Modifier.width(10.dp))
    Text(caption, color = Color.White.copy(alpha = .85f), modifier = Modifier.padding(bottom = 6.dp))
}

@Composable
private fun NowHero(l: ShownLesson, now: Instant, onOpen: (String) -> Unit) {
    val start = BishkekTime.instantOf(l.date, l.startTime)
    val end = BishkekTime.instantOf(l.date, l.endTime)
    HeroCard(onClick = { onOpen(l.id) }) {
        HeroLabel(stringResource(R.string.now_going), live = true)
        Text(l.subject, color = Color.White, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 14.dp))
        HeroPlace(l)
        HeroBig(durationText(minutesUntil(now, end)), stringResource(R.string.until, l.endTime))
        val progress = (Duration.between(start, now).toMillis().toFloat() / Duration.between(start, end).toMillis()).coerceIn(0f, 1f)
        LinearProgressIndicator(
            progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(8.dp).clip(RoundedCornerShape(8.dp)),
            color = Color.White, trackColor = Color.White.copy(alpha = .25f), drawStopIndicator = {},
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NextHero(l: ShownLesson, leave: app.izyday.core.Leave?, now: Instant, onOpen: (String) -> Unit, onRoute: (String) -> Unit) {
    val context = LocalContext.current
    val start = BishkekTime.instantOf(l.date, l.startTime)
    HeroCard(onClick = { onOpen(l.id) }) {
        HeroLabel(stringResource(R.string.next_pair_at, l.startTime))
        Text(l.subject, color = Color.White, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 14.dp))
        HeroPlace(l)
        HeroBig(durationText(minutesUntil(now, start)), stringResource(R.string.until_start))
        if (leave != null || l.address != null) FlowRow(
            Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            leave?.let {
                LeavePill(
                    stringResource(R.string.leave_at, Widgets.fmt(it.at)),
                    if (it.at.isAfter(now)) stringResource(R.string.in_minutes, durationText(minutesUntil(now, it.at))) else stringResource(R.string.leave_now),
                )
            }
            l.address?.let { a -> GhostPill(stringResource(R.string.route)) { onRoute(a) } }
            leave?.routes?.let { GhostPill(stringResource(R.string.bus_pill, it)) { openBusTracker(context) } }
        }
    }
}

@Composable
private fun FreeHero(hadLessons: Boolean, next: ShownLesson?, today: String) = HeroCard(brush = Izy.Calm) {
    HeroLabel(stringResource(R.string.free))
    Text(
        stringResource(if (hadLessons) R.string.no_more_today_fun else R.string.no_today_fun),
        color = Color.White, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 14.dp),
    )
    Text(
        when {
            next == null -> stringResource(R.string.no_lessons_ahead)
            LocalDate.parse(next.date) == LocalDate.parse(today).plusDays(1) ->
                stringResource(R.string.next_day_first, stringResource(R.string.tomorrow), next.startTime) + " · " + next.subject
            else -> stringResource(R.string.next_day_first, dayTitle(next.date).replaceFirstChar { it.uppercase() }, next.startTime) + " · " + next.subject
        },
        color = Color.White.copy(alpha = .92f), modifier = Modifier.padding(top = 4.dp),
    )
}

/** Объявление, ошибка синхронизации, предупреждение о старых данных. */
@Composable
fun SyncStatus(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val meta by vm.meta.collectAsStateWithLifecycle()
    val last = settings?.lastSync ?: 0
    val banners = buildList {
        meta?.announcement?.takeIf { it.isNotBlank() }?.let { add("📣 $it" to MaterialTheme.colorScheme.surfaceContainerLowest) }
        error?.let { add(stringResource(R.string.sync_failed, it) to Izy.Danger.copy(alpha = .14f)) }
        if (last != 0L && System.currentTimeMillis() - last > 8 * 86400_000L) add(stringResource(R.string.stale_warning) to Izy.Amber.copy(alpha = .16f))
    }
    for ((text, bg) in banners) Text(
        text, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp).clip(RoundedCornerShape(14.dp)).background(bg).padding(12.dp),
    )
}
