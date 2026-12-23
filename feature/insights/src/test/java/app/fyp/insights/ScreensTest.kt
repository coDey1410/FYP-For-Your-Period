// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import android.graphics.*
import androidx.compose.ui.test.*
import app.fyp.core.*
import app.fyp.core.data.*
import app.fyp.core.data.Flow
import app.fyp.testkit.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import kotlin.random.Random

/** About [months] of believable, uneven logging: missed days, one odd cycle, an unclosed period, long notes. */
suspend fun FypRepository.seedMessy(today: LocalDate = TODAY, lengths: List<Int> = listOf(29, 27, 33, 28, 47, 26, 30, 28, 31, 27, 29), day: Int = 20) {
    seedHistory(today)
    db().clearAll()
    val r = Random(4)
    var start = today.minusDays(day - 1L + lengths.sum())
    val rows = mutableListOf<CycleRow>(); val logs = mutableListOf<DailyLog>(); val food = mutableListOf<NutritionLog>()
    var shortNight = false
    (lengths + day).forEachIndexed { i, len ->
        val bleed = 4 + r.nextInt(3)
        rows += CycleRow(start, if (i == 3) null else start.plusDays(bleed - 1L), len == 47, if (len == 47) "travel and a stomach bug" else null)
        for (n in 0 until len) {
            val date = start.plusDays(n.toLong())
            if (r.nextInt(12) == 0) { shortNight = false; continue }
            val flow = if (n < bleed) listOf(Flow.MEDIUM, if (i % 4 == 1) Flow.SUPER_HEAVY else Flow.HEAVY, Flow.MEDIUM, Flow.LIGHT)[minOf(n, 3)] else if (n == 14 && i == 6) Flow.SPOTTING else null
            val pain = ((if (n < 5) listOf(7, 6, 4, 3, 1)[n] else if (n > len - 3) 3 else 0) + (if (shortNight) 2 else 0) + r.nextInt(-1, 2) + if (i == 2 && n < 2) 2 else 0).coerceIn(0, 10)
            shortNight = r.nextInt(5) < 2
            val late = n > len - 10
            logs += DailyLog(date, flow = flow, pain = pain, mood = if (late && r.nextInt(5) > 0) listOf(Mood.TENDER, Mood.IRRITABLE, Mood.TENDER)[r.nextInt(3)] else listOf(Mood.CALM, Mood.HAPPY, Mood.ENERGISED, Mood.LOW)[r.nextInt(4)],
                painAreas = if (pain > 3) setOf(PainArea.PELVIS, PainArea.LOWER_BACK) else emptySet(), clots = if (flow == Flow.SUPER_HEAVY) ClotSize.MEDIUM else null, padChanges = if (flow != null) 4 else 0,
                symptoms = buildMap { if (late) put("bloating", 1 + r.nextInt(3)); if (r.nextInt(6) == 0) put("headache", 1); if (late && r.nextBoolean()) put("cravings", 2); if (r.nextInt(5) == 0) put("fatigue", 2); if (r.nextInt(40) == 0) put("painful_sex", 2) },
                bbtCenti = if (r.nextInt(6) == 0) null else 3632 + r.nextInt(14) + if (n >= len - 13) 30 else 0, sleepMinutes = if (shortNight) 340 + r.nextInt(60) else 440 + r.nextInt(80),
                intimacy = if (n == 13) true else null, protectedIntimacy = if (n == 13) i % 2 == 0 else null,
                note = when { i == 4 && n == 3 -> "Long note. " + "Woke at four with a deep ache in my back that came in waves, took ibuprofen, lay on the floor with the heating pad. ".repeat(12); r.nextInt(30) == 0 -> "felt off, went to bed early"; else -> "" })
            food += NutritionLog(date, water = r.nextInt(3, 9), magnesium = r.nextInt(3), caffeine = r.nextInt(4), salt = r.nextInt(3))
        }
        start = start.plusDays(len.toLong())
    }
    dao.putCycles(rows); dao.putLogs(logs); dao.putNutrition(food)
    dao.putReliefs(List(9) { ReliefSession(0, today.minusDays(it * 28L + 3), 1_000L * it, ReliefType.HEAT, 1200, painBefore = 6 + it % 3, painAfter = 3 + it % 2) } +
        List(4) { ReliefSession(0, today.minusDays(it * 30L + 5), 2_000L * it, ReliefType.BREATHING, 300, painBefore = 5, painAfter = 4) })
    dao.putWorkouts(List(6) { WorkoutSession(0, today.minusDays(it * 28L + 4), 3_000L * it, "melt", "Menstrual Melt", 600, 8, painBefore = 7, painAfter = 3 + it % 2) })
    dao.putReminders(listOf(Reminder(1, ReminderKind.PILL, "Evening pill", startDate = today.minusDays(200)), Reminder(2, ReminderKind.MEDICATION, "Iron 65 mg with a glass of orange juice, not together with tea or coffee", startDate = today.minusDays(60), everyDays = 2),
        Reminder(3, ReminderKind.IUD_RENEWAL, "", startDate = today.plusDays(300), everyDays = 0), Reminder(4, ReminderKind.PATCH, "off", enabled = false, startDate = today)))
    dao.putReminderEvents(List(40) { ReminderEvent(0, 1, today.minusDays(it.toLong()), 0) })
}
private class Clear(val repo: FypRepository) { suspend fun clearAll() = repo.restore(repo.archive().copy(cycles = emptyList(), dailyLogs = emptyList(), nutrition = emptyList())) }
private fun FypRepository.db() = Clear(this)

class ScreensTest : SnapTest() {
    private fun messy(s: (Settings) -> Settings = { it }) = graph { seedMessy(); updateSettings(s) }

    @Test @Config(qualifiers = "w411dp-h3600dp-320dpi") fun insightsLight() = snap("insights", messy()) { InsightsScreen() }
    @Test @Config(qualifiers = "w411dp-h3600dp-320dpi") fun insightsDark() = snap("insights", messy(), dark = true) { InsightsScreen() }
    @Test fun insightsFold() = snap("insights-fold", messy()) { InsightsScreen() }
    @Test fun insightsFourCycles() = snap("insights-four-cycles") { InsightsScreen() }
    @Test fun insightsEmpty() = snap("insights-empty", graph { }) { InsightsScreen() }
    @Test @Config(qualifiers = "w411dp-h1500dp-320dpi") fun insightsLittle() = snap("insights-little", graph { startPeriod(TODAY.minusDays(8)); updateLog(TODAY) { it.copy(pain = 2) } }) { InsightsScreen() }
    @Test @Config(qualifiers = "w411dp-h2600dp-320dpi", fontScale = 1.3f) fun insightsTeenLargeText() {
        snap("insights-teen-large", messy { it.copy(stage = LifeStage.TEEN) }) { InsightsScreen() }
        rule.onNodeWithText("temperature").assertDoesNotExist()
    }
    @Test @Config(qualifiers = "w411dp-h3600dp-320dpi") fun overlaySwitches() {
        show(messy()) { InsightsScreen() }
        rule.onNodeWithText("symptom").performClick(); settle(); rule.onNodeWithText("headache").performClick(); settle()
        rule.onAllNodesWithContentDescription("headache by cycle day", substring = true).assertCountEquals(1)
        rule.onNodeWithText("mood").performClick(); settle()
        rule.onAllNodesWithContentDescription("mood by cycle day", substring = true).assertCountEquals(1)
        capture("insights-mood-light")
        rule.onNodeWithText("create a report").performClick(); rule.onNodeWithText("the library").performClick()
        assertEquals(listOf(Dest.Report, Dest.Library()), nav.visited)
    }

    @Test @Config(qualifiers = "w411dp-h2000dp-320dpi") fun reportLight() = snap("report", messy()) { ReportScreen() }
    @Test fun reportDark() = snap("report", messy(), dark = true) { ReportScreen() }
    @Test @Config(qualifiers = "w411dp-h2000dp-320dpi") fun reportTeenHidesFertility() {
        show(messy { it.copy(stage = LifeStage.TEEN) }) { ReportScreen() }
        rule.onNodeWithText("temperature curves").assertDoesNotExist(); rule.onNodeWithText("intimacy").assertDoesNotExist()
        rule.onNodeWithText("your notes").assertIsOff()
    }

    private val library get() = graph { }
    @Test fun libraryLight() = snap("library", library) { LibraryScreen(null) }
    @Test fun libraryDark() = snap("library", library, dark = true) { LibraryScreen(null) }
    @Test fun libraryAsk() {
        show(library) { LibraryScreen(null) }
        rule.onNodeWithContentDescription("ask, or search a word").performTextInput("why is my period late?"); settle()
        capture("library-ask-light")
        rule.onNodeWithText("when your cycle is irregular", useUnmergedTree = true).assertExists()
    }
    @Test fun articleLight() = snap("article", library) { LibraryScreen("cramps") }
    @Test @Config(qualifiers = "w411dp-h2400dp-320dpi") fun articleDark() = snap("article", library, dark = true) { LibraryScreen("tss") }
    @Test fun teenCannotOpenFertilityArticle() {
        show(graph { updateSettings { it.copy(stage = LifeStage.TEEN) } }) { LibraryScreen("bbt") }
        rule.onNodeWithText("not here").assertExists()
    }
    @Test fun bundledArticlesLoad() = assertEquals(24, LibraryAssets.load(context).size)

    // --- report pages, drawn by the same code as the PDF ---

    private fun pages(name: String, o: ReportOptions, seed: suspend FypRepository.() -> Unit): Pair<ReportModel, ReportPages> {
        val repo = graph(seed = seed).repo
        val d = runBlocking { InsightData(repo.snapshotNow(), repo.settingsNow(), repo.dao.logsNow(), repo.dao.nutritionNow(), repo.dao.reliefNow(), repo.dao.workoutsNow(), repo.dao.cyclesNow(), repo.dao.remindersNow(), repo.dao.reminderEventsNow()) }
        val m = ReportBuilder.build(d, o); val p = ReportPages(m)
        val dir = File(System.getProperty("snapshotDir")!!).apply { mkdirs() }
        dir.listFiles { f -> f.name.startsWith("pdf-$name-") }!!.forEach { it.delete() }
        repeat(p.count) { i ->
            val bmp = Bitmap.createBitmap(ReportPages.W * 2, ReportPages.H * 2, Bitmap.Config.ARGB_8888)
            p.draw(i, Canvas(bmp).apply { scale(2f, 2f) })
            // Nothing may touch the side margins or run off the bottom.
            for (y in 0 until bmp.height) for (x in listOf(20, 60, bmp.width - 60, bmp.width - 20)) assertEquals("page ${i + 1} at $x,$y", Color.WHITE, bmp.getPixel(x, y))
            for (x in 0 until bmp.width) assertEquals(Color.WHITE, bmp.getPixel(x, (ReportPages.H - 50) * 2))
            File(dir, "pdf-$name-${i + 1}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return m to p
    }

    @Test fun pdfMessyYear() {
        val (m, p) = pages("messy", ReportOptions(12, Section.entries.toSet(), "Alexandra Featherstonehaugh-Montgomery")) { seedMessy() }
        assertTrue("several pages, was ${p.count}", p.count in 4..12)
        assertTrue(m.blocks.any { it is Block.Text && "Long note" in it.text })
    }
    @Test fun pdfDefaultsLeaveOutNotesAndIntimacy() {
        val (m, _) = pages("default", ReportOptions(6)) { seedMessy(); updateSettings { it.copy(conditions = setOf(ConditionPack.ENDOMETRIOSIS), fahrenheit = true) } }
        val text = m.toString()
        listOf("Long note", "felt off", "stomach bug", "Painful sex", "ntimacy").forEach { assertFalse(it, it in text) }
        assertTrue("Evening pill" in text); assertFalse("Patch" in text)
    }
    @Test fun pdfAlmostNothing() {
        val (_, p) = pages("sparse", ReportOptions(3, Section.entries.toSet())) { startPeriod(TODAY.minusDays(3)) }
        assertTrue(p.count <= 3)
        pages("nothing", ReportOptions(12)) { }
    }
    @Test fun shareCopyIsServedThenPurged() {
        val p = ReportPages(ReportModel("", "a", "b", listOf(Block.Text("hi"))))
        val dir = File(context.cacheDir, "report_share").apply { mkdirs() }
        val f = File(dir, "x.pdf").apply { writeText("x") }
        ReportFiles.purge(context); assertTrue("still being read", f.exists())
        ReportFiles.purge(context, 0); assertFalse(f.exists()); assertEquals(1, p.count)
        // Robolectric has no PdfDocument, so the bytes themselves can only be checked on a device.
        val made = File(dir, "summary.pdf").apply { writeText("x") }
        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.insights.report", made)
        assertTrue(uri.toString().endsWith("/report/summary.pdf"))
        assertEquals(android.content.Intent.ACTION_CHOOSER, ReportFiles.shareIntent(context, made).action)
    }
}
