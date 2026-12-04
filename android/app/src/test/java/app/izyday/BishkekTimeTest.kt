package app.izyday

import app.izyday.core.BishkekTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

class BishkekTimeTest {
    private val saved = TimeZone.getDefault()
    @After fun restore() = TimeZone.setDefault(saved)

    @Test fun `понедельник и неделя по Бишкеку при любом поясе телефона`() {
        for (tz in listOf("America/New_York", "Asia/Tokyo", "UTC", "Asia/Bishkek")) {
            TimeZone.setDefault(TimeZone.getTimeZone(tz))
            // Вс 29.11 18:30 UTC = Пн 30.11 00:30 в Бишкеке
            val now = Instant.parse("2026-11-29T18:30:00Z")
            assertEquals(tz, "2026-11-30", BishkekTime.today(now).toString())
            assertEquals(tz, "2026-W49", BishkekTime.isoWeek(BishkekTime.mondayOf(BishkekTime.today(now))))
            assertEquals(tz, Instant.parse("2026-12-06T18:00:00Z"), BishkekTime.nextMondayMidnight(now))
            assertEquals(tz, Instant.parse("2026-12-01T02:00:00Z"), BishkekTime.instantOf("2026-12-01", "08:00"))
        }
    }

    @Test fun `стык годов`() {
        assertEquals("2026-W53", BishkekTime.isoWeek(java.time.LocalDate.parse("2026-12-28")))
        assertEquals("2027-W01", BishkekTime.isoWeek(java.time.LocalDate.parse("2027-01-04")))
    }
}
