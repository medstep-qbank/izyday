package app.izyday.ui

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.izyday.R
import app.izyday.core.Road
import app.izyday.core.TravelMode
import app.izyday.core.transferKey

val TravelMode.label: Int
    get() = when (this) {
        TravelMode.WALK -> R.string.mode_walk
        TravelMode.BUS -> R.string.mode_bus
        TravelMode.TAXI -> R.string.mode_taxi
        TravelMode.CAR -> R.string.mode_car
    }

@Composable
private fun MinutesField(label: String, value: Int?, onChange: (Int?) -> Unit, modifier: Modifier = Modifier) {
    // начальное значение берём один раз: сохранение идёт асинхронно и не должно перебивать набор
    var text by remember { mutableStateOf(value?.toString() ?: "") }
    OutlinedTextField(
        text, { t -> text = t.filter(Char::isDigit).take(3); onChange(text.toIntOrNull()) },
        label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

/** Настройка дороги. Используется и в первом запуске, и в настройках. */
@Composable
fun RoadEditor(vm: AppViewModel, modifier: Modifier = Modifier) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    val buildings by vm.buildings.collectAsStateWithLifecycle()
    val road = settings?.road ?: Road()
    val names = (lessons.mapNotNull { it.building } + buildings.keys).toSortedSet().toList()

    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.road_hint), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.road_mode), style = MaterialTheme.typography.titleSmall)
        for (m in TravelMode.entries) Row(
            Modifier.fillMaxWidth().selectable(road.mode == m) { vm.setRoad(road.copy(mode = m)) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(road.mode == m, null)
            Text(stringResource(m.label), Modifier.padding(start = 8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MinutesField(stringResource(R.string.road_margin), road.marginMin, { it?.let { v -> vm.setRoad(road.copy(marginMin = v)) } }, Modifier.weight(1f))
            MinutesField(stringResource(R.string.road_transfer), road.transferMin, { it?.let { v -> vm.setRoad(road.copy(transferMin = v)) } }, Modifier.weight(1f))
        }

        Text(stringResource(R.string.tab_buildings), style = MaterialTheme.typography.titleSmall)
        for (n in names) key(n) {
            val b = buildings[n] ?: app.izyday.core.Building(n)
            Text(n, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MinutesField(stringResource(R.string.field_travel_home), b.travelFromHomeMin, { vm.saveBuilding(b.copy(travelFromHomeMin = it)) }, Modifier.weight(1f))
                var routes by remember { mutableStateOf(b.routes ?: "") }
                OutlinedTextField(
                    routes, { routes = it; vm.saveBuilding(b.copy(routes = it.trim().ifEmpty { null })) },
                    label = { Text(stringResource(R.string.field_routes)) }, singleLine = true, modifier = Modifier.weight(2f),
                )
            }
        }

        if (names.size >= 2) PairTransfers(vm, road, names)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PairTransfers(vm: AppViewModel, road: Road, names: List<String>) {
    Text(stringResource(R.string.road_pairs), style = MaterialTheme.typography.titleSmall)
    for ((k, v) in road.pairTransfers) Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$k — $v мин", Modifier.weight(1f))
        IconButton(onClick = { vm.setRoad(road.copy(pairTransfers = road.pairTransfers - k)) }) { Icon(Icons.Filled.Close, stringResource(R.string.delete)) }
    }
    var from by remember { mutableStateOf(names[0]) }
    var to by remember { mutableStateOf(names[1]) }
    var minutes by remember { mutableStateOf<Int?>(null) }
    @Composable fun Pick(label: String, value: String, onPick: (String) -> Unit) {
        var open by remember { mutableStateOf(false) }
        ExposedDropdownMenuBox(open, { open = it }) {
            OutlinedTextField(value, {}, readOnly = true, label = { Text(label) }, modifier = Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable).fillMaxWidth())
            ExposedDropdownMenu(open, { open = false }) {
                for (n in names) DropdownMenuItem(text = { Text(n) }, onClick = { onPick(n); open = false })
            }
        }
    }
    Pick(stringResource(R.string.road_pair_from), from) { from = it }
    Pick(stringResource(R.string.road_pair_to), to) { to = it }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MinutesField(stringResource(R.string.minutes_field), minutes, { minutes = it }, Modifier.weight(1f))
        Button(
            enabled = from != to && minutes != null,
            onClick = { vm.setRoad(road.copy(pairTransfers = road.pairTransfers + (transferKey(from, to) to minutes!!))) },
        ) { Text(stringResource(R.string.road_pair_add)) }
    }
}

/** Шаги после выбора группы: дорога → виджет. Оба можно пропустить. */
@Composable
fun SetupSteps(vm: AppViewModel) {
    var step by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
        if (step == 0) {
            Text(stringResource(R.string.road_title), style = MaterialTheme.typography.headlineSmall)
            RoadEditor(vm, Modifier.weight(1f).padding(vertical = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { step = 1 }) { Text(stringResource(R.string.skip)) }
                Button(onClick = { step = 1 }) { Text(stringResource(R.string.next)) }
            }
        } else {
            WidgetOffer(vm, Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { vm.setSetupDone() }) { Text(stringResource(R.string.skip)) }
                Button(onClick = { vm.setSetupDone() }) { Text(stringResource(R.string.done)) }
            }
        }
    }
}

@Composable
fun WidgetOffer(vm: AppViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val notSupported = stringResource(R.string.widget_not_supported)
    Column(modifier, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.widget_add_title), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.widget_add_text))
        Spacer(Modifier.height(24.dp))
        Button(onClick = { if (!vm.requestWidget()) Toast.makeText(context, notSupported, Toast.LENGTH_LONG).show() }) {
            Text(stringResource(R.string.widget_add))
        }
    }
}

@Composable
fun RoadDialogContent(vm: AppViewModel, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
                    Text(stringResource(R.string.road_title), style = MaterialTheme.typography.titleLarge)
                }
                RoadEditor(vm, Modifier.padding(16.dp))
            }
        }
    }
}
