package app.izyday.widget

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.datastore.preferences.core.longPreferencesKey
import app.izyday.R
import app.izyday.core.*
import app.izyday.data.Repo
import app.izyday.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Всё, что нужно виджету и уведомлениям для расчёта «сейчас / следующая / выйти в». */
data class Snapshot(val lessons: List<ShownLesson>, val buildings: Map<String, Building>, val road: Road, val license: LicenseStatus, val settings: app.izyday.data.Settings) {
    val locked get() = license !is LicenseStatus.Active
}

object Widgets {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val STAMP = longPreferencesKey("stamp")
    private const val ACTION_REFRESH = "app.izyday.REFRESH"
    private const val ACTION_REMIND = "app.izyday.REMIND"
    private const val CH_LEAVE = "leave"
    private const val CH_CHANGES = "changes"
    private val HHMM = DateTimeFormatter.ofPattern("HH:mm").withZone(BishkekTime.ZONE)

    fun fmt(i: Instant): String = HHMM.format(i)

    suspend fun snapshot(context: Context): Snapshot? {
        val repo = Repo.get(context)
        val s = repo.prefs.current()
        val g = s.groupId ?: return null
        return Snapshot(repo.schedule(g).first(), repo.buildings.first(), s.road, repo.status(s), s)
    }

    /** Перерисовать виджеты и запланировать следующую перерисовку. Безопасно вызывать сколько угодно раз. */
    fun refreshLater(context: Context) {
        val app = context.applicationContext
        scope.launch { refresh(app) }
    }

    suspend fun refresh(context: Context) {
        val ids = GlanceAppWidgetManager(context).getGlanceIds(IzyWidget::class.java)
        for (id in ids) {
            // меняем состояние виджета — это заставляет Glance перерисовать его с новым «сейчас»
            updateAppWidgetState(context, id) { it[STAMP] = System.currentTimeMillis() }
            IzyWidget().update(context, id)
        }
        schedule(context, Instant.now())
    }

    /**
     * Неточные будильники (без SCHEDULE_EXACT_ALARM): система может сдвинуть срабатывание в пределах окна.
     * Обратный отсчёт в виджете идёт сам (Chronometer), поэтому опоздание перерисовки видно только по смене состояния.
     */
    private suspend fun schedule(context: Context, now: Instant) {
        val am = context.getSystemService(AlarmManager::class.java)
        val snap = snapshot(context)
        val refreshPi = pending(context, ACTION_REFRESH)
        val remindPi = pending(context, ACTION_REMIND)
        am.cancel(refreshPi)
        am.cancel(remindPi)
        if (snap == null || snap.locked) return // заблокировано — перерисовывать нечего, напоминаний нет

        val (current, next) = nowAndNext(snap.lessons, now)
        val leave = next?.let { leaveFor(it, snap.lessons, snap.buildings, snap.road) }
        val midnight = BishkekTime.today(now).plusDays(1).atStartOfDay(BishkekTime.ZONE).toInstant()
        val moments = listOfNotNull(
            current?.let { BishkekTime.instantOf(it.date, it.endTime) },
            next?.let { BishkekTime.instantOf(it.date, it.startTime) },
            leave?.at,
            midnight,
            (snap.license as? LicenseStatus.Active)?.payload?.expiresAt?.let { Instant.ofEpochMilli(it) }, // конец доступа
        ).filter { it.isAfter(now.plusSeconds(20)) }
        // окно 10 мин — минимум для неточных будильников на Android 12+
        moments.minOrNull()?.let { am.setWindow(AlarmManager.RTC, it.toEpochMilli(), 10 * 60_000, refreshPi) }

        val s = Repo.get(context).prefs.current()
        if (s.notifyLeave && leave != null) {
            // текст с абсолютным временем выхода, поэтому сдвиг внутри окна не страшен
            // окно [выход−20 мин, выход−10 мин]: напоминание приходит заранее, а не после выхода
            val from = leave.at.minusSeconds(20 * 60)
            if (from.isAfter(now)) am.setWindow(AlarmManager.RTC_WAKEUP, from.toEpochMilli(), 10 * 60_000, remindPi)
        }
    }

    private fun pending(context: Context, action: String) = PendingIntent.getBroadcast(
        context, action.hashCode(), Intent(context, AlarmReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    // ---------- уведомления ----------

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_LEAVE, context.getString(R.string.ch_leave), NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_CHANGES, context.getString(R.string.ch_changes), NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TODAY, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun notify(context: Context, id: Int, channel: String, title: String, text: String) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return // разрешение не дали — молча пропускаем
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(context)).setAutoCancel(true).build()
        try { nm.notify(id, n) } catch (_: SecurityException) {}
    }

    suspend fun remindLeave(context: Context) {
        val snap = snapshot(context)?.takeIf { !it.locked } ?: return
        val now = Instant.now()
        val next = nowAndNext(snap.lessons, now).next ?: return
        val leave = leaveFor(next, snap.lessons, snap.buildings, snap.road) ?: return
        if (leave.at.isBefore(now.minusSeconds(60))) return
        val text = context.getString(R.string.notif_leave_text, fmt(leave.at), next.subject, listOfNotNull(next.building, next.room).joinToString(", ")) +
            (leave.routes?.let { " · $it" } ?: "")
        notify(context, 1, CH_LEAVE, context.getString(R.string.notif_leave_title), text)
    }

    fun notifyChanged(context: Context, changed: List<Lesson>) {
        if (changed.isEmpty()) return
        val text = changed.take(5).joinToString("\n") { "${dayLabel(it.date)} ${it.startTime} — ${it.subject}" } +
            if (changed.size > 5) "\n…" else ""
        notify(context, 2, CH_CHANGES, context.resources.getQuantityString(R.plurals.notif_changed_title, changed.size, changed.size), text)
    }

    private fun dayLabel(date: String) = java.time.LocalDate.parse(date)
        .format(DateTimeFormatter.ofPattern("EE d.MM", java.util.Locale.forLanguageTag("ru")))

    /** Предложить добавить виджет на главный экран (Android 8+). */
    fun requestPin(context: Context): Boolean {
        val m = context.getSystemService(AppWidgetManager::class.java)
        if (!m.isRequestPinAppWidgetSupported) return false
        return m.requestPinAppWidget(ComponentName(context, IzyWidgetReceiver::class.java), null, null)
    }
}

/** Будильники перерисовки и напоминаний, перезагрузка, смена времени и часового пояса. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (intent.action == "app.izyday.REMIND") Widgets.remindLeave(context)
                Widgets.refresh(context)
            } finally {
                pending.finish()
            }
        }
    }
}
