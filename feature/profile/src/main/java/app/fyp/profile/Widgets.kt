// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.*
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.color.ColorProvider
import androidx.glance.layout.*
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider
import app.fyp.core.AppGraph
import app.fyp.core.data.*
import app.fyp.core.design.*
import app.fyp.core.engine.CycleSnapshot
import app.fyp.core.engine.Phase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateStyle
import java.util.Locale

/** What a widget says. [phase] tints it, and stays null whenever the widget must not hint at anything. */
data class WidgetModel(val big: String, val small: String, val top: String, val phase: Phase? = null, val theme: ThemeId = ThemeId.BOTANICAL, val darkMode: DarkMode = DarkMode.SYSTEM)

/** Neutral means a plain date, like any calendar widget. It says nothing about why the date is there. */
fun neutralWidget(today: LocalDate, s: Settings = Settings()) = WidgetModel(
    "${today.dayOfMonth}", today.format(DateTimeFormatter.ofPattern("MMMM", Locale.getDefault())).lowercase(),
    today.dayOfWeek.getDisplayName(DateStyle.FULL, Locale.getDefault()).lowercase(), null, s.theme, s.darkMode)

fun widgetModel(s: Settings, snap: CycleSnapshot): WidgetModel {
    val neutral = neutralWidget(snap.today, s)
    val day = snap.cycleDay
    if (!s.widgetShowsCycle || day == null || !s.predicts) return neutral
    val left = snap.daysUntilNext
    val small = when {
        snap.isBleeding || left == null -> "take it gently"
        snap.daysLate > 0 -> "later than estimated"
        left < 0 -> "any day now"
        left == 0 -> "estimated today"
        else -> "about ${left.days()} to go"
    }
    return neutral.copy(big = "$day", small = small, top = "day", phase = snap.phase)
}

internal suspend fun loadModel(context: Context): WidgetModel = withContext(Dispatchers.IO) {
    try {
        val repo = AppGraph.get(context).repo
        widgetModel(repo.settingsNow(), repo.snapshotNow())
    } catch (e: CancellationException) { throw e }
    // No key, no database, no memory: a widget still has to draw something.
    catch (e: Throwable) { neutralWidget(LocalDate.now()) }
}

private fun WidgetModel.color(pick: (FypColors, PhaseColors) -> Color): ColorProvider {
    fun of(dark: Boolean) = fypColors(theme, dark).let { pick(it, it.of(phase)) }
    return when (darkMode) {
        DarkMode.SYSTEM -> ColorProvider(of(false), of(true))
        DarkMode.LIGHT -> ColorProvider(of(false), of(false))
        DarkMode.DARK -> ColorProvider(of(true), of(true))
    }
}

@Composable
internal fun CountdownContent(m: WidgetModel, open: Intent) {
    Column(
        GlanceModifier.fillMaxSize().background(m.color { c, p -> if (m.phase == null) c.canvas else p.aura }).cornerRadius(26.dp)
            .clickable(actionStartActivity(open)).padding(14.dp).semantics { contentDescription = "${m.top} ${m.big}, ${m.small}" },
        Alignment.CenterVertically, Alignment.CenterHorizontally,
    ) {
        Text(m.top, style = TextStyle(m.color { c, _ -> c.textSoft }, 13.sp, FontWeight.Medium))
        Text(m.big, style = TextStyle(m.color { c, _ -> c.text }, 44.sp, FontWeight.Normal, fontFamily = FontFamily.Serif), maxLines = 1)
        Text(m.small, style = TextStyle(m.color { c, p -> if (m.phase == null) c.textSoft else p.ink }, 13.sp, FontWeight.Medium, textAlign = TextAlign.Center), maxLines = 2)
    }
}

@Composable
internal fun QuickLogContent(m: WidgetModel, open: Intent) {
    Box(GlanceModifier.fillMaxSize().background(m.color { c, _ -> c.canvas }).cornerRadius(26.dp).clickable(actionStartActivity(open))
        .semantics { contentDescription = "add a note for today" }, Alignment.Center) {
        // Always in the resting colour, so the tint cannot give the phase away.
        Box(GlanceModifier.size(48.dp).background(m.copy(phase = null).color { _, p -> p.ink }).cornerRadius(24.dp), Alignment.Center) {
            Image(ImageProvider(R.drawable.profile_ic_plus), null, GlanceModifier.size(24.dp), colorFilter = ColorFilter.tint(m.color { c, _ -> c.onInk }))
        }
    }
}

class CountdownWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val m = loadModel(context); val open = context.openAppIntent()
        provideContent { CountdownContent(m, open) }
    }
}
class QuickLogWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val m = loadModel(context); val open = context.openAppIntent("quick_log")
        provideContent { QuickLogContent(m, open) }
    }
}
class CountdownWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CountdownWidget()
    override fun onEnabled(context: Context) { super.onEnabled(context); scheduleMidnight(context) }
}
class QuickLogWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = QuickLogWidget() }

private val receivers = listOf(CountdownWidgetReceiver::class.java, QuickLogWidgetReceiver::class.java)
private fun ids(context: Context, receiver: Class<*>) = AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, receiver)) ?: IntArray(0)

internal suspend fun refreshWidgets(context: Context) {
    if (receivers.all { ids(context, it).isEmpty() }) return
    CountdownWidget().updateAll(context)
    QuickLogWidget().updateAll(context)
    scheduleMidnight(context)
}

/** Wakes nothing: the date only has to be right by the next time someone looks. Re-armed by each refresh. */
internal fun scheduleMidnight(context: Context) {
    val zone = ZoneId.systemDefault()
    val at = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() + 5_000
    val intent = PendingIntent.getBroadcast(context, 1, Intent(context, ReminderReceiver::class.java).setAction(MIDNIGHT), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    context.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, at, 10 * 60_000L, intent)
}
private const val MIDNIGHT = "app.fyp.profile.MIDNIGHT"

/** Pushed directly rather than through Glance, so nothing stale is left on the home screen when the process ends. */
internal fun blankWidgets(context: Context) {
    val manager = AppWidgetManager.getInstance(context) ?: return
    receivers.forEach { r -> ids(context, r).takeIf { it.isNotEmpty() }?.let { manager.updateAppWidget(it, RemoteViews(context.packageName, R.layout.profile_widget_blank)) } }
    context.getSystemService(AlarmManager::class.java).cancel(PendingIntent.getBroadcast(context, 1,
        Intent(context, ReminderReceiver::class.java).setAction(MIDNIGHT), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
}
