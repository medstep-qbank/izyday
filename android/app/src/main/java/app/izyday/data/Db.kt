package app.izyday.data

import android.content.Context
import androidx.room.*
import app.izyday.core.Building
import app.izyday.core.CustomLesson
import app.izyday.core.Lesson
import app.izyday.core.Override
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

/** Неделя с сайта целиком: пары хранятся JSON-ом, их всегда читают и пишут вместе. */
@Entity(tableName = "weeks", primaryKeys = ["groupId", "week"])
data class WeekEntity(
    val groupId: String,
    val week: String,          // 2026-W49
    val monday: String,
    val lessonsJson: String,
    val message: String?,      // «занятия не поставлены»
    val contentHash: String,
    val fetchedAt: Long,       // когда сервер скачал с сайта
) {
    fun lessons(): List<Lesson> = json.decodeFromString(lessonsJson)
}

/** Правки и свои пары — отдельно от данных сайта, обновление их не трогает. */
@Entity(tableName = "overrides")
data class OverrideEntity(@PrimaryKey val lessonKey: String, val data: String) {
    fun value(): Override = json.decodeFromString(data)
}

@Entity(tableName = "custom_lessons")
data class CustomLessonEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val data: String) {
    fun value(): CustomLesson = json.decodeFromString<CustomLesson>(data).copy(id = id)
}

@Entity(tableName = "buildings")
data class BuildingEntity(@PrimaryKey val name: String, val data: String) {
    fun value(): Building = json.decodeFromString(data)
}

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM weeks WHERE groupId = :groupId ORDER BY week")
    fun weeks(groupId: String): Flow<List<WeekEntity>>

    @Query("SELECT * FROM weeks WHERE groupId = :groupId AND week = :week")
    suspend fun week(groupId: String, week: String): WeekEntity?

    @Upsert suspend fun putWeek(w: WeekEntity)

    @Query("DELETE FROM weeks WHERE monday < :monday")
    suspend fun deleteWeeksBefore(monday: String)

    @Query("SELECT * FROM overrides") fun overrides(): Flow<List<OverrideEntity>>
    @Upsert suspend fun putOverride(o: OverrideEntity)
    @Query("DELETE FROM overrides WHERE lessonKey = :key") suspend fun deleteOverride(key: String)

    @Query("SELECT * FROM custom_lessons") fun customs(): Flow<List<CustomLessonEntity>>
    @Upsert suspend fun putCustom(c: CustomLessonEntity): Long
    @Query("DELETE FROM custom_lessons WHERE id = :id") suspend fun deleteCustom(id: Long)

    @Query("SELECT * FROM buildings") fun buildings(): Flow<List<BuildingEntity>>
    @Upsert suspend fun putBuilding(b: BuildingEntity)
}

@Database(entities = [WeekEntity::class, OverrideEntity::class, CustomLessonEntity::class, BuildingEntity::class], version = 1)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): ScheduleDao

    companion object {
        @Volatile private var instance: AppDb? = null
        fun get(context: Context): AppDb = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDb::class.java, "izyday.db").build().also { instance = it }
        }
    }
}
