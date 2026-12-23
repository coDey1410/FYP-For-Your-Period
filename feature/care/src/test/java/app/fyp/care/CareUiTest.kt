// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.*
import app.fyp.core.*
import app.fyp.core.data.*
import app.fyp.core.design.*
import app.fyp.core.engine.Phase
import app.fyp.testkit.*
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.shadows.ShadowSystemClock
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Duration

private const val TALL = "w411dp-h2100dp-420dpi"
private const val MID = "w411dp-h1250dp-420dpi"

class CareUiTest : SnapTest() {
    private fun seeded(day: Int = 2, change: suspend FypRepository.() -> Unit = {}): AppGraph = graph { seedHistory(TODAY, day); change() }
    private suspend fun FypRepository.history() {
        fun s(t: ReliefType, b: Int, a: Int, ago: Long) = ReliefSession(0, TODAY.minusDays(ago), ago, t, 600, 2, Phase.MENSTRUAL, b, a)
        dao.putReliefs(listOf(s(ReliefType.HEAT, 7, 4, 28), s(ReliefType.HEAT, 6, 4, 27), s(ReliefType.HEAT, 6, 3, 1), s(ReliefType.BREATHING, 5, 4, 29), s(ReliefType.BREATHING, 6, 5, 2)))
    }
    private suspend fun FypRepository.stage(s: LifeStage) = updateSettings { it.copy(stage = s) }
    @Composable private fun Tab(body: @Composable () -> Unit) = Page("care", bottomRoom = 32.dpx) { body() }
    private val Int.dpx get() = androidx.compose.ui.unit.Dp(this.toFloat())
    private fun tap(text: String) { rule.onNodeWithText(text).let { runCatching { it.performScrollTo() }; it.performClick() }; settle() }

    // Snapshots
    @Test @Config(qualifiers = MID) fun relief() = snap("relief", seeded { history() }) { Tab { ReliefPrompt(); ReliefTab() } }
    @Test @Config(qualifiers = TALL) fun reliefDark() = snap("relief", seeded { history() }, dark = true) { Tab { ReliefPrompt(); ReliefTab() } }
    @Test @Config(qualifiers = TALL) fun reliefEmpty() = snap("relief-pregnant", seeded { stage(LifeStage.PREGNANCY) }) { Tab { ReliefPrompt(); ReliefTab() } }
    @Test @Config(qualifiers = "w411dp-h2100dp-420dpi", fontScale = 1.3f) fun reliefBig() = snap("relief-bigfont", seeded { history() }) { Tab { ReliefPrompt(); ReliefTab() } }
    @Test @Config(qualifiers = TALL) fun eat() = snap("eat", seeded(24)) { Tab { EatTab() } }
    @Test @Config(qualifiers = TALL) fun eatDark() = snap("eat", seeded(2), dark = true) { Tab { EatTab() } }
    @Test @Config(qualifiers = "w411dp-h2400dp-420dpi", fontScale = 1.3f) fun eatBig() = snap("eat-bigfont", seeded(8)) { Tab { EatTab() } }
    @Test @Config(qualifiers = TALL) fun eatPregnant() {
        snap("eat-pregnant", seeded { stage(LifeStage.PREGNANCY) }) { Tab { EatTab() } }
        rule.onNodeWithText("alcohol").assertDoesNotExist(); rule.onNodeWithText("phase", substring = true).assertDoesNotExist(); rule.onNodeWithText("put the kettle on").assertDoesNotExist()
    }
    @Test fun breathingReady() = snap("breathing-ready", seeded()) { BreathingScreen() }
    @Test @Config(qualifiers = MID) fun heatDark() = snap("heat", seeded { updateLog(TODAY) { it.copy(pain = null) } }, dark = true) { HeatTimerScreen() }
    @Test @Config(qualifiers = MID) fun guideDark() = snap("guide", seeded(), dark = true) { ReliefGuideScreen(Guides.SAVASANA) }
    @Test fun breathingFull() = snap("breathing-in", seeded(), dark = true) { Screen { BreathingRun(breathAt(3_800), 160, false, {}, {}) } }
    @Test fun breathingEmpty() = snap("breathing-out", seeded()) { androidx.compose.runtime.CompositionLocalProvider(LocalReduceMotion provides false) { Screen(aura = false) { BreathingRun(breathAt(13_200), 160, false, {}, {}) } } }
    @Test @Config(qualifiers = MID) fun heat() = snap("heat", seeded()) { HeatTimerScreen() }
    @Test @Config(qualifiers = MID) fun guideArt() = snap("art", seeded(), dark = true) { Page("art") { Guides.all.forEach { GuideArt(it.id, 1, androidx.compose.ui.Modifier.fillMaxWidth()) } } }
    @Test @Config(qualifiers = MID) fun guide() = snap("guide", seeded()) { ReliefGuideScreen(Guides.LEGS) }
    @Test fun unknownGuide() { show(seeded()) { ReliefGuideScreen("nope") }; tap("see the toolkit"); assertEquals(Dest.Care(CareTab.RELIEF), nav.visited.last()) }
    @Test @Config(qualifiers = MID) fun mealsDark() = snap("meals", seeded { updateSettings { it.copy(foodLookupEnabled = true) }; meals() }, dark = true) { MealLogScreen() }
    @Test @Config(qualifiers = MID) fun mealsLight() = snap("meals", seeded { meals() }) { MealLogScreen() }
    private suspend fun FypRepository.meals() = dao.putMeals(listOf(
        Meal(0, TODAY, 3, "dal and rice with lemon", tags = setOf("iron", "home-cooked")), Meal(0, TODAY, 2, "chai and a biscuit", tags = setOf("caffeine", "sweet")), Meal(0, TODAY.minusDays(1), 1, "leftover pizza")))

    // Behaviour
    @Test fun promptUsesHistoryAndCanBeDismissed() {
        val g = seeded { history() }
        show(g) { ReliefPrompt() }
        rule.onNodeWithText("Heat has eased things by about 2.7 points for you before.").assertExists()
        rule.onNodeWithText("start a heat timer").performClick(); assertEquals(Dest.HeatTimer, nav.visited.single())
        rule.onNodeWithContentDescription("Hide for today").performClick(); settle(); rule.waitForIdle()
        rule.onNodeWithText("Need relief right now?").assertDoesNotExist()
        assertEquals(TODAY.toString(), runBlocking { CareStore(g.repo).now(CareStore.PROMPT_DISMISSED) })
    }
    @Test fun promptHiddenBelowFour() { show(seeded(4)) { ReliefPrompt() }; rule.onNodeWithText("Need relief right now?").assertDoesNotExist() }

    private fun pass(seconds: Int) { repeat(seconds) { ShadowSystemClock.advanceBy(Duration.ofSeconds(1)); rule.mainClock.advanceTimeBy(200) }; settle() }

    @Test fun guideEndedEarlyRecordsRealDurationAndCheckIn() {
        val g = seeded(); show(g) { ReliefGuideScreen(Guides.MASSAGE) }
        tap("start · 87 seconds"); pass(40); capture("guide-running-light"); tap("end here"); settle()
        val s = runBlocking { g.repo.dao.reliefNow() }.single()
        assertEquals(ReliefType.MASSAGE, s.type); assertTrue("${s.durationSeconds}", s.durationSeconds in 36..44); assertEquals(7, s.painBefore)
        tap("3"); capture("guide-done-light")
        rule.onNodeWithText("from 7 down to 3").assertExists()
        assertEquals(3, runBlocking { g.repo.dao.reliefNow() }.single().painAfter)
    }
    @Test fun shortBreathingIsNotRecorded() {
        val g = seeded(); show(g) { BreathingScreen() }
        tap("begin"); assertTrue(rule.activity.window.decorView.keepsScreenOn()); pass(10); tap("end here")
        assertTrue(runBlocking { g.repo.dao.reliefNow() }.isEmpty()); rule.onNodeWithText("begin").assertExists()
    }
    private fun android.view.View.keepsScreenOn(): Boolean = keepScreenOn || (this as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).any { g.getChildAt(it).keepsScreenOn() } } == true

    @Test fun heatRunsStopsAndRecords() {
        val app = context as Application; shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val g = seeded(); show(g) { HeatTimerScreen() }
        rule.onNodeWithText("15 min").performClick(); tap("start")
        val started = shadowOf(app).nextStartedService; assertEquals(HeatTimerService::class.java.name, started.component!!.className)
        assertEquals(1, shadowOf(app.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms.size)
        rule.onNodeWithText("15:00").assertExists(); pass(90); capture("heat-running-light"); tap("stop")
        val s = runBlocking { g.repo.dao.reliefNow() }.single(); assertEquals(ReliefType.HEAT, s.type); assertTrue(s.durationSeconds in 88..95); assertEquals(7, s.painBefore)
        assertTrue(shadowOf(app.getSystemService(android.app.AlarmManager::class.java)).scheduledAlarms.isEmpty())
        tap("4"); assertEquals(4, runBlocking { g.repo.dao.reliefNow() }.single().painAfter); assertNull(runBlocking { CareStore(g.repo).heatNow() })
    }
    @Test fun heatThatEndedWhileAwayIsRecordedOnce() {
        val g = seeded(); val now = SystemClock.elapsedRealtime()
        runBlocking { CareStore(g.repo).putHeat(HeatRun(now, now + 60_000, g.repo.clock.millis(), HeatTimer.boot(context), 6)) }
        ShadowSystemClock.advanceBy(Duration.ofMinutes(5))
        show(g) { HeatTimerScreen() }; awaitText("How's the pain now?")
        rule.onNodeWithText("How's the pain now?").assertExists()
        assertFalse(runBlocking { HeatTimer.finish(context, g.repo) })
        assertEquals(60, runBlocking { g.repo.dao.reliefNow() }.single().durationSeconds)
    }
    @Test fun serviceHoldsForegroundAndWakeLockThenNotifies() {
        val app = context as Application; shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val end = SystemClock.elapsedRealtime() + 15 * 60_000
        val c = Robolectric.buildService(HeatTimerService::class.java, Intent().putExtra(HeatTimer.EXTRA_END, end)).create().startCommand(0, 1)
        val n = shadowOf(c.get()).lastForegroundNotification; assertEquals("timer running", n.extras.getString("android.title"))
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
        val done = { shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(HeatTimer.ID_DONE) }
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMinutes(14)); assertNull(done())
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMinutes(1)); assertEquals("your timer is done", done()!!.extras.getString("android.title"))
        c.destroy(); assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }

    /** Seen on a real phone: locking it with this screen open cancelled the alert a moment after it was posted. */
    @Test fun aScreenNobodyIsLookingAtDoesNotSilenceTheAlert() {
        val app = context as Application; shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val done = { shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(HeatTimer.ID_DONE) }
        val g = seeded(); show(g) { HeatTimerScreen() }
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        val now = SystemClock.elapsedRealtime()
        runBlocking { CareStore(g.repo).putHeat(HeatRun(now - 60_000, now, g.repo.clock.millis(), HeatTimer.boot(context), 6)); HeatTimer.finish(context, g.repo) }
        HeatTimer.notifyDone(context); settle(); rule.mainClock.advanceTimeBy(10_000); settle()
        assertNotNull(done())
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED); settle(); rule.mainClock.advanceTimeBy(5_000); settle()
        assertNull(done())
    }

    @Test @Config(qualifiers = TALL) fun countersSave() {
        val g = seeded(24); show(g) { Tab { EatTab() } }
        val before = runBlocking { g.repo.dao.nutritionNow(TODAY)!! }
        rule.onNodeWithContentDescription("Add a glass").performClick(); settle(); rule.onNodeWithText("omega-3").performClick(); settle()
        val after = runBlocking { g.repo.dao.nutritionNow(TODAY)!! }
        assertEquals(before.copy(water = before.water + 1, omega3 = before.omega3 + 1), after)
        rule.onNodeWithContentDescription("Less omega-3").performClick(); settle(); assertEquals(before.omega3, runBlocking { g.repo.dao.nutritionNow(TODAY)!! }.omega3)
        rule.onNodeWithText("vegan").performClick(); settle(); assertEquals("VEGAN", runBlocking { CareStore(g.repo).now(CareStore.DIET) })
    }
    @Test @Config(qualifiers = MID) fun mealSaveDeleteUndo() {
        val g = seeded(); show(g) { MealLogScreen() }
        rule.onNodeWithContentDescription("meal name").performTextInput("poha"); rule.onNodeWithText("iron").performClick(); tap("save")
        val m = runBlocking { g.repo.dao.mealsNow() }.single(); assertEquals("poha", m.name); assertEquals(setOf("iron"), m.tags)
        rule.onNodeWithContentDescription("Delete poha").performScrollTo().performClick(); settle(); capture("meals-undo-light")
        assertTrue(runBlocking { g.repo.dao.mealsNow() }.isEmpty())
        rule.onNodeWithText("undo").performClick(); settle(); assertEquals(m, runBlocking { g.repo.dao.mealsNow() }.single())
    }

    @Test fun lookupIsOffUntilEnabledAndSendsOnlyTheBarcode() = runBlocking {
        val g = seeded(); val seen = mutableListOf<Request>(); var answer: (Interceptor.Chain) -> Response = { reply(it, 200, """{"product":{"product_name":"Oats"},"status":1}""") }
        val lookup = FoodLookup(g.repo, OkHttpClient.Builder().addInterceptor { seen += it.request(); answer(it) }.build())
        assertEquals(Lookup.Disabled, lookup.find("3017620422003")); assertTrue(seen.isEmpty())
        g.repo.updateSettings { it.copy(foodLookupEnabled = true) }
        assertEquals(Lookup.BadBarcode, lookup.find("3017620422004")); assertTrue(seen.isEmpty())
        assertEquals(Lookup.Found("3017620422003", "Oats", emptySet()), lookup.find("3017620422003"))
        assertTrue(seen.single().url.toString().startsWith("https://world.openfoodfacts.org/api/v2/product/3017620422003.json?fields=")); assertEquals("FYP-Android/0.1", seen.single().header("User-Agent"))
        answer = { reply(it, 404, "{}") }; assertEquals(Lookup.NotFound, lookup.find("3017620422003"))
        answer = { reply(it, 503, "busy") }; assertEquals(Lookup.Unavailable, lookup.find("3017620422003"))
        answer = { reply(it, 200, "x".repeat(600_000)) }; assertEquals(Lookup.Unavailable, lookup.find("3017620422003"))
        answer = { throw IOException("no route") }; assertEquals(Lookup.Offline, lookup.find("3017620422003"))
        answer = { throw SocketTimeoutException() }; assertEquals(Lookup.Timeout, lookup.find("3017620422003"))
    }
    private fun reply(c: Interceptor.Chain, code: Int, body: String) = Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody("application/json".toMediaType())).build()
}
