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
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, WIDE))
    override val stateDefinition = PreferencesGlanceStateDefinition

    @OptIn(ExperimentalCoroutinesApi::class)
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Repo.get(context)
        // данные — потоком: правки и синхронизация сразу видны в виджете
        val snapFlow = repo.prefs.settings.flatMapLatest { s ->
            val g = s.groupId ?: return@flatMapLatest flowOf<Snapshot?>(null)
            combine(repo.schedule(g), repo.buildings) { l, b -> Snapshot(l, b, s.road, repo.status(s), s) }
        }
        val first = snapFlow.first()
        provideContent {
            currentState(Widgets.STAMP) // чтение состояния: смена «штампа» перерисовывает виджет
            val snap by snapFlow.collectAsState(first)
            // статус доступа считаем при каждой перерисовке: срок мог истечь, пока данные не менялись
            val live = snap?.let { it.copy(license = repo.status(it.settings)) }
            GlanceTheme { Content(context, live, Instant.now(), LocalSize.current.width >= WIDE.width) }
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

@Composable
private fun Content(context: Context, snap: Snapshot?, now: Instant, wide: Boolean) {
    val open = actionStartActivity(
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TODAY, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )
    Column(
        GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(16.dp)
            .padding(12.dp).clickable(open),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (snap == null) {
            Label(context.getString(R.string.app_name))
            Line(context.getString(R.string.widget_pick_group))
            return@Column
        }
        if (snap.locked) {
            Label(context.getString(R.string.app_name))
            val trialOver = (snap.license as? LicenseStatus.Expired)?.payload?.type == "trial"
            Line(context.getString(if (trialOver) R.string.widget_locked else R.string.widget_locked_other), maxLines = 3)
            return@Column
        }
        val (current, next) = nowAndNext(snap.lessons, now)
        val today = BishkekTime.today(now).toString()
        val nextToday = next?.takeIf { it.date == today }

        when {
            current != null -> {
                Label(context.getString(R.string.widget_now_until, current.endTime))
                Title(current.subject)
                if (current.place().isNotEmpty()) Line(current.place())
                if (wide) {
                    if (nextToday != null) Line(context.getString(R.string.widget_then, nextToday.startTime, nextToday.subject))
                    else Line(context.getString(R.string.last_today))
                }
            }
            nextToday != null -> {
                val leave = leaveFor(nextToday, snap.lessons, snap.buildings, snap.road)
                Label(context.getString(R.string.widget_next_at, nextToday.startTime))
                Title(nextToday.subject)
                if (nextToday.place().isNotEmpty()) Line(nextToday.place())
                val target = leave?.at ?: BishkekTime.instantOf(nextToday.date, nextToday.startTime)
                if (leave != null) Line(context.getString(R.string.widget_leave_at, Widgets.fmt(leave.at)))
                if (target.isAfter(now)) Row(verticalAlignment = Alignment.CenterVertically) {
                    Line(context.getString(R.string.widget_in) + " ")
                    Countdown(context, target, now)
                }
                if (wide && leave?.routes != null) Line(leave.routes)
            }
            else -> {
                Label(context.getString(R.string.no_more_today))
                Line(
                    if (next == null) context.getString(R.string.no_lessons_ahead)
                    else context.getString(
                        R.string.next_day_first,
                        if (LocalDate.parse(next.date) == LocalDate.parse(today).plusDays(1)) context.getString(R.string.tomorrow)
                        else app.izyday.ui.dayTitle(next.date).replaceFirstChar { it.uppercase() },
                        next.startTime,
                    ),
                    maxLines = 2,
                )
            }
        }
    }
}

private fun ShownLesson.place() = listOfNotNull(building, room).joinToString(", ")

@Composable private fun Label(t: String) =
    Text(t, style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)

@Composable private fun Title(t: String) =
    Text(t, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 2)

@Composable private fun Line(t: String, maxLines: Int = 1) =
    Text(t, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = maxLines)

/** Живой обратный отсчёт без пробуждений приложения: его ведёт сам лаунчер (Chronometer). */
@Composable
private fun Countdown(context: Context, target: Instant, now: Instant) {
    val rv = RemoteViews(context.packageName, R.layout.widget_chrono).apply {
        setChronometer(R.id.chrono, SystemClock.elapsedRealtime() + (target.toEpochMilli() - now.toEpochMilli()), null, true)
        setChronometerCountDown(R.id.chrono, true)
    }
    AndroidRemoteViews(rv)
}
