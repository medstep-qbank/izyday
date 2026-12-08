package app.izyday.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.izyday.R
import app.izyday.core.BishkekTime
import app.izyday.core.Origin
import app.izyday.core.ShownLesson
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import java.util.Locale

/** Фирменные цвета — те же, что в веб-версии (web/app.css). */
object Izy {
    val Brand = Color(0xFF5B4BFF)
    val Brand2 = Color(0xFF9B5CFF)
    val Accent = Color(0xFFFF6A4D)
    val Mint = Color(0xFF12B886)
    val Amber = Color(0xFFF59F00)
    val Danger = Color(0xFFE5484D)
    val Hero = Brush.linearGradient(listOf(Color(0xFF5B4BFF), Color(0xFF8A52FF), Color(0xFFC057FF)))
    val Calm = Brush.linearGradient(listOf(Color(0xFF0A0F24), Color(0xFF141B3D), Color(0xFF1E2A5A)))
}

private val LightColors = lightColorScheme(
    primary = Izy.Brand, onPrimary = Color.White, secondary = Izy.Brand2, tertiary = Izy.Accent, error = Izy.Danger,
    background = Color(0xFFF3F2FA), surface = Color(0xFFF3F2FA), onSurface = Color(0xFF16142B), onBackground = Color(0xFF16142B),
    onSurfaceVariant = Color(0xFF6C6884), surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF7F6FD), outlineVariant = Color(0xFFE7E4F3),
    secondaryContainer = Color(0x245B4BFF), onSecondaryContainer = Izy.Brand,
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF8A7DFF), onPrimary = Color.White, secondary = Izy.Brand2, tertiary = Izy.Accent, error = Izy.Danger,
    background = Color(0xFF0D0C17), surface = Color(0xFF0D0C17), onSurface = Color(0xFFF2F0FF), onBackground = Color(0xFFF2F0FF),
    onSurfaceVariant = Color(0xFFA19DC2), surfaceContainerLowest = Color(0xFF19172B), surfaceContainerLow = Color(0xFF19172B),
    surfaceContainer = Color(0xFF19172B), surfaceContainerHigh = Color(0xFF211F37), outlineVariant = Color(0xFF2B2847),
    secondaryContainer = Color(0x338A7DFF), onSecondaryContainer = Color(0xFFB9B1FF),
)

@Composable
fun IzyTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp)),
        typography = base.copy(
            headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp),
            headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp),
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
        ),
        content = content,
    )
}

val RU: Locale = Locale.forLanguageTag("ru")

/** «пн, 30 ноября» */
fun dayTitle(date: String): String {
    val d = LocalDate.parse(date)
    return d.dayOfWeek.getDisplayName(JTextStyle.SHORT, RU) + ", " + d.format(DateTimeFormatter.ofPattern("d MMMM", RU))
}

/** «пятница, 4 декабря» */
fun longDayTitle(date: String): String {
    val d = LocalDate.parse(date)
    return d.dayOfWeek.getDisplayName(JTextStyle.FULL, RU) + ", " + d.format(DateTimeFormatter.ofPattern("d MMMM", RU))
}

fun shortDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("d MMM", RU))

fun dateTime(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(BishkekTime.ZONE).format(DateTimeFormatter.ofPattern("d MMM, HH:mm", RU))

@Composable
fun durationText(minutes: Long): String =
    if (minutes < 60) stringResource(R.string.minutes_short, minutes.toInt())
    else stringResource(R.string.hours_minutes_short, (minutes / 60).toInt(), (minutes % 60).toInt())

fun ShownLesson.place(): String = listOfNotNull(building, room).joinToString(", ")

/** Белая карточка с мягкой тенью — основной «кирпичик» интерфейса. */
@Composable
fun SoftCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.shadow(6.dp, shape, ambientColor = Izy.Brand.copy(alpha = .25f), spotColor = Izy.Brand.copy(alpha = .25f))
            .clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        content = content,
    )
}

@Composable
fun Tag(text: String, color: Color) = Text(
    text, color = color, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
    modifier = Modifier.background(color.copy(alpha = 0.13f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Badges(l: ShownLesson) {
    val items = buildList {
        when {
            l.origin == Origin.CUSTOM -> add(stringResource(R.string.badge_custom) to Izy.Accent)
            l.lessonType.isNotBlank() -> add(l.lessonType to if (l.lessonType.lowercase().startsWith("лек")) Izy.Brand else Izy.Mint)
        }
        if (l.cancelled) add(stringResource(R.string.badge_cancelled) to Izy.Danger)
        when (l.origin) {
            Origin.EDITED -> add(stringResource(R.string.badge_edited) to Izy.Brand)
            Origin.CONFLICT -> add(stringResource(R.string.badge_conflict) to Izy.Amber)
            Origin.ORPHAN -> add(stringResource(R.string.badge_orphan) to Izy.Brand2)
            else -> {}
        }
        if (l.site?.isExam == true) add(stringResource(R.string.badge_exam) to Izy.Danger)
    }
    if (items.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((text, color) in items) Tag(text, color)
    }
}

/** Пара в ленте дня: время слева, линия с точкой, карточка справа. */
@Composable
fun LessonRow(l: ShownLesson, now: Instant = Instant.now(), onClick: () -> Unit) {
    val start = BishkekTime.instantOf(l.date, l.startTime)
    val end = BishkekTime.instantOf(l.date, l.endTime)
    val past = l.cancelled || !now.isBefore(end)
    val live = !past && !now.isBefore(start)
    val line = MaterialTheme.colorScheme.outlineVariant
    val dotColor = if (past) MaterialTheme.colorScheme.onSurfaceVariant else Izy.Brand
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 16.dp).then(if (past) Modifier.alpha(0.55f) else Modifier)) {
        Column(Modifier.width(52.dp).padding(top = 14.dp), horizontalAlignment = Alignment.End) {
            Text(l.startTime, fontWeight = FontWeight.ExtraBold)
            Text(l.endTime, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.width(2.dp).fillMaxHeight().background(line))
            // текущая пара — залитая точка с ореолом, остальные — кольцо
            val dot = if (live) Modifier.size(14.dp).background(Izy.Brand, CircleShape)
            else Modifier.size(14.dp).background(MaterialTheme.colorScheme.surfaceContainerLowest, CircleShape).border(3.dp, dotColor, CircleShape)
            Box(
                Modifier.padding(top = if (live) 14.dp else 18.dp)
                    .then(if (live) Modifier.background(Izy.Brand.copy(alpha = .2f), CircleShape).padding(4.dp) else Modifier).then(dot),
            )
        }
        SoftCard(Modifier.weight(1f).padding(vertical = 5.dp), onClick = onClick) {
            Text(
                l.subject, fontWeight = FontWeight.Bold,
                textDecoration = if (l.cancelled) TextDecoration.LineThrough else null,
            )
            if (l.place().isNotEmpty()) Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Place, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
                Text(l.place(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            Badges(l)
        }
    }
}


/** Градиентная карточка-герой на экране «Сегодня». */
@Composable
fun HeroCard(brush: Brush = Izy.Hero, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Column(
        Modifier.fillMaxWidth().shadow(16.dp, shape, ambientColor = Izy.Brand, spotColor = Izy.Brand).clip(shape).background(brush)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(22.dp),
        content = content,
    )
}

@Composable
fun HeroLabel(text: String, live: Boolean = false) = Row(
    Modifier.background(Color.White.copy(alpha = .2f), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (live) Box(Modifier.size(8.dp).background(Color(0xFF7DFFCB), CircleShape))
    if (live) Spacer(Modifier.width(8.dp))
    Text(text.uppercase(RU), color = Color.White, style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = .4.sp))
}

/** Оранжевая плашка «Выйти в 09:45 / через 12 мин». */
@Composable
fun LeavePill(title: String, sub: String) = Row(
    Modifier.shadow(8.dp, RoundedCornerShape(14.dp), spotColor = Izy.Accent).background(Izy.Accent, RoundedCornerShape(14.dp))
        .padding(horizontal = 14.dp, vertical = 9.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column {
        Text(title, color = Color.White, fontWeight = FontWeight.ExtraBold)
        Text(sub, color = Color.White.copy(alpha = .9f), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun GhostPill(text: String, onClick: (() -> Unit)? = null) = Text(
    text, color = Color.White, fontWeight = FontWeight.Bold,
    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .2f))
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 14.dp, vertical = 12.dp),
)

/** «Мой город» мэрии (где сейчас автобус); если не установлен — карта транспорта мэрии в браузере. */
fun openBusTracker(context: Context) {
    val app = context.packageManager.getLaunchIntentForPackage("kg.cdt.townsman")
    try {
        context.startActivity((app ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://e-meria.kg/transport-map"))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_maps, Toast.LENGTH_SHORT).show()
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
