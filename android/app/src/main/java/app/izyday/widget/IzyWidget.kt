package app.izyday.widget

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.*
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color
import app.izyday.R
import app.izyday.core.*
import app.izyday.data.Repo
import app.izyday.ui.MainActivity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import java.time.Instant
import java.time.LocalDate

class IzyWidget : GlanceAppWidget() {
    private val SMALL = DpSize(110.dp, 110.dp)
    private val WIDE = DpSize(250.dp, 110.dp)
    private val TALL = DpSize(250.dp, 250.dp)
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, TALL))
    override val stateDefinition = PreferencesGlanceStateDefinition

    @OptIn(ExperimentalCoroutinesApi::class)
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Repo.get(context)
        // данные — потоком: правки и синхронизация сразу видны в виджете
        val snapFlow = repo.prefs.settings.flatMapLatest { s ->
            val g = s.groupId ?: return@flatMapLatest flowOf<Snapshot?>(null)
            combine(repo.schedule(g), repo.buildings) { l, b -> Snapshot(l, b, s.road) }
        }
        val first = snapFlow.first()
        provideContent {
            currentState(Widgets.STAMP) // чтение состояния: смена «штампа» перерисовывает виджет
            val snap by snapFlow.collectAsState(first)
            val size = LocalSize.current
            GlanceTheme { Content(context, snap, Instant.now(), wide = size.width >= WIDE.width, tall = size.height >= TALL.height) }
        }
    }
}

class IzyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = IzyWidget()

    override fun onUpdate(context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        Widgets.refreshLater(context) // updatePeriodMillis — страховка, если будильник не сработал
    }
}

private val WHITE = ColorProvider(Color.White)
private val SOFT = ColorProvider(Color(0xD9FFFFFF))

/** Тот же вид, что у главной карточки сайта и виджета iPhone: плашка, название, 📍, крупный отсчёт. */
@Composable
private fun Content(context: Context, snap: Snapshot?, now: Instant, wide: Boolean, tall: Boolean) {
    val open = actionStartActivity(
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TODAY, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )
    val today = BishkekTime.today(now).toString()
    val nn = snap?.let { nowAndNext(it.lessons, now) }
    val current = nn?.current
    val next = nn?.next
    val nextToday = next?.takeIf { it.date == today }
    val free = snap != null && current == null && nextToday == null

    Column(
        GlanceModifier.fillMaxSize().background(ImageProvider(if (free) R.drawable.widget_bg_calm else R.drawable.widget_bg))
            .cornerRadius(24.dp).padding(14.dp).clickable(open),
    ) {
        when {
            snap == null -> {
                Header(context.getString(R.string.app_name), wide)
                Spacer(GlanceModifier.defaultWeight())
                Line(context.getString(R.string.widget_pick_group), maxLines = 3)
            }
            current != null -> {
                val start = BishkekTime.instantOf(current.date, current.startTime)
                val end = BishkekTime.instantOf(current.date, current.endTime)
                Header("● " + context.getString(R.string.widget_now_until, current.endTime), wide)
                Spacer(GlanceModifier.height(8.dp))
                Title(current.subject)
                PlaceRow(current)
                Spacer(GlanceModifier.defaultWeight())
                if (wide) Line(context.getString(R.string.widget_left))
                BigCountdown(context, end, now)
                Spacer(GlanceModifier.height(6.dp))
                val part = (now.toEpochMilli() - start.toEpochMilli()).toFloat() / (end.toEpochMilli() - start.toEpochMilli())
                LinearProgressIndicator(
                    progress = part.coerceIn(0f, 1f), modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                    color = WHITE, backgroundColor = ColorProvider(Color(0x40FFFFFF)),
                )
                if (wide && nextToday != null) {
                    Spacer(GlanceModifier.height(6.dp))
                    Line(context.getString(R.string.widget_then, nextToday.startTime, nextToday.subject))
                }
            }
            nextToday != null -> {
                val leave = leaveFor(nextToday, snap.lessons, snap.buildings, snap.road)
                val start = BishkekTime.instantOf(nextToday.date, nextToday.startTime)
                Header(context.getString(R.string.widget_next_at, nextToday.startTime), wide)
                Spacer(GlanceModifier.height(8.dp))
                Title(nextToday.subject)
                PlaceRow(nextToday)
                Spacer(GlanceModifier.defaultWeight())
                if (leave != null && leave.at.isAfter(now.minusSeconds(60))) Row(verticalAlignment = Alignment.CenterVertically) {
                    // оранжевая плашка «Выйти в 07:00 / через 12:34»
                    Column(GlanceModifier.background(ImageProvider(R.drawable.widget_pill)).padding(horizontal = 10.dp, vertical = 5.dp)) {
                        Text(context.getString(R.string.widget_leave_at, Widgets.fmt(leave.at)), style = TextStyle(color = WHITE, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                        if (leave.at.isAfter(now)) Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(context.getString(R.string.widget_in) + " ", style = TextStyle(color = SOFT, fontSize = 11.sp))
                            Countdown(context, leave.at, now)
                        }
                    }
                    if (wide && leave.routes != null) {
                        Spacer(GlanceModifier.width(8.dp))
                        Text(leave.routes, style = TextStyle(color = WHITE, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                            modifier = GlanceModifier.background(ImageProvider(R.drawable.widget_glass)).padding(horizontal = 9.dp, vertical = 5.dp), maxLines = 1)
                    }
                } else {
                    if (wide) Line(context.getString(R.string.widget_until_start))
                    BigCountdown(context, start, now)
                }
            }
            else -> {
                Header(context.getString(R.string.free), wide)
                Spacer(GlanceModifier.height(8.dp))
                Title(context.getString(if (snap.lessons.any { it.date == today }) R.string.no_more_today_fun else R.string.no_today_fun))
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    if (next == null) context.getString(R.string.no_lessons_ahead)
                    else context.getString(
                        R.string.next_day_first,
                        if (LocalDate.parse(next.date) == LocalDate.parse(today).plusDays(1)) context.getString(R.string.tomorrow)
                        else app.izyday.ui.dayTitle(next.date).replaceFirstChar { it.uppercase() },
                        next.startTime,
                    ),
                    style = TextStyle(color = WHITE, fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 2,
                )
                if (wide && next != null) Line(next.subject)
            }
        }
        // большой виджет: остальные пары дня лентой
        if (tall && snap != null) {
            val rest = snap.lessons.filter {
                it.date == today && it !== current && it !== nextToday && BishkekTime.instantOf(it.date, it.endTime).isAfter(now)
            }.take(3)
            if (rest.isNotEmpty()) {
                Spacer(GlanceModifier.height(10.dp))
                Text(context.getString(R.string.widget_later_today).uppercase(), style = TextStyle(color = SOFT, fontSize = 10.sp, fontWeight = FontWeight.Bold))
                for (l in rest) {
                    Spacer(GlanceModifier.height(5.dp))
                    Row(GlanceModifier.fillMaxWidth().background(ImageProvider(R.drawable.widget_glass)).padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(l.startTime, style = TextStyle(color = WHITE, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                        Spacer(GlanceModifier.width(10.dp))
                        Column {
                            Text(l.subject, style = TextStyle(color = WHITE, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                            if (l.place().isNotEmpty()) Text(l.place(), style = TextStyle(color = SOFT, fontSize = 10.sp), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

private fun ShownLesson.place() = listOfNotNull(building, room).joinToString(", ")

/** Полупрозрачная плашка-метка и подпись «izyday» справа на широком виджете. */
@Composable
private fun Header(label: String, wide: Boolean) = Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(label.uppercase(), style = TextStyle(color = WHITE, fontSize = 10.sp, fontWeight = FontWeight.Bold), maxLines = 1,
        modifier = GlanceModifier.background(ImageProvider(R.drawable.widget_glass)).padding(horizontal = 8.dp, vertical = 3.dp))
    if (wide) {
        Spacer(GlanceModifier.defaultWeight())
        Text("izyday", style = TextStyle(color = SOFT, fontSize = 11.sp, fontWeight = FontWeight.Bold))
    }
}

@Composable private fun Title(t: String) =
    Text(t, style = TextStyle(color = WHITE, fontSize = 17.sp, fontWeight = FontWeight.Bold), maxLines = 2)

@Composable private fun Line(t: String, maxLines: Int = 1) =
    Text(t, style = TextStyle(color = SOFT, fontSize = 12.sp), maxLines = maxLines)

@Composable
private fun PlaceRow(l: ShownLesson) {
    if (l.place().isEmpty()) return
    Row(GlanceModifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(R.drawable.ic_pin), null, GlanceModifier.size(12.dp), colorFilter = ColorFilter.tint(SOFT))
        Spacer(GlanceModifier.width(3.dp))
        Line(l.place())
    }
}

/** Живой обратный отсчёт без пробуждений приложения: его ведёт сам лаунчер (Chronometer). */
@Composable
private fun Countdown(context: Context, target: Instant, now: Instant, layout: Int = R.layout.widget_chrono, height: Int = 16) {
    val rv = RemoteViews(context.packageName, layout).apply {
        setChronometer(R.id.chrono, SystemClock.elapsedRealtime() + (target.toEpochMilli() - now.toEpochMilli()), null, true)
        setChronometerCountDown(R.id.chrono, true)
    }
    // без точной высоты блок с хронометром растягивается на весь виджет и выталкивает остальное за край
    AndroidRemoteViews(rv, GlanceModifier.height(height.dp))
}

@Composable
private fun BigCountdown(context: Context, target: Instant, now: Instant) = Countdown(context, target, now, R.layout.widget_chrono_big, 36)
