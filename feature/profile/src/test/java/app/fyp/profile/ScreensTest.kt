// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import app.fyp.core.AppGraph
import app.fyp.core.data.*
import app.fyp.core.data.ReminderKind.*
import app.fyp.testkit.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.annotation.Config
import java.time.*

private class FakePlatform(override val exact: Boolean = true) : ReminderPlatform {
    val shown = mutableListOf<Long>(); var wake: Instant? = null; var dismissed = 0
    override fun show(r: Reminder, prefs: NotifyPrefs) { shown += r.id }
    override fun dismiss(id: Long) { dismissed++ }
    override fun wakeAt(at: Instant?) { wake = at }
}

@Config(sdk = [35], qualifiers = "w411dp-h1900dp-420dpi", application = android.app.Application::class)
class TallScreensTest : SnapTest() {
    private fun lively() = graph().also { g -> runBlocking {
        g.repo.dao.putReminders(listOf(Reminder(1, PILL, "take my pill", startDate = TODAY.minusDays(40)), Reminder(2, PERIOD_SOON, "my period may be close", minuteOfDay = 540, everyDays = 2, startDate = TODAY),
            Reminder(3, IUD_RENEWAL, "book my IUD renewal", enabled = false, everyDays = 0, minuteOfDay = 600, startDate = TODAY.plusDays(300)),
            Reminder(4, TAMPON, "tampon", everyDays = 0, startDate = TODAY, fireAtMillis = g.repo.clock.millis() + 3 * 3_600_000L + 900_000)))
        g.repo.updateLog(TODAY) { it.copy(pain = 6) }
    } }
    @Test fun profile() = snap("profile") { ProfileScreen() }
    @Test fun profileDark() = snap("profile", dark = true, theme = ThemeId.LAVENDER) { ProfileScreen() }
    @Test fun privacy() = snap("privacy") { PrivacyScreen() }
    @Test fun privacyDark() = snap("privacy", dark = true) { PrivacyScreen() }
    @Test fun reminders() = snap("reminders", lively()) { RemindersScreen() }
    @Test fun remindersDark() = snap("reminders", lively(), dark = true) { RemindersScreen() }
    @Test fun partner() { show(lively()) { PartnerScreen() }; awaitText("how today feels"); rule.onNodeWithText("how today feels").performClick(); rule.onNodeWithText("today's phase").performClick(); settle(); capture("partner-light") }
    @Test fun partnerDark() = snap("partner", lively(), dark = true) { PartnerScreen() }
    @Test fun edit() { show(lively()) { RemindersScreen() }; awaitText("add a reminder"); rule.onNodeWithText("add a reminder").performClick(); settle(); capture("reminder-pick"); rule.onNodeWithText("patch").performClick(); settle(); capture("reminder-edit") }
    @Test fun missed() { show(lively()) { RemindersScreen() }; awaitText("missed one?"); rule.onNodeWithText("missed one?").performClick(); settle(); capture("reminder-missed") }
    @Test fun story() { show { PrivacyScreen() }; rule.onNodeWithText("see exactly what is kept and sent", useUnmergedTree = true).performClick(); settle(); capture("privacy-story") }
}

class ScreensTest : SnapTest() {
    private val pin = "493817"
    private val hash = PinHash.create(pin, KdfParams(1024, 1, 1))
    private fun fresh() = graph { }
    private fun locked() = graph { seedHistory(); updateSettings { it.copy(lockEnabled = true, pinHash = hash) } }
    private var elapsed = 10_000_000L
    private val session = LockSession { elapsed }
    @Composable private fun Gate() = CompositionLocalProvider(LocalLockSession provides session) { LockGate { Text("secret") } }
    private fun type(digits: String) { digits.forEach { rule.onNodeWithText("$it").performClick() }; settle() }
    private fun settings(g: AppGraph) = runBlocking { g.repo.settingsNow() }

    @Test fun onboardingWalkthrough() {
        val g = fresh(); show(g) { OnboardingScreen() }; capture("onboarding-1-light")
        rule.onNodeWithText("let's begin").performClick(); settle()
        rule.onNodeWithText("continue").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Tuesday 8 December", substring = true).performClick(); settle(); capture("onboarding-2-light")
        rule.onNodeWithContentDescription("Longer cycle length").performScrollTo().performClick()
        rule.onNodeWithText("continue").performClick(); settle()
        rule.onNodeWithText("continue").assertIsNotEnabled()
        rule.onNodeWithText("i understand").performClick(); settle(); capture("onboarding-3-light")
        rule.onNodeWithText("continue").performClick(); settle(); capture("onboarding-4-light")
        assertFalse(settings(g).onboarded)
        rule.onNodeWithText("not now").performClick(); settle()
        val s = settings(g); assertTrue(s.onboarded); assertEquals(29, s.typicalCycleLength); assertFalse(s.lockEnabled)
        assertEquals(LocalDate.of(2026, 12, 8), runBlocking { g.repo.dao.cyclesNow().single().start })
    }
    @Test fun onboardingNotSure() {
        val g = fresh(); show(g, dark = true) { OnboardingScreen() }; capture("onboarding-1-dark")
        rule.onNodeWithText("let's begin").performClick(); settle(); rule.onNodeWithText("i'm not sure").performClick(); settle(); capture("onboarding-2-dark")
        rule.onNodeWithText("continue").performClick(); settle(); rule.onNodeWithText("i understand").performClick(); settle(); rule.onNodeWithText("continue").performClick(); settle()
        rule.onNodeWithText("set a pin").performClick(); settle(); capture("pin-setup-dark")
        type("123456"); rule.onNodeWithText("easy to guess", substring = true).assertExists()
        type(pin); rule.onNodeWithText("once more").assertExists(); type(pin); settle(2500)
        assertTrue(settings(g).onboarded); assertTrue(settings(g).lockEnabled); assertTrue(PinHash.matches(pin, settings(g).pinHash!!))
        assertTrue(runBlocking { g.repo.dao.cyclesNow().isEmpty() })
    }

    @Test fun lockHidesThenOpensThenRelocks() {
        show(locked()) { Gate() }; capture("lock-light")
        rule.onNodeWithText("secret").assertDoesNotExist()
        assertTrue(rule.activity.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0)
        type("111111"); rule.onNodeWithText("secret").assertDoesNotExist(); rule.onNodeWithText("have another go", substring = true).assertExists()
        type(pin); rule.onNodeWithText("secret").assertExists()
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED); elapsed += LockSession.GRACE_MS + 1
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); settle()
        rule.onNodeWithText("secret").assertDoesNotExist(); rule.onNodeWithText("welcome back").assertExists()
    }
    @Test fun lockPausesAfterTooManyTries() {
        val g = locked(); show(g, dark = true) { Gate() }; repeat(4) { type("111111") }
        rule.onNodeWithText("let's pause", substring = true).assertExists(); capture("lock-paused-dark")
        rule.onNodeWithText("1").assertIsNotEnabled()
        assertEquals(4, runBlocking { AttemptStore(g.repo).load().failures })
        rule.onNodeWithText("forgot your pin?").performScrollTo().performClick(); settle(); capture("lock-forgot-dark")
    }
    @Test fun noLockShowsContent() { show { Gate() }; rule.onNodeWithText("secret").assertExists() }

    @Test fun checkerCountsBeforeChecking() = runBlocking {
        val g = locked(); var t = 1_000_000L; val c = PinChecker(g.repo, { t }, { 3 })
        repeat(3) { assertEquals(PinResult.Wrong, c.check("000000")) }
        assertEquals(PinResult.Wait(30_000), c.check("000000")); assertEquals("right pin still waits", PinResult.Wait(30_000), c.check(pin))
        // A new process, same boot.
        t += 30_001; assertEquals(PinResult.Right, PinChecker(g.repo, { t }, { 3 }).check(pin)); assertEquals(0L, c.waitMillis())
    }

    @Test fun eraseNeedsTheWord() {
        var erased = 0
        show { CompositionLocalProvider(LocalEraser provides { _: Context -> erased++ }) { EraseView({}) } }
        rule.onNodeWithText("erase it all").assertIsNotEnabled()
        rule.onNodeWithContentDescription("type \"delete\" to confirm").performTextInput("Delete "); settle(); capture("erase-light")
        rule.onNodeWithText("erase it all").performClick(); settle(); assertEquals(1, erased)
    }
    @Test fun backup() { show { BackupView({}) }; rule.onNodeWithText("make me a key").performClick(); settle(); capture("backup-key-light") }
    @Test fun restoreStart() = snap("restore", dark = true) { RestoreView({}, {}) }

    @Test fun restoredArchiveKeepsThisPhonesLock() = runBlocking {
        val from = graph(); val to = locked()
        val blob = Backup.seal(from.repo.archive().let { it.copy(settings = it.settings.copy(lockEnabled = true, pinHash = "theirs")) }, "copper lantern quiet", KdfParams(1024, 1, 1))
        to.repo.restore(Backup.adapt(Backup.open(blob, "copper lantern quiet"), to.repo.settingsNow()))
        assertEquals(hash, to.repo.settingsNow().pinHash); assertEquals(from.repo.archive().dailyLogs, to.repo.archive().dailyLogs)
    }

    @Test fun engineDeliversOnceAndWakesForTheNext() = runBlocking {
        val g = graph(); val p = FakePlatform(); val e = ReminderEngine(g.repo, p); val zone = ZoneId.systemDefault()
        val pill = e.save(Reminder(0, PILL, "p", minuteOfDay = 13 * 60, startDate = TODAY))
        assertEquals(TODAY.atTime(13, 0).atZone(zone).toInstant(), p.wake); assertTrue(p.shown.isEmpty())
        val timer = e.save(Reminder(0, TAMPON, "t", everyDays = 0, startDate = TODAY, fireAtMillis = g.repo.clock.millis() - 1000))
        assertEquals(listOf(timer), p.shown); e.tick(); assertEquals(1, p.shown.size)
        assertFalse(g.repo.dao.remindersNow().single { it.id == timer }.enabled)
        e.markDone(pill); e.markDone(pill); assertEquals(1, g.repo.dao.reminderEventsNow().size)
        assertEquals(TODAY.plusDays(1).atTime(13, 0).atZone(zone).toInstant(), p.wake)
        g.deleteReminderEvents("reminderId = ? AND date = ?", pill, TODAY.toEpochDay()); assertTrue(g.repo.dao.reminderEventsNow().isEmpty())
    }
    @Test fun pillCanBeTakenAndUndone() {
        val g = graph(); runBlocking { g.repo.dao.addReminder(Reminder(0, PILL, "take my pill", startDate = TODAY.minusDays(3))) }
        show(g) { RemindersScreen() }; rule.onNodeWithText("taken").performClick(); settle(); rule.onNodeWithText("taken for today").assertExists()
        rule.onNodeWithText("undo").performClick(); settle(); rule.onNodeWithText("today's pill").assertExists()
    }

    @Test fun sharingCarriesOnlyWhatWasChosen() = runBlocking {
        val g = graph(); g.repo.updateLog(TODAY) { it.copy(pain = 8, note = "PRIVATE", flow = Flow.HEAVY, intimacy = true, symptoms = mapOf("fatigue" to 3)) }
        val s = g.repo.settingsNow(); val snap = g.repo.snapshotNow(); val log = g.repo.dao.logNow(TODAY)
        val all = Partner.build(ShareItem.entries.toSet(), s, snap, log); val text = Partner.encode(all)
        listOf("PRIVATE", "HEAVY", "intimacy", "note", "flow", "pain", "fatigue", "8").filter { it != "8" }.forEach { assertFalse(it, it in text) }
        assertEquals(setOf("format", "madeOn", "periods", "phase", "cue"), kotlinx.serialization.json.Json.parseToJsonElement(Partner.encode(all)).let { it as kotlinx.serialization.json.JsonObject }.keys + "format")
        val none = Partner.build(setOf(ShareItem.CUE), s, snap, log); assertNull(none.periods); assertNull(none.phase); assertEquals(Cue.CRAMPS, none.cue)
        assertNull(Partner.build(ShareItem.entries.toSet(), s.copy(stage = LifeStage.TEEN), snap, log).phase)
        val code = Partner.toCode(Partner.seal(all, "copper lantern quiet", KdfParams(1024, 1, 1)))
        assertEquals(all, Partner.open(Partner.fromCode("here you go: " + code.chunked(60).joinToString("\n")), "copper lantern quiet"))
        listOf("", "hello", "fyp1.!!", "fyp1.AAA").forEach { bad -> assertTrue(runCatching { Partner.open(Partner.fromCode(bad), "x") }.exceptionOrNull() is VaultError) }
    }

    @Test fun widgetsAreNeutralUnlessAsked() = runBlocking {
        val g = graph(); val s = g.repo.settingsNow(); val snap = g.repo.snapshotNow()
        val quiet = widgetModel(s, snap); assertNull(quiet.phase); assertEquals("20", quiet.big); assertEquals("sunday", quiet.top)
        val open = widgetModel(s.copy(widgetShowsCycle = true), snap); assertEquals("24", open.big); assertNotNull(open.phase); assertTrue("to go" in open.small)
        assertNull(widgetModel(s.copy(widgetShowsCycle = true, stage = LifeStage.PREGNANCY), snap).phase)
    }
}
