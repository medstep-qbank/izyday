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
    val token: String? = null,      // подписанный сервером токен (пробный или лицензия)
    val clockOffset: Long = 0,      // серверное время − время телефона, мс
    val maxSeen: Long = 0,          // максимальное «правильное» время, которое видело приложение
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
        val token = stringPreferencesKey("token")
        val clockOffset = longPreferencesKey("clockOffset")
        val maxSeen = longPreferencesKey("maxSeen")
    }

    val settings: Flow<Settings> = context.store.data.map {
        Settings(
            groupId = it[K.group], groupTitle = it[K.title] ?: "", lastSync = it[K.lastSync] ?: 0, metaJson = it[K.meta],
            road = it[K.road]?.let { r -> runCatching { json.decodeFromString<Road>(r) }.getOrNull() } ?: Road(),
            setupDone = it[K.setupDone] ?: false, notifyLeave = it[K.notifyLeave] ?: false, notifyChanges = it[K.notifyChanges] ?: false,
            token = it[K.token], clockOffset = it[K.clockOffset] ?: 0, maxSeen = it[K.maxSeen] ?: 0,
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
    suspend fun setToken(t: String) = context.store.edit { it[K.token] = t }

    /** Серверное время пришло — поправка часов и «максимальное время» сбрасываются по серверу. */
    suspend fun setServerTime(serverMs: Long, deviceMs: Long) = context.store.edit {
        it[K.clockOffset] = serverMs - deviceMs
        it[K.maxSeen] = serverMs
    }

    /** Запомнить время, если оно больше уже виденного (защита от перевода часов назад). */
    suspend fun bumpMaxSeen(ms: Long) = context.store.edit { if (ms > (it[K.maxSeen] ?: 0)) it[K.maxSeen] = ms }
}
