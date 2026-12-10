package app.izyday.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.izyday.core.Road
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString

private val Context.store by preferencesDataStore("settings")

data class Settings(
    val groupId: String? = null,
    val groupTitle: String = "",   // «Леч №1 · 1 курс · гр. 14»
    val lastSync: Long = 0,        // когда телефон последний раз успешно синхронизировался
    val metaJson: String? = null,  // последний /v1/meta (офлайн-доступ к цене, адресам)
    val road: Road = Road(),
    val setupDone: Boolean = false, // пройдены шаги «дорога» и «виджет» первого запуска
    val notifyLeave: Boolean = false,
    val notifyChanges: Boolean = false,
)

class Prefs(private val context: Context) {
    private object K {
        val group = stringPreferencesKey("groupId")
        val title = stringPreferencesKey("groupTitle")
        val lastSync = longPreferencesKey("lastSync")
        val meta = stringPreferencesKey("meta")
        val road = stringPreferencesKey("road")
        val setupDone = booleanPreferencesKey("setupDone")
        val notifyLeave = booleanPreferencesKey("notifyLeave")
        val notifyChanges = booleanPreferencesKey("notifyChanges")
        val install = stringPreferencesKey("installId")
        val lastPing = stringPreferencesKey("lastPing")
    }

    val settings: Flow<Settings> = context.store.data.map {
        Settings(
            groupId = it[K.group], groupTitle = it[K.title] ?: "", lastSync = it[K.lastSync] ?: 0, metaJson = it[K.meta],
            road = it[K.road]?.let { r -> runCatching { json.decodeFromString<Road>(r) }.getOrNull() } ?: Road(),
            setupDone = it[K.setupDone] ?: false, notifyLeave = it[K.notifyLeave] ?: false, notifyChanges = it[K.notifyChanges] ?: false,
        )
    }

    suspend fun current() = settings.first()

    suspend fun setGroup(id: String, title: String) = context.store.edit { it[K.group] = id; it[K.title] = title }
    suspend fun setLastSync(t: Long) = context.store.edit { it[K.lastSync] = t }
    suspend fun setMeta(m: String) = context.store.edit { it[K.meta] = m }
    suspend fun setRoad(r: Road) = context.store.edit { it[K.road] = json.encodeToString(r) }
    suspend fun setSetupDone() = context.store.edit { it[K.setupDone] = true }
    suspend fun setNotifyLeave(v: Boolean) = context.store.edit { it[K.notifyLeave] = v }
    suspend fun setNotifyChanges(v: Boolean) = context.store.edit { it[K.notifyChanges] = v }

    /** Случайный номер установки для анонимного счётчика: создаётся один раз, ничего не говорит о человеке. */
    suspend fun installId(): String {
        var id = ""
        context.store.edit { id = it[K.install] ?: java.util.UUID.randomUUID().toString().also { v -> it[K.install] = v } }
        return id
    }
    suspend fun pingDue(day: String) = context.store.data.first()[K.lastPing] != day
    suspend fun setPinged(day: String) = context.store.edit { it[K.lastPing] = day }

}
