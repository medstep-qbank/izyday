package app.izyday

import app.izyday.core.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DepartureTest {
    private fun l(id: String, start: String, end: String, building: String?, cancelled: Boolean = false) = ShownLesson(
        id = id, date = "2026-12-01", startTime = start, endTime = end, subject = id, lessonType = "", topic = null,
        teacher = null, building = building, room = null, address = null, cancelled = cancelled, note = null,
        origin = Origin.SITE, site = null, override = null, custom = null,
    )
    private val b = mapOf(
        "Корпус 4" to Building("Корпус 4", travelFromHomeMin = 25, routes = "№7, №265"),
        "СУНКБ" to Building("СУНКБ", travelFromHomeMin = 40),
    )
    private fun bishkek(t: String) = BishkekTime.instantOf("2026-12-01", t)

    @Test fun `первая пара — от дома с запасом`() {
        val first = l("a", "08:00", "09:30", "Корпус 4")
        val r = leaveFor(first, listOf(first), b, Road())!!
        assertEquals(bishkek("07:25"), r.at) // 8:00 − 25 − 10
        assertTrue(r.fromHome)
        assertEquals("№7, №265", r.routes)
    }

    @Test fun `дорога не настроена — null, показываем просто начало`() {
        val x = l("a", "08:00", "09:30", "Гл. корпус")
        assertNull(leaveFor(x, listOf(x), b, Road()))
        assertNull(leaveFor(l("n", "08:00", "09:30", null), emptyList(), b, Road()))
    }

    @Test fun `переезд между корпусами — время по умолчанию и для пары корпусов`() {
        val a = l("a", "08:00", "09:30", "Корпус 4")
        val c = l("c", "11:00", "12:30", "СУНКБ")
        assertEquals(bishkek("10:35"), leaveFor(c, listOf(a, c), b, Road())!!.at) // 11:00 − 15 − 10
        val road = Road(pairTransfers = mapOf(transferKey("СУНКБ", "Корпус 4") to 30))
        assertEquals(bishkek("10:20"), leaveFor(c, listOf(a, c), b, road)!!.at)
    }

    @Test fun `тот же корпус — выходить не нужно`() {
        val a = l("a", "08:00", "09:30", "Корпус 4")
        val c = l("c", "10:10", "11:45", "Корпус 4")
        assertNull(leaveFor(c, listOf(a, c), b, Road()))
    }

    @Test fun `короткий перерыв — сразу после пары`() {
        val a = l("a", "08:00", "09:30", "Корпус 4")
        val c = l("c", "09:45", "11:00", "СУНКБ")
        assertEquals(bishkek("09:30"), leaveFor(c, listOf(a, c), b, Road())!!.at)
    }

    @Test fun `отменённая предыдущая пара не считается — едем из дома`() {
        val a = l("a", "08:00", "09:30", "Корпус 4", cancelled = true)
        val c = l("c", "11:00", "12:30", "СУНКБ")
        val r = leaveFor(c, listOf(a, c), b, Road())!!
        assertTrue(r.fromHome)
        assertEquals(bishkek("10:10"), r.at)
    }

    @Test fun `сейчас и следующая`() {
        val a = l("a", "08:00", "09:30", "Корпус 4")
        val x = l("x", "09:40", "09:50", "Корпус 4", cancelled = true)
        val c = l("c", "10:10", "11:45", "СУНКБ")
        val r = nowAndNext(listOf(a, x, c), bishkek("09:00"))
        assertEquals("a", r.current?.id)
        assertEquals("c", r.next?.id)
        assertNull(nowAndNext(listOf(a, c), Instant.parse("2026-12-01T12:00:00Z")).next)
    }
}
