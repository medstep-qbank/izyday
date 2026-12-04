package app.izyday.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.izyday.R
import app.izyday.core.BishkekTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekScreen(vm: AppViewModel, onOpen: (String) -> Unit, onAdd: (String) -> Unit) {
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    val weeks by vm.weeks.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    var offset by rememberSaveable { mutableIntStateOf(0) }

    val today = BishkekTime.today()
    val monday = BishkekTime.mondayOf(today).plusWeeks(offset.toLong())
    val sunday = monday.plusDays(6)
    val inWeek = lessons.filter { it.date >= monday.toString() && it.date <= sunday.toString() }
    val loaded = weeks.find { it.monday == monday.toString() }

    Scaffold(floatingActionButton = {
        FloatingActionButton(onClick = { onAdd(maxOf(today, monday).toString()) }) { Icon(Icons.Filled.Add, stringResource(R.string.add_lesson)) }
    }) { pad ->
        PullToRefreshBox(isRefreshing = syncing, onRefresh = { vm.sync() }, modifier = Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { offset-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_week)) }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.week_range, shortDate(monday), shortDate(sunday)), style = MaterialTheme.typography.titleMedium)
                            if (offset != 0) TextButton(onClick = { offset = 0 }) { Text(stringResource(R.string.this_week)) }
                        }
                        IconButton(onClick = { offset++ }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_week)) }
                    }
                }
                if (inWeek.isEmpty()) item {
                    Text(
                        loaded?.message ?: stringResource(if (loaded == null) R.string.week_not_loaded else R.string.week_empty),
                        Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                for ((date, dayLessons) in inWeek.groupBy { it.date }) {
                    item(key = "h$date") {
                        Text(
                            dayTitle(date).replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.titleSmall,
                            color = if (date == today.toString()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        )
                    }
                    items(dayLessons, key = { it.id }) { LessonRow(it) { onOpen(it.id) } }
                }
            }
        }
    }
}
