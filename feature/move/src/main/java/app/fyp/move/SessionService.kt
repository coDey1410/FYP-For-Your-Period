// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * Keeps a running session alive with the screen off. It holds no state: [SessionControl] does.
 *
 * Foreground type is `health`, the type documented for exercise trackers. The alternatives do not fit: `mediaPlayback` needs real,
 * continuous playback (we speak a line a minute), `shortService` stops after three minutes, and `specialUse` is meant for cases no other
 * type covers. `health` needs FOREGROUND_SERVICE_HEALTH plus any one of a few permissions; we declare HIGH_SAMPLING_RATE_SENSORS because
 * it is the only one granted at install time without asking for access to the body or to activity. No sensor is read.
 */
class SessionService : LifecycleService() {
    private var watching = false
    private var lock: PowerManager.WakeLock? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val control = SessionControl.current()
        // Always answer startForegroundService first, even if we are about to stop.
        ServiceCompat.startForeground(this, ID, notification(control?.session?.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
        if (control == null) { quit(); return START_NOT_STICKY }
        when (intent?.action) { PAUSE -> control.pause(); RESUME -> control.resume(); STOP -> control.finish() }
        if (!watching) {
            watching = true
            lifecycleScope.launch {
                control.session.distinctUntilChangedBy { s -> s?.let { listOf(it.startedAtMillis, it.index, it.stage, it.running) } }.collect { s ->
                    if (s == null || s.stage == Stage.DONE) quit()
                    else {
                        keepAwake(if (s.running) s.remainingMs else 0)
                        getSystemService(NotificationManager::class.java).notify(ID, notification(s))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Bounded by what is left of the plan, so a bug can never drain the battery overnight. Renewed at each step. */
    private fun keepAwake(ms: Long) {
        lock?.takeIf { it.isHeld }?.release()
        lock = if (ms <= 0) null else getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fyp:timer")
            .apply { setReferenceCounted(false); acquire((ms + 30_000).coerceAtMost(MAX_AWAKE_MS)) }
    }

    private fun quit() { keepAwake(0); ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onDestroy() { keepAwake(0); super.onDestroy() }

    /** Shown on the lock screen, so it is just a timer: no exercise, no app purpose. The system draws the countdown. */
    private fun notification(s: Session?): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Timer", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        fun act(action: String) = PendingIntent.getService(this, action.hashCode(), Intent(this, SessionService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        val running = s?.running == true
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.move_ic_timer)
            .setContentTitle(if (running) "timer running" else "timer paused").setContentIntent(open)
            .setOngoing(true).setSilent(true).setOnlyAlertOnce(true).setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .apply { if (running) { setWhen(System.currentTimeMillis() + s!!.remainingMs); setUsesChronometer(true); setChronometerCountDown(true) } else setShowWhen(false) }
            .addAction(0, if (running) "pause" else "resume", act(if (running) PAUSE else RESUME)).addAction(0, "stop", act(STOP)).build()
    }

    companion object {
        internal const val PAUSE = "app.fyp.move.PAUSE"; internal const val RESUME = "app.fyp.move.RESUME"; internal const val STOP = "app.fyp.move.STOP"
        internal const val ID = 4107
        private const val CHANNEL = "move.timer"
        internal const val MAX_AWAKE_MS = 60 * 60_000L

        /** If the system refuses (for example a start from the background) the session still runs while the app is open. */
        internal fun start(context: Context) { runCatching { ContextCompat.startForegroundService(context, Intent(context, SessionService::class.java)) } }
    }
}
