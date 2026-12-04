package app.izyday.core

import kotlinx.serialization.Serializable
import java.time.Instant

enum class TravelMode { WALK, BUS, TAXI, CAR }

/** Настройки дороги — каждый студент задаёт сам. */
@Serializable
data class Road(
    val mode: TravelMode = TravelMode.BUS,
    val marginMin: Int = 10,                         // запас
    val transferMin: Int = 15,                       // переезд между корпусами по умолчанию
    val pairTransfers: Map<String, Int> = emptyMap(), // переезд для конкретной пары корпусов
)

fun transferKey(a: String, b: String) = listOf(a, b).sorted().joinToString(" ↔ ")

data class Leave(val at: Instant, val fromHome: Boolean, val routes: String?)

/** Что идёт сейчас и что следующее (отменённые пары не считаются). */
data class NowNext(val current: ShownLesson?, val next: ShownLesson?)

fun nowAndNext(lessons: List<ShownLesson>, now: Instant): NowNext {
    val active = lessons.filter { !it.cancelled }
    val current = active.firstOrNull {
        !now.isBefore(BishkekTime.instantOf(it.date, it.startTime)) && now.isBefore(BishkekTime.instantOf(it.date, it.endTime))
    }
    val next = active.firstOrNull { BishkekTime.instantOf(it.date, it.startTime).isAfter(now) }
    return NowNext(current, next)
}

/**
 * Когда выходить на пару: начало − время в пути − запас.
 * Первая пара дня — от дома (время из справочника корпусов), следующие — от корпуса предыдущей пары.
 * null — дорога не настроена или ехать не нужно (та же пара корпусов).
 */
fun leaveFor(l: ShownLesson, all: List<ShownLesson>, buildings: Map<String, Building>, road: Road): Leave? {
    val target = l.building ?: return null
    val start = BishkekTime.instantOf(l.date, l.startTime)
    val prev = all.filter { it.date == l.date && !it.cancelled && it.id != l.id && it.endTime <= l.startTime }
        .maxByOrNull { it.endTime }
    val routes = buildings[target]?.routes?.takeIf { it.isNotBlank() }

    if (prev == null) {
        val travel = buildings[target]?.travelFromHomeMin ?: return null
        return Leave(start.minusSeconds((travel + road.marginMin) * 60L), fromHome = true, routes = routes)
    }
    val from = prev.building ?: return null
    if (from == target) return null
    val travel = road.pairTransfers[transferKey(from, target)] ?: road.transferMin
    val at = start.minusSeconds((travel + road.marginMin) * 60L)
    // раньше конца предыдущей пары уйти нельзя — тогда «сразу после пары»
    val prevEnd = BishkekTime.instantOf(prev.date, prev.endTime)
    return Leave(if (at.isBefore(prevEnd)) prevEnd else at, fromHome = false, routes = routes)
}
