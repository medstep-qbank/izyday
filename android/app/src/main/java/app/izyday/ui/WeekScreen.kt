package app.izyday.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.izyday.R
import app.izyday.core.BishkekTime
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekScreen(vm: AppViewModel, onOpen: (String) -> Unit, onAdd: (String) -> Unit) {
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    val weeks by vm.weeks.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val now = rememberNow()

    val today = BishkekTime.today(now)
    val monday = BishkekTime.mondayOf(today).plusWeeks(offset.toLong())
    val days = (0L..5L).map { monday.plusDays(it) }
    // выбранный день: то, что нажали; иначе сегодня (на этой неделе) или понедельник
    val sel = picked?.let(LocalDate::parse)?.takeIf { it in days }
        ?: if (offset == 0 && today.dayOfWeek != DayOfWeek.SUNDAY) today else monday
    val dayLessons = lessons.filter { it.date == sel.toString() }
    val loaded = weeks.find { it.monday == monday.toString() }

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = syncing, onRefresh = { vm.sync() }, modifier = Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                item { ScreenHeader(stringResource(R.string.week_title), stringResource(R.string.week_range, shortDate(monday), shortDate(monday.plusDays(5))), vm) }
                item {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton({ offset--; picked = null }, shape = RoundedCornerShape(14.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_week))
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            if (offset == 0) Text(stringResource(R.string.this_week), fontWeight = FontWeight.Bold)
                            else AssistChip(onClick = { offset = 0; picked = null }, label = { Text(stringResource(R.string.this_week)) })
                        }
                        FilledTonalIconButton({ offset++; picked = null }, shape = RoundedCornerShape(14.dp),
                            colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_week))
                        }
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (d in days) {
                            val count = lessons.count { it.date == d.toString() && !it.cancelled }
                            DayTile(d, selected = d == sel, isToday = d == today, count = count, modifier = Modifier.weight(1f)) { picked = d.toString() }
                        }
                    }
                }
                item { SectionTitle(longDayTitle(sel.toString()).replaceFirstChar { it.uppercase() }) }
                if (dayLessons.isEmpty()) item {
                    EmptyState(if (loaded == null) "📭" else "🌿", loaded?.message ?: stringResource(if (loaded == null) R.string.week_not_loaded else R.string.day_empty))
                }
                items(dayLessons, key = { it.id }) { LessonRow(it, now) { onOpen(it.id) } }
            }
        }
        // градиентная кнопка «добавить пару»
        Box(
            Modifier.align(Alignment.BottomEnd).padding(18.dp).size(58.dp)
                .shadow(14.dp, RoundedCornerShape(20.dp), spotColor = Izy.Brand).clip(RoundedCornerShape(20.dp))
                .background(Izy.Hero).clickable { onAdd(maxOf(today, sel).toString()) },
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Add, stringResource(R.string.add_lesson), tint = Color.White, modifier = Modifier.size(28.dp)) }
    }
}

@Composable
private fun DayTile(d: LocalDate, selected: Boolean, isToday: Boolean, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val fg = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
    Column(
        modifier.shadow(if (selected) 10.dp else 4.dp, shape, spotColor = Izy.Brand.copy(alpha = .4f), ambientColor = Izy.Brand.copy(alpha = .2f))
            .clip(shape).then(if (selected) Modifier.background(Izy.Hero) else Modifier.background(MaterialTheme.colorScheme.surfaceContainerLowest))
            .clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            d.dayOfWeek.getDisplayName(TextStyle.SHORT, RU).uppercase(RU), fontSize = 11.sp, fontWeight = FontWeight.Bold,
            color = if (selected) Color.White.copy(alpha = .85f) else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            d.dayOfMonth.toString(), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold,
            color = if (isToday && !selected) Izy.Brand else fg,
        )
        Text("•".repeat(count.coerceAtMost(4)), fontSize = 10.sp, lineHeight = 10.sp, color = if (selected) Color.White else Izy.Brand)
    }
}
