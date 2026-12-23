// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.fyp.core.AppGraph
import app.fyp.core.data.*
import app.fyp.core.engine.Phase
import app.fyp.testkit.TODAY
import app.fyp.testkit.seedHistory
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ControlTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clock = Clock.fixed(TODAY.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())
    private val graph = AppGraph(context, FypDatabase.inMemory(context), clock).also { runBlocking { it.repo.seedHistory(currentDay = 2) } }
    private val melt = Catalog.routine("melt")!!
    @Volatile private var t = 0L
    private val said = java.util.concurrent.CopyOnWriteArrayList<Cue>()
    private val written = java.util.concurrent.CopyOnWriteArrayList<WorkoutSession>()
    private val scopes = mutableListOf<CoroutineScope>()

    private val health = object : HealthLink {
        override fun status() = HealthStatus.READY
        override suspend fun allowed() = true
        override suspend fun write(row: WorkoutSession, activity: Activity) { written += row }
    }
    private val coach = object : Coach { override fun cue(cue: Cue, routine: Routine, settings: Settings) { said += cue }; override fun hush() {}; override fun release() {} }
    private fun control() = CoroutineScope(SupervisorJob() + Dispatchers.Default).let { scopes += it; SessionControl(graph, it, { t }, coach, health) }.also { c -> until { c.loaded.value } }
    private fun until(what: suspend () -> Boolean) = runBlocking { withTimeout(5_000) { while (!what()) delay(10) } }
    private fun rows() = runBlocking { graph.repo.dao.workoutsNow() }
    @After fun stop() { scopes.forEach { it.cancel() } }

    @Test fun aFullSessionIsRecordedOnceWithEveryColumn() {
        val c = control(); c.start(melt, 7)
        // The phone slept through the whole thing; the ticker catches up by itself.
        t = 3_600_000
        until { rows().size == 1 && c.session.value?.recordedId != null }
        c.painAfter(3)
        until { rows().single().painAfter == 3 }
        val r = rows().single()
        assertEquals("melt", r.routineId); assertEquals("Cramp & Back Melt", r.routineTitle); assertEquals(TODAY, r.date); assertEquals(clock.millis(), r.startedAtMillis)
        assertEquals(melt.steps.sumOf { it.seconds }, r.totalDurationSeconds); assertEquals(8, r.exercisesCompleted)
        assertEquals(2, r.cycleDay); assertEquals(Phase.MENSTRUAL, r.cyclePhase); assertEquals(7, r.painBefore)
        assertTrue(Cue.Finished in said)
        assertTrue("sharing is off by default", written.isEmpty())
    }
    @Test fun endingEarlySavesRealTimeOnly() {
        val c = control(); c.start(melt, null); t = 45_000; c.finish()
        until { rows().size == 1 }
        rows().single().let { assertEquals(35, it.totalDurationSeconds); assertEquals(0, it.exercisesCompleted); assertNull(it.painBefore) }
    }
    @Test fun aFewSecondsAreNotSaved() { val c = control(); c.start(melt, 2); t = 20_000; c.finish(); c.painAfter(1); Thread.sleep(300); assertTrue(rows().isEmpty()) }
    @Test fun healthConnectGetsItWhenTurnedOn() {
        runBlocking { graph.repo.updateSettings { it.copy(healthConnectEnabled = true) } }
        val c = control(); c.start(melt, 5); t = 100_000; c.finish()
        until { written.size == 1 }
    }
    @Test fun survivesProcessDeath() {
        val a = control(); a.start(melt, 6); t = 80_000; a.pause()
        until { SessionControl.decode(saved())?.paused == true }
        scopes.forEach { it.cancel() }
        // A new process, after a reboot: the monotonic clock has started again.
        t = 5
        val b = control(); val s = b.session.value!!
        assertTrue(s.paused); assertEquals("melt", s.routineId); assertEquals(60_000, s.activeMs); assertEquals(6, s.painBefore)
        b.finish(); until { rows().size == 1 }; assertEquals(60, rows().single().totalDurationSeconds)
    }
    @Test fun startingAnotherKeepsTheFirst() {
        val c = control(); c.start(melt, 4); t = 90_000; c.pause(); c.start(Catalog.routine("breathe")!!, null)
        until { rows().size == 1 }; assertEquals("melt", rows().single().routineId); assertEquals("breathe", c.session.value!!.routineId)
    }
    @Test fun closingForgetsTheSession() { val c = control(); c.start(melt, 4); until { saved().orEmpty().isNotEmpty() }; c.close(); until { saved() == "" }; assertNull(c.session.value) }
    @Test fun savedStateDoesNotDisturbSettings() { val c = control(); c.start(melt, 4); until { saved().orEmpty().isNotEmpty() }; assertTrue(runBlocking { graph.repo.settingsNow().onboarded }) }

    @Test fun serviceShowsADiscreetTimerAndStops() {
        val c = control(); SessionControl.use(graph, c); c.start(melt, 4)
        val service = Robolectric.buildService(SessionService::class.java, Intent(context, SessionService::class.java)).create().startCommand(0, 1)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val n = shadowOf(service.get()).lastForegroundNotification
        val text = listOf(n.extras.getCharSequence("android.title"), n.extras.getCharSequence("android.text")).joinToString()
        assertTrue(text, "timer running" in text); assertEquals(listOf("pause", "stop"), n.actions.map { it.title.toString() })
        assertTrue(org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock().isHeld)
        service.get().onStartCommand(Intent(SessionService.PAUSE), 0, 2); shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(c.session.value!!.paused); assertFalse(org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock().isHeld)
        service.get().onStartCommand(Intent(SessionService.STOP), 0, 3)
        until { shadowOf(android.os.Looper.getMainLooper()).idle(); shadowOf(service.get()).isStoppedBySelf }
        assertEquals(Stage.DONE, c.session.value!!.stage)
    }
    private fun saved() = runBlocking { graph.repo.dao.settingsNow().find { it.key == SessionControl.KEY }?.value }
}
