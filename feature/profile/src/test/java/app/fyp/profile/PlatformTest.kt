// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import app.fyp.core.data.*
import app.fyp.core.design.Fyp
import app.fyp.testkit.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Instant

@OptIn(ExperimentalGlanceRemoteViewsApi::class)
class PlatformTest : SnapTest() {
    private val shade get() = context.getSystemService(NotificationManager::class.java)
    private fun allow() = shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    private val pill = Reminder(7, ReminderKind.PILL, "take my pill", startDate = TODAY)

    private fun widgets(dark: Boolean) {
        val s = Settings(darkMode = if (dark) DarkMode.DARK else DarkMode.LIGHT); val intent = context.openAppIntent()
        val views = runBlocking {
            val snap = graph().repo.snapshotNow()
            listOf(widgetModel(s, snap), widgetModel(s.copy(widgetShowsCycle = true), snap)).map { m -> GlanceRemoteViews().compose(context, DpSize(150.dp, 150.dp)) { CountdownContent(m, intent) }.remoteViews } +
                GlanceRemoteViews().compose(context, DpSize(80.dp, 80.dp)) { QuickLogContent(widgetModel(s, snap), intent) }.remoteViews
        }
        snap("widgets", dark = dark) {
            Row(Modifier.fillMaxSize().background(Fyp.colors.hairline).padding(12.dp), Arrangement.spacedBy(12.dp)) {
                views.forEachIndexed { i, v -> AndroidView({ c -> FrameLayout(c).apply { addView(v.apply(c, this)) } }, Modifier.size(if (i == 2) 70.dp else 145.dp)) }
            }
        }
    }
    @Test fun widgetsLight() = widgets(false)
    @Test fun widgetsDark() = widgets(true)

    @Test fun noDatabaseMeansANeutralWidgetNotACrash() = runBlocking {
        // SQLCipher and the Keystore cannot load here, which is exactly the failure to survive.
        assertNull(loadModel(context).phase); Upkeep.runFromBackground(context)
    }

    @Test fun notificationsStayDiscreet() {
        allow(); val a = AndroidReminders(context)
        a.show(pill, NotifyPrefs()); var n = shade.activeNotifications.single().notification
        assertEquals(Notification.VISIBILITY_SECRET, n.visibility); assertEquals("your daily nudge is here", n.extras.getString(Notification.EXTRA_TITLE)); assertEquals("done", n.actions.single().title)
        a.show(pill, NotifyPrefs(ownWords = true, onLockScreen = true)); n = shade.activeNotifications.single().notification
        assertEquals("take my pill", n.extras.getString(Notification.EXTRA_TITLE)); assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        assertEquals("your daily nudge is here", n.publicVersion.extras.getString(Notification.EXTRA_TITLE))
        a.dismiss(7); assertEquals(0, shade.activeNotifications.size)
    }
    @Test fun oneAlarmExactOnlyWhenAllowed() {
        val a = AndroidReminders(context); val alarms = shadowOf(context.getSystemService(AlarmManager::class.java)); val at = Instant.ofEpochMilli(System.currentTimeMillis() + 3_600_000)
        ShadowAlarmManager.setCanScheduleExactAlarms(false); assertFalse(a.exact); a.wakeAt(at); a.wakeAt(at.plusSeconds(60))
        assertEquals(at.plusSeconds(60).toEpochMilli(), alarms.scheduledAlarms.single().triggerAtMs)
        ShadowAlarmManager.setCanScheduleExactAlarms(true); assertTrue(a.exact); a.wakeAt(at); assertEquals(1, alarms.scheduledAlarms.size)
        a.wakeAt(null); assertTrue(alarms.scheduledAlarms.isEmpty())
    }
    @Test fun bigTextLock() { RuntimeEnvironment.setFontScale(1.3f); snap("lock-bigtext") { LockScreen(false) {} } }
    @Test fun bigTextProfile() { RuntimeEnvironment.setFontScale(1.3f); snap("profile-bigtext") { ProfileScreen() } }
    @Test fun bigTextOnboarding() { RuntimeEnvironment.setFontScale(1.3f); snap("onboarding-bigtext", graph { }) { OnboardingScreen() } }
}
