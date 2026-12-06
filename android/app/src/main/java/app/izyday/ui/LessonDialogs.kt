package app.izyday.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.izyday.R
import app.izyday.core.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate

@Composable
private fun FullDialog(title: String, onClose: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
                    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    actions()
                }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value)
    }
}

@Composable
fun LessonDialog(vm: AppViewModel, l: ShownLesson, onEdit: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val lessons by vm.lessons.collectAsStateWithLifecycle()
    val buildings by vm.buildings.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val leave = if (l.cancelled) null else leaveFor(l, lessons, buildings, settings?.road ?: Road())
    FullDialog(l.subject, onClose) {
        Badges(l)
        Field(stringResource(R.string.lesson_when), "${dayTitle(l.date)}, ${l.startTime}–${l.endTime}")
        leave?.let { Text(stringResource(R.string.leave_at, app.izyday.widget.Widgets.fmt(it.at)) + (it.routes?.let { r -> " · $r" } ?: ""), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium) }
        Field(stringResource(R.string.lesson_where), l.place())
        Field(stringResource(R.string.lesson_address), l.address)
        Field(stringResource(R.string.lesson_teacher), l.teacher)
        Field(stringResource(R.string.lesson_topic), l.topic)
        Field(stringResource(R.string.lesson_note), l.note)
        l.site?.stream?.let { Text(stringResource(R.string.lesson_stream, it.size), style = MaterialTheme.typography.bodySmall) }
        (l.site ?: l.override?.base)?.rawText?.let { Field(stringResource(R.string.lesson_source), it) }

        if (l.origin == Origin.CONFLICT) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.conflict_title), fontWeight = FontWeight.SemiBold)
                val s = l.site!!
                Text(stringResource(R.string.conflict_site_now, "${dayTitle(s.date)}, ${s.startTime}–${s.endTime}, ${listOfNotNull(s.building, s.room).joinToString(", ")}"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.keepMine(l.override!!, s) }) { Text(stringResource(R.string.keep_mine)) }
                    OutlinedButton(onClick = { vm.resetOverride(l.id) }) { Text(stringResource(R.string.accept_site)) }
                }
            }
        }
        if (l.origin == Origin.ORPHAN) Text(stringResource(R.string.orphan_text), color = MaterialTheme.colorScheme.tertiary)

        Button(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.edit)) }
        l.address?.let { a -> OutlinedButton(onClick = { openAddress(context, a) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_map)) } }
        leave?.routes?.let { OutlinedButton(onClick = { openBusTracker(context) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.where_bus, it)) } }
        if (l.override != null) TextButton(onClick = { vm.resetOverride(l.id); if (l.origin == Origin.ORPHAN) onClose() }) { Text(stringResource(R.string.reset_edit)) }
        l.custom?.let { c -> TextButton(onClick = { vm.deleteCustom(c.id); onClose() }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } }
    }
}

private val TIME_RE = Regex("^([01]?\\d|2[0-3]):[0-5]\\d$")
private fun normTime(s: String) = s.trim().let { if (it.length == 4) "0$it" else it }

/** Правка пары с сайта (l != null) или новая своя пара (newDate != null). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditLessonDialog(vm: AppViewModel, l: ShownLesson?, newDate: String?, onClose: () -> Unit) {
    val isCustom = l == null || l.origin == Origin.CUSTOM
    var subject by rememberSaveable { mutableStateOf(l?.subject ?: "") }
    var type by rememberSaveable { mutableStateOf(l?.lessonType ?: "") }
    var date by rememberSaveable { mutableStateOf(l?.date ?: newDate!!) }
    var start by rememberSaveable { mutableStateOf(l?.startTime ?: "") }
    var end by rememberSaveable { mutableStateOf(l?.endTime ?: "") }
    var building by rememberSaveable { mutableStateOf(l?.building ?: "") }
    var room by rememberSaveable { mutableStateOf(l?.room ?: "") }
    var address by rememberSaveable { mutableStateOf(l?.override?.address ?: l?.custom?.address ?: "") }
    var teacher by rememberSaveable { mutableStateOf(l?.teacher ?: "") }
    var note by rememberSaveable { mutableStateOf(l?.note ?: "") }
    var cancelled by rememberSaveable { mutableStateOf(l?.cancelled ?: false) }
    var pickDate by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    fun save() {
        val s = normTime(start); val e = normTime(end)
        error = when {
            isCustom && subject.isBlank() -> R.string.need_subject
            !TIME_RE.matches(s) || !TIME_RE.matches(e) -> R.string.bad_time
            e <= s -> R.string.bad_order
            else -> null
        }
        if (error != null) return
        val opt = { v: String -> v.trim().ifEmpty { null } }
        if (isCustom) {
            vm.saveCustom(CustomLesson(
                id = l?.custom?.id ?: 0, date = date, startTime = s, endTime = e, subject = subject.trim(), lessonType = type.trim(),
                teacher = opt(teacher), building = opt(building), room = opt(room), address = opt(address), note = opt(note),
            ))
        } else {
            // база — текущая версия с сайта; правка хранит только отличия от неё
            val base = l!!.site ?: l.override!!.base
            fun <T> diff(v: T, b: T) = if (v == b) null else v
            val now = System.currentTimeMillis()
            vm.saveOverride(base, Override(
                lessonKey = base.lessonKey, baseHash = base.contentHash, base = base,
                date = diff(date, base.date), startTime = diff(s, base.startTime), endTime = diff(e, base.endTime),
                building = diff(opt(building), base.building), room = diff(opt(room), base.room),
                address = opt(address), teacher = diff(opt(teacher), base.teacher),
                cancelled = cancelled, note = opt(note),
                createdAt = l.override?.createdAt ?: now, updatedAt = now,
            ))
        }
        onClose()
    }

    FullDialog(
        title = stringResource(if (l == null) R.string.new_lesson_title else R.string.edit_title),
        onClose = onClose,
        actions = { TextButton(onClick = ::save) { Text(stringResource(R.string.save)) } },
    ) {
        if (isCustom) {
            OutlinedTextField(subject, { subject = it }, label = { Text(stringResource(R.string.field_subject)) }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(type, { type = it }, label = { Text(stringResource(R.string.field_type)) }, modifier = Modifier.fillMaxWidth())
        } else Text(l!!.subject, style = MaterialTheme.typography.titleMedium)

        // disabled + clickable: текст даты виден экранным дикторам, а нажатие открывает календарь
        val cs = MaterialTheme.colorScheme
        OutlinedTextField(
            dayTitle(date), {}, enabled = false, label = { Text(stringResource(R.string.field_date)) },
            modifier = Modifier.fillMaxWidth().clickable { pickDate = true },
            colors = OutlinedTextFieldDefaults.colors(disabledTextColor = cs.onSurface, disabledBorderColor = cs.outline, disabledLabelColor = cs.onSurfaceVariant),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val kb = KeyboardOptions(keyboardType = KeyboardType.Number)
            OutlinedTextField(start, { start = it.filter { c -> c.isDigit() || c == ':' }.take(5) }, label = { Text(stringResource(R.string.field_start)) }, keyboardOptions = kb, modifier = Modifier.weight(1f), singleLine = true)
            OutlinedTextField(end, { end = it.filter { c -> c.isDigit() || c == ':' }.take(5) }, label = { Text(stringResource(R.string.field_end)) }, keyboardOptions = kb, modifier = Modifier.weight(1f), singleLine = true)
        }
        OutlinedTextField(building, { building = it }, label = { Text(stringResource(R.string.field_building)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(room, { room = it }, label = { Text(stringResource(R.string.field_room)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(address, { address = it }, label = { Text(stringResource(R.string.field_address)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(teacher, { teacher = it }, label = { Text(stringResource(R.string.field_teacher)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.field_note)) }, modifier = Modifier.fillMaxWidth())
        if (!isCustom) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { cancelled = !cancelled }) {
            Checkbox(cancelled, { cancelled = it })
            Text(stringResource(R.string.field_cancelled))
        }
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    }

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = LocalDate.parse(date).toEpochDay() * 86400_000L)
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = LocalDate.ofEpochDay(it / 86400_000L).toString() }
                    pickDate = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text(stringResource(R.string.cancel)) } },
        ) { DatePicker(state) }
    }
}
