package app.izyday.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.izyday.R
import app.izyday.core.LicenseStatus

fun openTelegram(context: android.content.Context, user: String) {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/$user")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * Экран оплаты. Показывается вместо расписания, когда доступ закончился,
 * и из настроек — чтобы ввести код во время пробного периода. Правки и настройки при этом не трогаются.
 */
@Composable
fun Paywall(vm: AppViewModel, status: LicenseStatus, onClose: (() -> Unit)? = null) {
    val meta by vm.meta.collectAsStateWithLifecycle()
    val activating by vm.activating.collectAsStateWithLifecycle()
    val error by vm.activationError.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf("") }
    val contact = meta?.contactTelegram?.ifBlank { null } ?: "errrrmek"

    val (title, text) = when (status) {
        is LicenseStatus.Expired ->
            if (status.payload.type == "trial") R.string.pay_trial_over to R.string.pay_trial_over_text
            else R.string.pay_license_over to R.string.pay_license_over_text
        LicenseStatus.Missing -> R.string.pay_missing to R.string.pay_missing_text
        LicenseStatus.ClockRollback -> R.string.pay_clock to R.string.pay_clock_text
        LicenseStatus.Invalid -> R.string.pay_invalid to R.string.pay_invalid_text
        is LicenseStatus.Active -> R.string.pay_enter_code to R.string.pay_enter_code_text
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        onClose?.let { close ->
            Box(Modifier.fillMaxWidth()) { IconButton(onClick = close) { Icon(Icons.Filled.Close, stringResource(R.string.close)) } }
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(stringResource(text), textAlign = TextAlign.Center)

        if (status == LicenseStatus.Missing || status == LicenseStatus.ClockRollback) {
            Button(onClick = { vm.sync() }, enabled = !syncing) { Text(stringResource(R.string.pay_check_online)) }
            if (syncing) CircularProgressIndicator()
            return@Column
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(R.string.pay_price, meta?.price ?: 500, meta?.currency ?: "сом", meta?.period ?: "12 месяцев"),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(stringResource(R.string.pay_how))
                OutlinedButton(onClick = { openTelegram(context, contact) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.pay_telegram, contact))
                }
            }
        }

        OutlinedTextField(
            code, { code = it.take(20) }, // без преобразований при вводе: они сбивают клавиатуру; регистр не важен серверу
            label = { Text(stringResource(R.string.pay_code_field)) }, placeholder = { Text("XXXX-XXXX-XXXX") },
            singleLine = true, modifier = Modifier.fillMaxWidth(), isError = error != null,
            supportingText = { error?.let { Text(it) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.activate(code) }),
        )
        Button(onClick = { vm.activate(code) }, enabled = !activating && code.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            if (activating) CircularProgressIndicator(Modifier.size(20.dp)) else Text(stringResource(R.string.pay_activate))
        }
        Text(stringResource(R.string.pay_data_safe), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
    }
}

@Composable
fun PaywallDialog(vm: AppViewModel, status: LicenseStatus, onClose: () -> Unit) {
    // после успешной активации окно закрывается само
    val activated by vm.activated.collectAsStateWithLifecycle()
    val before = remember { activated }
    LaunchedEffect(activated) { if (activated > before) onClose() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) { Paywall(vm, status, onClose) }
    }
}

/** «Пробный период: осталось N дн.» и напоминание за 14 дней до конца кода. */
@Composable
fun LicenseBanner(vm: AppViewModel) {
    val status by vm.license.collectAsStateWithLifecycle()
    val meta by vm.meta.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    val a = status as? LicenseStatus.Active ?: return
    val days = app.izyday.core.License.daysLeft(a.payload, System.currentTimeMillis())
    if (!a.isTrial && days > 14) return
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (a.isTrial) R.string.banner_trial else R.string.banner_license_ends, days),
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            )
            if (a.isTrial) TextButton(onClick = { open = true }) { Text(stringResource(R.string.pay_enter_code)) }
            else TextButton(onClick = { openTelegram(context, meta?.contactTelegram?.ifBlank { null } ?: "errrrmek") }) { Text(stringResource(R.string.banner_renew)) }
        }
    }
    if (open) PaywallDialog(vm, a) { open = false }
}

/** Строка «Доступ» в настройках. */
@Composable
fun LicenseRow(vm: AppViewModel) {
    val status by vm.license.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    val a = status as? LicenseStatus.Active ?: return
    val until = java.time.Instant.ofEpochMilli(a.payload.expiresAt).atZone(app.izyday.core.BishkekTime.ZONE)
        .format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", RU))
    ListItem(
        headlineContent = { Text(stringResource(R.string.license_title)) },
        supportingContent = { Text(stringResource(if (a.isTrial) R.string.license_trial_until else R.string.license_until, until)) },
        trailingContent = { TextButton(onClick = { open = true }) { Text(stringResource(R.string.pay_enter_code)) } },
    )
    if (open) PaywallDialog(vm, a) { open = false }
}
