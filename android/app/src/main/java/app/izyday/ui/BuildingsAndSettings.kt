package app.izyday.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.izyday.BuildConfig
import app.izyday.R
import app.izyday.core.Building

/** Справочник «корпус → адрес, время из дома, маршруты». Названия — из расписания. */
@Composable
fun BuildingsScreen(vm: AppViewModel) {
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    val saved by vm.buildings.collectAsStateWithLifecycle()
    val meta by vm.meta.collectAsStateWithLifecycle()
    val serverAddr = meta?.buildings.orEmpty().associate { it.name to it.address }
    val names = (lessons.mapNotNull { it.building } + saved.keys).toSortedSet()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize()) {
        item { ScreenHeader(stringResource(R.string.tab_buildings), stringResource(R.string.buildings_hint), vm) }
        if (names.isEmpty()) item { Text(stringResource(R.string.buildings_empty), Modifier.padding(16.dp)) }
        items(names.toList()) { n ->
            val b = saved[n]
            val sub = listOfNotNull(
                b?.address ?: serverAddr[n] ?: stringResource(R.string.no_address),
                b?.travelFromHomeMin?.let { stringResource(R.string.building_travel, it) },
                b?.routes,
            ).joinToString(" · ")
            ListItem(headlineContent = { Text(n) }, supportingContent = { Text(sub) }, modifier = Modifier.clickable { editing = n })
        }
    }

    editing?.let { n ->
        val b = saved[n] ?: Building(n)
        var address by remember(n) { mutableStateOf(b.address ?: serverAddr[n] ?: "") }
        var travel by remember(n) { mutableStateOf(b.travelFromHomeMin?.toString() ?: "") }
        var routes by remember(n) { mutableStateOf(b.routes ?: "") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.building_edit_title, n)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(address, { address = it }, label = { Text(stringResource(R.string.field_address)) })
                    OutlinedTextField(
                        travel, { travel = it.filter(Char::isDigit).take(3) }, label = { Text(stringResource(R.string.field_travel_home)) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    OutlinedTextField(routes, { routes = it }, label = { Text(stringResource(R.string.field_routes)) }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.saveBuilding(b.copy(
                        address = address.trim().ifEmpty { null },
                        travelFromHomeMin = travel.toIntOrNull(),
                        routes = routes.trim().ifEmpty { null },
                    ))
                    editing = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun SettingsScreen(vm: AppViewModel, onChangeGroup: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val meta by vm.meta.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    val context = LocalContext.current
    var roadOpen by rememberSaveable { mutableStateOf(false) }
    val notSupported = stringResource(R.string.widget_not_supported)

    // Android 13+: уведомления только с разрешения. Включаем переключатель после ответа пользователя.
    var pending by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> pending?.invoke(granted); pending = null }
    fun withPermission(on: Boolean, apply: (Boolean) -> Unit) {
        val need = on && Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (need) { pending = apply; permission.launch(Manifest.permission.POST_NOTIFICATIONS) } else apply(on)
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item { ScreenHeader(stringResource(R.string.tab_settings), settings?.groupTitle.orEmpty(), vm) }
        item { SyncStatus(vm) }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_group)) },
                supportingContent = { Text(settings?.groupTitle.orEmpty()) },
                trailingContent = { TextButton(onClick = onChangeGroup) { Text(stringResource(R.string.change_group)) } },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.road_title)) },
                supportingContent = { settings?.road?.let { Text(stringResource(it.mode.label) + " · " + stringResource(R.string.road_margin_short, it.marginMin)) } },
                modifier = Modifier.clickable { roadOpen = true },
            )
        }
        item { Text(stringResource(R.string.notifications), Modifier.padding(start = 16.dp, top = 16.dp), style = MaterialTheme.typography.titleSmall) }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.notify_leave)) },
                supportingContent = { Text(stringResource(R.string.notify_leave_sub)) },
                trailingContent = { Switch(settings?.notifyLeave == true, null) },
                modifier = Modifier.clickable { withPermission(settings?.notifyLeave != true) { vm.setNotifyLeave(it) } },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.notify_changes)) },
                trailingContent = { Switch(settings?.notifyChanges == true, null) },
                modifier = Modifier.clickable { withPermission(settings?.notifyChanges != true) { vm.setNotifyChanges(it) } },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.widget_add)) },
                modifier = Modifier.clickable { if (!vm.requestWidget()) Toast.makeText(context, notSupported, Toast.LENGTH_LONG).show() },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.sync_now)) },
                trailingContent = { if (syncing) CircularProgressIndicator(Modifier.size(24.dp)) },
                modifier = Modifier.clickable(enabled = !syncing) { vm.sync() },
            )
        }
        meta?.takeIf { it.latestVersion > BuildConfig.VERSION_CODE && it.apkUrl.isNotBlank() }?.let { m ->
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.update_available)) },
                    trailingContent = { TextButton(onClick = { uri.openUri(m.apkUrl) }) { Text(stringResource(R.string.download)) } },
                )
            }
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.about)) },
                supportingContent = { Text(stringResource(R.string.about_text, BuildConfig.VERSION_NAME, meta?.contactTelegram ?: "errrrmek")) },
            )
        }
    }
    if (roadOpen) RoadDialogContent(vm) { roadOpen = false }
}
