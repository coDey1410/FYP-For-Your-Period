// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import androidx.work.*
import app.fyp.core.AppGraph
import app.fyp.core.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.*
import java.util.concurrent.TimeUnit

/** Notification choices. Kept beside the settings, not in them: a restored backup goes back to discreet. */
@Serializable
data class NotifyPrefs(val ownWords: Boolean = false, val onLockScreen: Boolean = false)

/** Small profile-only rows in the encrypted settings table. */
internal class SideStore(private val dao: FypDao) {
    private suspend fun read(key: String) = dao.settingsNow().find { it.key == key }?.value
    suspend fun delivered(): Map<Long, Long> = read(DELIVERED)?.let { runCatching { Json.decodeFromString<Map<Long, Long>>(it) }.getOrNull() }.orEmpty()
    suspend fun putDelivered(m: Map<Long, Long>) = dao.putSettings(listOf(SettingRow(DELIVERED, Json.encodeToString(m))))
    suspend fun prefs(): NotifyPrefs = decodePrefs(read(PREFS))
    suspend fun putPrefs(p: NotifyPrefs) = dao.putSettings(listOf(SettingRow(PREFS, Json.encodeToString(NotifyPrefs.serializer(), p))))
    companion object {
        private const val DELIVERED = "profile.delivered"
        const val PREFS = "profile.notify"
        fun decodePrefs(text: String?) = text?.let { runCatching { Json.decodeFromString<NotifyPrefs>(it) }.getOrNull() } ?: NotifyPrefs()
    }
}

/** The Android side of reminders. Everything here is replaceable in tests. */
interface ReminderPlatform {
    val exact: Boolean
    fun show(r: Reminder, prefs: NotifyPrefs)
    fun dismiss(id: Long)
    /** One alarm for the whole app, at the earliest next moment. Null clears it. */
    fun wakeAt(at: Instant?)
}

/**
 * One idempotent step, run at every alarm, boot, clock change, app update, data change and once a day:
 * show what is due, remember that it was shown, set a single alarm for whatever comes next.
 */
class ReminderEngine(private val repo: FypRepository, private val platform: ReminderPlatform) {
    private val dao = repo.dao
    private val side = SideStore(dao)

    suspend fun tick() = gate.withLock {
        val now = repo.clock.instant()
        val context = FireContext(now, ZoneId.systemDefault(), repo.snapshotNow().upcoming.map { it.nextPeriod }, if (platform.exact) Duration.ZERO else INEXACT_LEAD)
        val done = dao.reminderEventsNow().groupBy({ it.reminderId }, { it.date }).mapValues { it.value.toSet() }
        val rows = dao.remindersNow()
        val before = side.delivered()
        val delivered = before.filterKeys { id -> rows.any { it.id == id } }.toMutableMap()
        fun next(r: Reminder) = nextFire(r, context, done[r.id].orEmpty(), delivered[r.id]?.let(Instant::ofEpochMilli))

        val due = rows.filter { r -> next(r)?.let { it <= now } == true }
        if (due.isNotEmpty()) {
            val prefs = side.prefs()
            due.forEach { r -> delivered[r.id] = now.toEpochMilli(); platform.show(r, prefs) }
        }
        val spent = due.filter { it.kind.isTimer || (it.everyDays <= 0 && !it.kind.followsForecast) }
        if (spent.isNotEmpty()) dao.putReminders(spent.map { it.copy(enabled = false) })
        if (delivered != before) side.putDelivered(delivered)
        platform.wakeAt((rows - spent.toSet()).mapNotNull(::next).minOrNull())
    }

    /** A new or changed reminder starts from now; it never fires for a time that had already passed when it was saved. */
    suspend fun save(r: Reminder): Long {
        val id = gate.withLock {
            val id = if (r.id == 0L) dao.addReminder(r) else { dao.putReminders(listOf(r)); r.id }
            side.putDelivered(side.delivered() + (id to repo.clock.millis()))
            id
        }
        platform.dismiss(id)
        tick()
        return id
    }

    suspend fun markDone(id: Long) {
        val r = dao.remindersNow().find { it.id == id } ?: return platform.dismiss(id)
        val now = repo.clock.instant()
        val done = dao.reminderEventsNow().filter { it.reminderId == id }.map { it.date }.toSet()
        val day = doseDate(r, now.atZone(ZoneId.systemDefault()), done)
        // A second tap on the same dose is not a second dose.
        if (r.kind.isTimer || day !in done) dao.putReminderEvents(listOf(ReminderEvent(0, id, day, now.toEpochMilli())))
        if (r.kind.isTimer) dao.putReminders(listOf(r.copy(enabled = false, fireAtMillis = null)))
        platform.dismiss(id)
        tick()
    }

    companion object {
        /** Alarms Android may delay. Early is the safe direction for a change timer. */
        val INEXACT_LEAD: Duration = Duration.ofMinutes(20)
        private val gate = Mutex()
    }
}

/** core has no delete for events, so this goes through the database inside a Room transaction, which keeps the flows live. */
internal suspend fun AppGraph.deleteReminderEvents(where: String, vararg args: Any) = db.withTransaction {
    db.openHelper.writableDatabase.execSQL("DELETE FROM reminder_events WHERE $where", args)
}

/** Opens the app through MainActivity itself, because the launcher alias it was found by may be switched off later. */
internal fun Context.openAppIntent(extra: String? = null): Intent {
    val launch = packageManager.getLaunchIntentForPackage(packageName) ?: Intent(Intent.ACTION_MAIN).setPackage(packageName)
    launch.component?.let { c ->
        runCatching { packageManager.getActivityInfo(c, 0).targetActivity }.getOrNull()?.let { launch.setClassName(packageName, it) }
    }
    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (extra != null) launch.putExtra(EXTRA_OPEN, extra)
    return launch
}
/** Read by MainActivity if it wants to open a place directly. Values: "quick_log", "reminders". */
const val EXTRA_OPEN = "app.fyp.extra.OPEN"

class AndroidReminders(context: Context) : ReminderPlatform {
    private val app = context.applicationContext
    private val alarms = app.getSystemService(AlarmManager::class.java)
    private val shade = NotificationManagerCompat.from(app)

    override val exact: Boolean get() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    override fun wakeAt(at: Instant?) {
        val intent = tickIntent()
        if (at == null) return alarms.cancel(intent)
        try {
            if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
        } catch (e: SecurityException) {
            // The permission can be withdrawn between the check and the call.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
        }
    }

    private fun tickIntent() = PendingIntent.getBroadcast(app, 0, Intent(app, ReminderReceiver::class.java).setAction(ReminderReceiver.TICK), FLAGS)

    override fun show(r: Reminder, prefs: NotifyPrefs) {
        if (!canNotify(app)) return
        val channel = if (r.kind.isTimer) TIMERS else GENTLE
        shade.createNotificationChannelsCompat(listOf(
            channel(GENTLE, "gentle reminders", NotificationManagerCompat.IMPORTANCE_DEFAULT),
            channel(TIMERS, "timers", NotificationManagerCompat.IMPORTANCE_HIGH),
        ))
        val text = if (prefs.ownWords && r.title.isNotBlank()) r.title else discreetCopy(r)
        fun base(line: String) = NotificationCompat.Builder(app, channel).setSmallIcon(R.drawable.profile_ic_notify).setContentTitle(line)
        val open = PendingIntent.getActivity(app, r.id.toInt(), app.openAppIntent("reminders".takeIf { r.kind != ReminderKind.CHECK_IN } ?: "quick_log"), FLAGS)
        val b = base(text).setContentIntent(open).setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            // The header carries the app's name, so by default the lock screen shows nothing at all.
            .setVisibility(if (prefs.onLockScreen) NotificationCompat.VISIBILITY_PRIVATE else NotificationCompat.VISIBILITY_SECRET)
            .setPublicVersion(base(discreetCopy(r)).build())
        if (r.kind.isDose || r.kind.isTimer) {
            val done = Intent(app, ReminderReceiver::class.java).setAction(ReminderReceiver.DONE).putExtra(ReminderReceiver.ID, r.id)
            b.addAction(NotificationCompat.Action.Builder(0, "done", PendingIntent.getBroadcast(app, r.id.toInt(), done, FLAGS)).setAuthenticationRequired(true).build())
        }
        try { shade.notify(r.id.toInt(), b.build()) } catch (e: SecurityException) { /* permission withdrawn just now */ }
    }

    private fun channel(id: String, name: String, importance: Int) = androidx.core.app.NotificationChannelCompat.Builder(id, importance).setName(name).setShowBadge(false).build()

    override fun dismiss(id: Long) = shade.cancel(id.toInt())

    fun cancelEverything() {
        alarms.cancel(tickIntent()); shade.cancelAll()
        WorkManager.getInstance(app).cancelAllWork()
    }

    companion object {
        private const val GENTLE = "gentle"
        private const val TIMERS = "timers"
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        fun canNotify(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
}

/** Brings alarms and widgets in line with the data. Safe to call at any time; never throws. */
object Upkeep {
    /** Set while erasing: leaving the app must not reopen what is being destroyed. */
    @Volatile internal var halted = false

    suspend fun run(context: Context, graph: AppGraph) {
        if (halted) return
        quietly { ReminderEngine(graph.repo, AndroidReminders(context)).tick() }
        quietly { refreshWidgets(context) }
        quietly { DailyRefresh.schedule(context) }
    }
    /** For receivers and workers, where the database may not open at all. */
    suspend fun runFromBackground(context: Context) = quietly { if (!halted) run(context, withContext(Dispatchers.IO) { AppGraph.get(context) }) }
}

internal suspend fun quietly(block: suspend () -> Unit) {
    try { block() } catch (e: CancellationException) { throw e } catch (e: Throwable) { /* never logged: messages could carry health data */ }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                if (intent.action == DONE) quietly {
                    ReminderEngine(AppGraph.get(app).repo, AndroidReminders(app)).markDone(intent.getLongExtra(ID, -1))
                }
                Upkeep.runFromBackground(app)
            } finally { pending?.finish() }
        }
    }
    companion object {
        const val TICK = "app.fyp.profile.TICK"
        const val DONE = "app.fyp.profile.DONE"
        const val ID = "id"
    }
}

/** A safety net for alarms that Android dropped and for forecasts that moved on their own. */
class DailyRefresh(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result { Upkeep.runFromBackground(applicationContext); return Result.success() }
    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("daily-refresh", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<DailyRefresh>(1, TimeUnit.DAYS).build())
        }
    }
}
