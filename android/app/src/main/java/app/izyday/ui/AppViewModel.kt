package app.izyday.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.izyday.core.*
import app.izyday.data.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import app.izyday.widget.Widgets

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repo.get(app)

    val settings = repo.prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val meta = repo.meta.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val buildings = repo.buildings.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val groupId = repo.prefs.settings.map { it.groupId }.distinctUntilChanged()
    val lessons: StateFlow<List<ShownLesson>> = groupId
        .flatMapLatest { g -> if (g == null) flowOf(emptyList()) else repo.schedule(g) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    /** Понедельники загруженных недель + сообщение сайта (каникулы). */
    val weeks = groupId
        .flatMapLatest { g -> if (g == null) flowOf(emptyList()) else repo.weeks(g) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Статус доступа; пересчитывается раз в 30 секунд, чтобы срок истёк вовремя и без перезапуска. */
    val license: StateFlow<LicenseStatus?> = combine(repo.prefs.settings, flow { while (true) { emit(Unit); kotlinx.coroutines.delay(30_000) } }) { s, _ -> repo.status(s) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val activating = MutableStateFlow(false)
    val activationError = MutableStateFlow<String?>(null)
    val activated = MutableStateFlow(0) // счётчик успешных активаций

    fun activate(code: String) = viewModelScope.launch {
        if (activating.value || code.isBlank()) return@launch
        activating.value = true
        activationError.value = null
        try { repo.activate(code); activated.value++ }
        catch (e: Exception) { activationError.value = e.message ?: e.javaClass.simpleName }
        activating.value = false
    }

    fun bumpClock() = viewModelScope.launch { repo.bumpMaxSeen() }

    val syncing = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            val s = repo.prefs.current()
            if (s.groupId != null) {
                SyncWorker.schedule(app)
                if (System.currentTimeMillis() - s.lastSync > 24 * 3600_000L) sync()
            }
        }
    }

    fun sync() = viewModelScope.launch {
        if (syncing.value) return@launch
        syncing.value = true
        error.value = null
        try { repo.sync(notify = false) } catch (e: Exception) { error.value = e.message ?: e.javaClass.simpleName }
        syncing.value = false
    }

    /** Мета нужна для выбора группы; если сети нет — показываем ошибку с «Повторить». */
    fun loadMeta() = viewModelScope.launch {
        error.value = null
        try { repo.refreshMeta() } catch (e: Exception) { error.value = e.message ?: e.javaClass.simpleName }
    }

    fun chooseGroup(id: String, title: String) = viewModelScope.launch {
        repo.prefs.setGroup(id, title)
        SyncWorker.schedule(getApplication())
        sync()
    }

    fun saveOverride(base: Lesson, o: Override?) = viewModelScope.launch { repo.saveOverride(base, o) }
    fun resetOverride(key: String) = viewModelScope.launch { repo.resetOverride(key) }
    fun keepMine(o: Override, current: Lesson) = viewModelScope.launch { repo.keepMine(o, current) }
    fun saveCustom(c: CustomLesson) = viewModelScope.launch { repo.saveCustom(c) }
    fun deleteCustom(id: Long) = viewModelScope.launch { repo.deleteCustom(id) }
    fun saveBuilding(b: Building) = viewModelScope.launch { repo.saveBuilding(b) }
    fun setRoad(r: Road) = viewModelScope.launch { repo.prefs.setRoad(r); Widgets.refreshLater(getApplication()) }
    fun setSetupDone() = viewModelScope.launch { repo.prefs.setSetupDone() }
    fun setNotifyLeave(v: Boolean) = viewModelScope.launch { repo.prefs.setNotifyLeave(v); Widgets.refreshLater(getApplication()) }
    fun setNotifyChanges(v: Boolean) = viewModelScope.launch { repo.prefs.setNotifyChanges(v) }
    fun requestWidget(): Boolean = Widgets.requestPin(getApplication())
}
