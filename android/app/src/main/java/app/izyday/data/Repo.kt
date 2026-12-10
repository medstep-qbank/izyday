package app.izyday.data

import android.content.Context
import app.izyday.core.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import app.izyday.widget.Widgets
import java.time.Instant

data class SyncResult(val changed: List<Lesson>)

class Repo private constructor(private val context: Context) {
    private val dao = AppDb.get(context).dao()
    val prefs = Prefs(context)

    val meta: Flow<Meta?> = prefs.settings.map { s -> s.metaJson?.let { runCatching { json.decodeFromString<Meta>(it) }.getOrNull() } }

    val buildings: Flow<Map<String, Building>> = dao.buildings().map { list -> list.associate { it.name to it.value() } }

    /** Итоговое расписание группы: сайт + правки + свои пары, с адресами из справочника корпусов. */
    fun schedule(groupId: String): Flow<List<ShownLesson>> =
        combine(dao.weeks(groupId), dao.overrides(), dao.customs(), buildings, meta) { weeks, ov, cu, b, m ->
            val serverAddr = m?.buildings.orEmpty().associate { it.name to it.address }
            merge(
                site = weeks.flatMap { it.lessons() },
                // правки привязаны к группе: при смене группы чужие правки не показываются
                overrides = ov.map { it.value() }.filter { it.base.groupId == groupId },
                customs = cu.map { it.value() },
                loadedMondays = weeks.map { it.monday }.toSet(),
            ).map { l ->
                if (l.address != null || l.building == null) l
                else l.copy(address = b[l.building]?.address ?: serverAddr[l.building])
            }
        }

    fun weeks(groupId: String) = dao.weeks(groupId)

    /** Раз в день отмечаемся в анонимном счётчике пользователей. */
    suspend fun pingDaily() {
        val day = BishkekTime.today().toString()
        if (!prefs.pingDue(day)) return
        Api.ping(prefs.installId())
        prefs.setPinged(day)
    }

    suspend fun refreshMeta(): Meta {
        val m = Api.meta()
        prefs.setMeta(json.encodeToString(m))
        return m
    }

    /** Загрузить текущую и следующую неделю. Бросает IOException, если нет сети/сервера — старые данные не трогаются. */
    suspend fun sync(now: Instant = Instant.now(), notify: Boolean = true): SyncResult {
        val groupId = prefs.current().groupId ?: return SyncResult(emptyList())
        runCatching { refreshMeta() } // цена/адреса не критичны для расписания
        val monday = BishkekTime.mondayOf(BishkekTime.today(now))
        val changed = mutableListOf<Lesson>()
        for (m in listOf(monday, monday.plusWeeks(1))) {
            val week = BishkekTime.isoWeek(m)
            val old = dao.week(groupId, week)
            val dto = Api.week(groupId, week, old?.contentHash) ?: continue // 304 — без изменений
            if (old != null) {
                val before = old.lessons().associateBy { it.lessonKey }
                val after = dto.lessons.associateBy { it.lessonKey }
                changed += dto.lessons.filter { before[it.lessonKey]?.contentHash != it.contentHash }
                changed += before.values.filter { it.lessonKey !in after }
            }
            dao.putWeek(WeekEntity(groupId, week, dto.monday, json.encodeToString(dto.lessons), dto.message, dto.contentHash, dto.fetchedAt))
        }
        dao.deleteWeeksBefore(monday.minusWeeks(4).toString())
        prefs.setLastSync(now.toEpochMilli())
        Widgets.refreshLater(context)
        if (notify && prefs.current().notifyChanges) Widgets.notifyChanged(context, changed)
        return SyncResult(changed)
    }

    // ---- правки ----

    /** Сохранить правку пары с сайта. Пустая правка удаляется. */
    suspend fun saveOverride(base: Lesson, edit: Override?) {
        if (edit == null || edit.isEmpty()) dao.deleteOverride(base.lessonKey)
        else dao.putOverride(OverrideEntity(base.lessonKey, json.encodeToString(edit)))
        Widgets.refreshLater(context)
    }

    suspend fun resetOverride(lessonKey: String) { dao.deleteOverride(lessonKey); Widgets.refreshLater(context) }

    suspend fun keepMine(o: Override, current: Lesson) {
        dao.putOverride(OverrideEntity(o.lessonKey, json.encodeToString(o.keepMine(current, System.currentTimeMillis()))))
        Widgets.refreshLater(context)
    }

    suspend fun saveCustom(c: CustomLesson) {
        dao.putCustom(CustomLessonEntity(c.id, json.encodeToString(c)))
        Widgets.refreshLater(context)
    }

    suspend fun deleteCustom(id: Long) { dao.deleteCustom(id); Widgets.refreshLater(context) }

    suspend fun saveBuilding(b: Building) { dao.putBuilding(BuildingEntity(b.name, json.encodeToString(b))); Widgets.refreshLater(context) }

    companion object {
        @Volatile private var instance: Repo? = null
        fun get(context: Context): Repo = instance ?: synchronized(this) {
            instance ?: Repo(context.applicationContext).also { instance = it }
        }
    }
}

fun Override.isEmpty() = date == null && startTime == null && endTime == null && building == null &&
    room == null && address == null && teacher == null && !cancelled && note.isNullOrBlank()

