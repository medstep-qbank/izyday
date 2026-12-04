package app.izyday

import app.izyday.core.*
import org.junit.Assert.*
import org.junit.Test

class MergeTest {
    private val w49 = setOf("2026-11-30")
    private fun lesson(key: String, date: String = "2026-12-01", start: String = "08:00", room: String = "ауд. 523", hash: String = "h-$key-$room") =
        Lesson(lessonKey = key, groupId = "1", date = date, startTime = start, endTime = "09:30", subject = "Химия $key",
            lessonType = "Практика", building = "Корпус 4", room = room, contentHash = hash)
    private fun edit(base: Lesson, room: String? = null, date: String? = null, cancelled: Boolean = false) =
        Override(lessonKey = base.lessonKey, baseHash = base.contentHash, base = base, room = room, date = date,
            cancelled = cancelled, createdAt = 1, updatedAt = 1)

    @Test fun `без правок — как на сайте, по времени`() {
        val r = merge(listOf(lesson("b", start = "10:10"), lesson("a")), emptyList(), emptyList(), w49)
        assertEquals(listOf("a", "b"), r.map { it.id })
        assertTrue(r.all { it.origin == Origin.SITE })
    }

    @Test fun `правка аудитории применяется и помечена`() {
        val l = lesson("a")
        val r = merge(listOf(l), listOf(edit(l, room = "ауд. 305")), emptyList(), w49).single()
        assertEquals("ауд. 305", r.room)
        assertEquals("Корпус 4", r.building)
        assertEquals(Origin.EDITED, r.origin)
    }

    @Test fun `сайт изменил пару после правки — конфликт, правка сохранена`() {
        val old = lesson("a")
        val updated = lesson("a", room = "ауд. 999")
        val o = edit(old, room = "ауд. 305")
        val r = merge(listOf(updated), listOf(o), emptyList(), w49).single()
        assertEquals(Origin.CONFLICT, r.origin)
        assertEquals("ауд. 305", r.room)
        assertEquals("ауд. 999", r.site!!.room)

        // «оставить мою правку» снимает конфликт
        val kept = merge(listOf(updated), listOf(o.keepMine(updated, 2)), emptyList(), w49).single()
        assertEquals(Origin.EDITED, kept.origin)
        assertEquals("ауд. 305", kept.room)

        // «принять сайт» = удалить правку
        assertEquals("ауд. 999", merge(listOf(updated), emptyList(), emptyList(), w49).single().room)
    }

    @Test fun `пара пропала с сайта — показываем как перенесённую мной`() {
        val l = lesson("a")
        val r = merge(emptyList(), listOf(edit(l, date = "2026-12-03")), emptyList(), w49).single()
        assertEquals(Origin.ORPHAN, r.origin)
        assertEquals("2026-12-03", r.date)
    }

    @Test fun `неделя пары не загружена — это не «пропала», а обычная правка`() {
        val l = lesson("a", date = "2026-11-24")
        val r = merge(emptyList(), listOf(edit(l, date = "2026-12-01")), emptyList(), w49).single()
        assertEquals(Origin.EDITED, r.origin)
        assertEquals("2026-12-01", r.date)
    }

    @Test fun `перенос на другой день — пропадает из старого и появляется в новом`() {
        val l = lesson("a", date = "2026-12-01")
        val r = merge(listOf(l), listOf(edit(l, date = "2026-12-04")), emptyList(), w49)
        assertEquals(1, r.size)
        assertTrue(r.none { it.date == "2026-12-01" })
        assertEquals("2026-12-04", r.single().date)
    }

    @Test fun `отменённая пара остаётся видимой с флагом`() {
        val l = lesson("a")
        val r = merge(listOf(l), listOf(edit(l, cancelled = true)), emptyList(), w49).single()
        assertTrue(r.cancelled)
    }

    @Test fun `своя пара встраивается по времени`() {
        val c = CustomLesson(id = 7, date = "2026-12-01", startTime = "09:00", endTime = "10:00", subject = "Отработка")
        val r = merge(listOf(lesson("a"), lesson("b", start = "10:10")), emptyList(), listOf(c), w49)
        assertEquals(listOf("a", "custom:7", "b"), r.map { it.id })
        assertEquals(Origin.CUSTOM, r[1].origin)
    }
}
