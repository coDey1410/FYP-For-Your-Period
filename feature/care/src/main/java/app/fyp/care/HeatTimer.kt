// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.*
import android.provider.Settings.Global
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.fyp.core.AppGraph
import app.fyp.core.data.FypRepository
import app.fyp.core.data.ReliefType
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/*
 * Why a foreground service with an alarm behind it, and not just one of them.
 *
 * This timer tells someone to take heat off their skin, so lateness matters.
 * - Exact alarms need SCHEDULE_EXACT_ALARM, which is denied by default since Android 14 and means a trip to system
 *   settings; USE_EXACT_ALARM is reserved for alarm and calendar apps. Inexact alarms may be batched up to 75% of the
 *   delay late: 15 minutes on a 20 minute timer.
 * - A foreground service holding a partial wake lock stays on time with the screen off, for at most 30 minutes.
 *   Of the Android 14+ types, shortService stops after 3 minutes, health needs a sensor or activity permission this
 *   timer has no use for, and dataSync or mediaPlayback would be untrue. specialUse is the honest one; it needs the
 *   manifest property, and a short declaration in Play Console.
 * - The inexact alarm is a safety net: if the system kills the process and cannot bring the service back, the
 *   notification still arrives, only possibly late.
 *
 * The truth is always the stored elapsed-realtime end (HeatRun), so the screen is right whatever happened in between.
 */
internal object HeatTimer {
    private const val CHANNEL_RUNNING = "timer_running"
    private const val CHANNEL_DONE = "timer_done"
    const val ID_RUNNING = 4101
    const val ID_DONE = 4102
    const val EXTRA_END = "end"
    const val ACTION_STOP = "app.fyp.care.STOP_TIMER"
    private val lock = Mutex()

    fun boot(context: Context): Int = Global.getInt(context.contentResolver, Global.BOOT_COUNT, 0)

    suspend fun start(context: Context, repo: FypRepository, minutes: Int, painBefore: Int?) {
        val now = SystemClock.elapsedRealtime()
        val run = HeatRun(now, now + minutes * 60_000L, repo.clock.millis(), boot(context), painBefore)
        lock.withLock { CareStore(repo).putHeat(run) }
        cancelDone(context)
        context.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, run.endElapsed + 3_000, alarmIntent(context))
        // Refused only if the app left the foreground in this instant; the alarm still covers that.
        runCatching { ContextCompat.startForegroundService(context, Intent(context, HeatTimerService::class.java).putExtra(EXTRA_END, run.endElapsed)) }
    }

    /** Records the session if it has ended or [early] is true. Safe to call from several places; false if there was nothing to do. */
    suspend fun finish(context: Context, repo: FypRepository, early: Boolean = false): Boolean = lock.withLock {
        val store = CareStore(repo)
        val run = store.heatNow()?.takeIf { it.reliefId == null } ?: return false
        val now = SystemClock.elapsedRealtime(); val boot = boot(context)
        if (!early && !run.isOver(now, boot)) return false
        val spent = run.spentSeconds(now, boot, repo.clock.millis())
        store.putHeat(if (spent < MIN_RECORDED_SECONDS) null else run.copy(reliefId = repo.addRelief(ReliefType.HEAT, run.startWall, spent, run.painBefore)))
        true
    }

    suspend fun stop(context: Context, repo: FypRepository) {
        finish(context, repo, early = true)
        cancelAlarm(context)
        context.stopService(Intent(context, HeatTimerService::class.java))
    }

    /** After the check-in, answered or skipped. */
    suspend fun clear(context: Context, repo: FypRepository, painAfter: Int?) = lock.withLock {
        val store = CareStore(repo)
        val id = store.heatNow()?.reliefId
        if (id != null && painAfter != null) repo.setReliefPainAfter(id, painAfter)
        store.putHeat(null)
        cancelDone(context)
    }

    fun cancelAlarm(context: Context) = context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context))
    fun cancelDone(context: Context) = NotificationManagerCompat.from(context).cancel(ID_DONE)

    private fun alarmIntent(context: Context) = PendingIntent.getBroadcast(context, 0, Intent(context, HeatAlarmReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    /** Resolves to whichever launcher identity is active, so nothing here names the app. */
    private fun openApp(context: Context) = context.packageManager.getLaunchIntentForPackage(context.packageName)
        ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }

    private fun channels(context: Context) = context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(
        NotificationChannel(CHANNEL_RUNNING, "Timer running", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        NotificationChannel(CHANNEL_DONE, "Timer finished", NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true); vibrationPattern = BUZZ },
    ))

    fun running(context: Context, endElapsed: Long): Notification {
        channels(context)
        val stop = PendingIntent.getService(context, 1, Intent(context, HeatTimerService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(context, CHANNEL_RUNNING).setSmallIcon(R.drawable.ic_care_timer).setContentTitle("timer running")
            .setOngoing(true).setSilent(true).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setWhen(System.currentTimeMillis() + endElapsed - SystemClock.elapsedRealtime())
            .setContentIntent(openApp(context)).addAction(0, "stop", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE).build()
    }

    fun canNotify(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    fun notifyDone(context: Context) {
        channels(context)
        if (canNotify(context)) {
            @Suppress("MissingPermission") // canNotify checks it
            NotificationManagerCompat.from(context).notify(ID_DONE, NotificationCompat.Builder(context, CHANNEL_DONE).setSmallIcon(R.drawable.ic_care_timer)
                .setContentTitle("your timer is done").setContentText("time to switch off and take a break").setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM).setVibrate(BUZZ).setOnlyAlertOnce(true).setAutoCancel(true).setContentIntent(openApp(context)).build())
        } else buzz(context) // No permission to show anything, but a safety timer should not end in silence.
    }

    private val BUZZ = longArrayOf(0, 300, 200, 300)
    private fun buzz(context: Context) {
        val v = if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java).defaultVibrator
            else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
        val effect = VibrationEffect.createWaveform(BUZZ, -1)
        if (Build.VERSION.SDK_INT >= 33) v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        else @Suppress("DEPRECATION") v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
    }

    /** Opens the encrypted database if needed. A failure must not stop the notification or crash the process. */
    suspend fun finishQuietly(context: Context, early: Boolean): Boolean? = withContext(Dispatchers.IO) {
        try { finish(context, AppGraph.get(context).repo, early) } catch (e: CancellationException) { throw e } catch (_: Throwable) { null }
    }
}

class HeatTimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock? = null
    private var ending = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == HeatTimer.ACTION_STOP) { end(early = true); return START_NOT_STICKY }
        val end = intent?.getLongExtra(HeatTimer.EXTRA_END, 0L) ?: 0L
        val left = end - SystemClock.elapsedRealtime()
        // A redelivered intent from before a reboot would point far ahead; no session is that long.
        if (end == 0L || left > HEAT_MINUTES.max() * 60_000L + 1_000) { stopSelf(); return START_NOT_STICKY }
        try {
            ServiceCompat.startForeground(this, HeatTimer.ID_RUNNING, HeatTimer.running(this, end), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        } catch (_: IllegalStateException) { stopSelf(); return START_NOT_STICKY } // Not allowed from the background: the alarm takes over.
        ending = false
        release()
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fyp:timer").apply { setReferenceCounted(false); acquire(left.coerceAtLeast(0) + 15_000) }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ end(early = false) }, left.coerceAtLeast(0))
        return START_REDELIVER_INTENT
    }

    private fun end(early: Boolean) {
        if (ending) return
        ending = true
        handler.removeCallbacksAndMessages(null)
        HeatTimer.cancelAlarm(this)
        if (!early) HeatTimer.notifyDone(this)
        scope.launch {
            HeatTimer.finishQuietly(applicationContext, early)
            ServiceCompat.stopForeground(this@HeatTimerService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun release() { wake?.let { if (it.isHeld) it.release() }; wake = null }
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); scope.cancel(); release(); super.onDestroy() }
}

/** The safety net described at the top of this file. */
class HeatAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync(); val app = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            // Null means the record could not be read: better one notification too many than none.
            try { if (HeatTimer.finishQuietly(app, early = false) != false) HeatTimer.notifyDone(app) } finally { pending.finish() }
        }
    }
}
