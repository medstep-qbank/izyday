package app.izyday.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.izyday.R
import app.izyday.core.Origin
import app.izyday.core.ShownLesson
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val Brand = Color(0xFF1F6FEB)

@Composable
fun IzyTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFF8AB4FF))
        else -> lightColorScheme(primary = Brand)
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

val RU: Locale = Locale.forLanguageTag("ru")

/** «пн, 30 ноя» */
fun dayTitle(date: String): String {
    val d = LocalDate.parse(date)
    return d.dayOfWeek.getDisplayName(TextStyle.SHORT, RU) + ", " + d.format(DateTimeFormatter.ofPattern("d MMMM", RU))
}

fun shortDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("d MMM", RU))

fun dateTime(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(app.izyday.core.BishkekTime.ZONE).format(DateTimeFormatter.ofPattern("d MMM, HH:mm", RU))

@Composable
fun durationText(minutes: Long): String =
    if (minutes < 60) stringResource(R.string.minutes_short, minutes.toInt())
    else stringResource(R.string.hours_minutes_short, (minutes / 60).toInt(), (minutes % 60).toInt())

fun ShownLesson.place(): String = listOfNotNull(building, room).joinToString(", ")

@Composable
fun Badges(l: ShownLesson) {
    val items = buildList {
        if (l.cancelled) add(stringResource(R.string.badge_cancelled) to MaterialTheme.colorScheme.error)
        when (l.origin) {
            Origin.EDITED -> add(stringResource(R.string.badge_edited) to MaterialTheme.colorScheme.primary)
            Origin.CONFLICT -> add(stringResource(R.string.badge_conflict) to Color(0xFFE07B00))
            Origin.ORPHAN -> add(stringResource(R.string.badge_orphan) to MaterialTheme.colorScheme.tertiary)
            Origin.CUSTOM -> add(stringResource(R.string.badge_custom) to MaterialTheme.colorScheme.secondary)
            Origin.SITE -> {}
        }
        if (l.site?.isExam == true) add(stringResource(R.string.badge_exam) to MaterialTheme.colorScheme.error)
    }
    if (items.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((text, color) in items) Text(
            text, color = color, style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun LessonRow(l: ShownLesson, onClick: () -> Unit) {
    val strike = if (l.cancelled) TextDecoration.LineThrough else null
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.width(56.dp)) {
            Text(l.startTime, fontWeight = FontWeight.Bold, textDecoration = strike)
            Text(l.endTime, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(l.subject, fontWeight = FontWeight.Medium, textDecoration = strike, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = listOf(l.lessonType, l.place()).filter { it.isNotBlank() }.joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Badges(l)
        }
    }
}

/** 2ГИС, если установлен; иначе любое приложение карт; иначе 2ГИС в браузере. */
fun openAddress(context: Context, address: String) {
    val q = Uri.encode("Бишкек, $address")
    val tries = listOf(
        Uri.parse("dgis://2gis.ru/search/$q"),
        Uri.parse("geo:0,0?q=$q"),
        Uri.parse("https://2gis.kg/bishkek/search/$q"),
    )
    for (uri in tries) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: ActivityNotFoundException) {}
    }
    Toast.makeText(context, R.string.no_maps, Toast.LENGTH_SHORT).show()
}
