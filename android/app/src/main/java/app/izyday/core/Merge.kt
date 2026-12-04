package app.izyday.core

/**
 * Итоговое расписание = данные сайта + ручные правки + свои пары.
 *
 * @param site пары с сайта за загруженные недели
 * @param loadedMondays понедельники недель, которые реально загружены с сайта.
 *   Пара «пропала с сайта» только если её неделя загружена, а ключа нет.
 */
fun merge(
    site: List<Lesson>,
    overrides: List<Override>,
    customs: List<CustomLesson>,
    loadedMondays: Set<String>,
): List<ShownLesson> {
    val byKey = site.associateBy { it.lessonKey }
    val overrideByKey = overrides.associateBy { it.lessonKey }
    val out = ArrayList<ShownLesson>(site.size + customs.size)

    for (l in site) {
        val o = overrideByKey[l.lessonKey]
        out += if (o == null) l.shown(Origin.SITE, null)
        else apply(l, o, if (o.baseHash == l.contentHash) Origin.EDITED else Origin.CONFLICT, site = l)
    }

    for (o in overrides) {
        if (o.lessonKey in byKey) continue
        val baseWeekLoaded = BishkekTime.mondayOf(o.base.date) in loadedMondays
        // shortcut: если сайт сдвинул время пары, ключ меняется и правка уходит в ORPHAN, а новая пара появится отдельно.
        // Сопоставление по subjectCode+день — если студенты будут жаловаться на дубли.
        out += apply(o.base, o, if (baseWeekLoaded) Origin.ORPHAN else Origin.EDITED, site = null)
    }

    for (c in customs) out += ShownLesson(
        id = "custom:${c.id}", date = c.date, startTime = c.startTime, endTime = c.endTime,
        subject = c.subject, lessonType = c.lessonType, topic = null, teacher = c.teacher,
        building = c.building, room = c.room, address = c.address, cancelled = false, note = c.note,
        origin = Origin.CUSTOM, site = null, override = null, custom = c,
    )

    return out.sortedWith(compareBy({ it.date }, { it.startTime }, { it.subject }))
}

private fun Lesson.shown(origin: Origin, o: Override?) = ShownLesson(
    id = lessonKey, date = date, startTime = startTime, endTime = endTime, subject = subject,
    lessonType = lessonType, topic = topic, teacher = teacher, building = building, room = room,
    address = address, cancelled = false, note = null, origin = origin, site = this, override = o, custom = null,
)

private fun apply(base: Lesson, o: Override, origin: Origin, site: Lesson?) = ShownLesson(
    id = base.lessonKey,
    date = o.date ?: base.date,
    startTime = o.startTime ?: base.startTime,
    endTime = o.endTime ?: base.endTime,
    subject = base.subject,
    lessonType = base.lessonType,
    topic = base.topic,
    teacher = o.teacher ?: base.teacher,
    building = o.building ?: base.building,
    room = o.room ?: base.room,
    address = o.address ?: base.address,
    cancelled = o.cancelled,
    note = o.note,
    origin = origin,
    site = site,
    override = o,
    custom = null,
)

/** «Оставить мою правку»: правка снова считается актуальной относительно новой версии с сайта. */
fun Override.keepMine(current: Lesson, now: Long) = copy(baseHash = current.contentHash, base = current, updatedAt = now)
