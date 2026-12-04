package app.izyday.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.izyday.R

@Composable
fun Onboarding(vm: AppViewModel) {
    var started by rememberSaveable { mutableStateOf(false) }
    if (started) {
        GroupPicker(vm, onDone = {}, onBack = { started = false })
        return
    }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.welcome_text), textAlign = TextAlign.Center)
        Spacer(Modifier.height(32.dp))
        Button(onClick = { started = true; vm.loadMeta() }) { Text(stringResource(R.string.welcome_start)) }
    }
}

/** Факультет → курс → группа, из /v1/meta. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupPicker(vm: AppViewModel, onDone: () -> Unit, onBack: () -> Unit) {
    val meta by vm.meta.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var facultyId by rememberSaveable { mutableStateOf<String?>(null) }
    var course by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) { if (vm.meta.value == null) vm.loadMeta() }

    val back = {
        when {
            course != null -> course = null
            facultyId != null -> facultyId = null
            else -> onBack()
        }
    }
    BackHandler(onBack = back)

    val faculty = meta?.faculties?.find { it.id == facultyId }
    val title = when {
        faculty == null -> stringResource(R.string.pick_faculty)
        course == null -> faculty.name
        else -> stringResource(R.string.course_n, course!!)
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text(title) }, navigationIcon = {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
        })
    }) { pad ->
        val m = meta
        if (m == null) {
            Column(Modifier.padding(pad).fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                if (error == null) CircularProgressIndicator()
                else {
                    Text(stringResource(R.string.no_internet_first))
                    Text(error!!, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { vm.loadMeta() }) { Text(stringResource(R.string.retry)) }
                }
            }
            return@Scaffold
        }
        LazyColumn(Modifier.padding(pad)) {
            when {
                faculty == null -> items(m.faculties.sortedBy { it.name }) { f ->
                    ListItem(headlineContent = { Text(f.name) }, modifier = Modifier.clickable { facultyId = f.id })
                }
                course == null -> items(faculty.courses) { c ->
                    ListItem(headlineContent = { Text(stringResource(R.string.course_n, c.course)) }, modifier = Modifier.clickable { course = c.course })
                }
                else -> items(faculty.courses.first { it.course == course }.groups) { g ->
                    val groupTitle = stringResource(R.string.group_title, faculty.short, course!!, g.name)
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.group_n, g.name)) },
                        modifier = Modifier.clickable { vm.chooseGroup(g.id, groupTitle); onDone() },
                    )
                }
            }
        }
    }
}
