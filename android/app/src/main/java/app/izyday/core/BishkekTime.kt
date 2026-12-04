package app.izyday.core

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters

/** Всё расписание живёт по Бишкеку, независимо от часового пояса телефона. */
object BishkekTime {
    val ZONE: ZoneId = ZoneId.of("Asia/Bishkek")

    fun today(now: Instant = Instant.now()): LocalDate = now.atZone(ZONE).toLocalDate()

    fun mondayOf(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    fun mondayOf(date: String): String = mondayOf(LocalDate.parse(date)).toString()

    /** «2026-W49» */
    fun isoWeek(monday: LocalDate): String =
        "%d-W%02d".format(monday.get(IsoFields.WEEK_BASED_YEAR), monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR))

    /** Момент начала пары (дата + HH:mm по Бишкеку). */
    fun instantOf(date: String, time: String): Instant =
        ZonedDateTime.of(LocalDate.parse(date), LocalTime.parse(time), ZONE).toInstant()

    /** Ближайший понедельник 00:00 по Бишкеку строго после `now`. */
    fun nextMondayMidnight(now: Instant = Instant.now()): Instant {
        val d = today(now).with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        return d.atStartOfDay(ZONE).toInstant()
    }
}
