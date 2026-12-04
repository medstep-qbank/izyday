package app.izyday.core

import kotlinx.serialization.Serializable

/** Пара — как её отдаёт сервер (/v1/schedule). Время — Asia/Bishkek. */
@Serializable
data class Lesson(
    val lessonKey: String,
    val groupId: String,
    val date: String,        // YYYY-MM-DD
    val startTime: String,   // HH:mm
    val endTime: String,
    val subject: String,
    val subjectCode: String = "",
    val lessonType: String = "",
    val topic: String? = null,
    val isExam: Boolean = false,
    val teacher: String? = null,
    val building: String? = null,
    val room: String? = null,
    val address: String? = null,
    val rawText: String = "",
    val stream: List<String>? = null,
    val contentHash: String = "",
)

/** Ручная правка поверх пары с сайта. null в поле = не менялось. */
@Serializable
data class Override(
    val lessonKey: String,
    val baseHash: String,          // contentHash пары с сайта в момент правки
    val base: Lesson,              // снимок пары: нужен, если она пропадёт с сайта
    val date: String? = null,
    val startTime: String? = null,
    val endTime: String? = null,
    val building: String? = null,
    val room: String? = null,
    val address: String? = null,
    val teacher: String? = null,
    val cancelled: Boolean = false,
    val note: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Пара, которую студент добавил сам (отработка, консультация). */
@Serializable
data class CustomLesson(
    val id: Long,
    val date: String,
    val startTime: String,
    val endTime: String,
    val subject: String,
    val lessonType: String = "",
    val teacher: String? = null,
    val building: String? = null,
    val room: String? = null,
    val address: String? = null,
    val note: String? = null,
)

enum class Origin {
    SITE,      // как на сайте
    EDITED,    // изменено вручную
    CONFLICT,  // изменено вручную, а на сайте пара с тех пор тоже изменилась
    ORPHAN,    // правка есть, а пары на сайте больше нет — «перенесённая мной»
    CUSTOM,    // добавлена вручную
}

/** То, что видит студент: итоговые поля + откуда они взялись. */
data class ShownLesson(
    val id: String,          // lessonKey или "custom:<id>"
    val date: String,
    val startTime: String,
    val endTime: String,
    val subject: String,
    val lessonType: String,
    val topic: String?,
    val teacher: String?,
    val building: String?,
    val room: String?,
    val address: String?,
    val cancelled: Boolean,
    val note: String?,
    val origin: Origin,
    val site: Lesson?,       // текущая пара с сайта (если есть)
    val override: Override?,
    val custom: CustomLesson?,
)

@Serializable
data class Building(
    val name: String,
    val address: String? = null,
    val travelFromHomeMin: Int? = null,
    val routes: String? = null,
    val note: String? = null,
)
