// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.today

import app.fyp.core.data.CycleRow
import app.fyp.core.data.FypRepository
import app.fyp.core.data.LifeStage
import app.fyp.core.data.NutritionLog
import app.fyp.testkit.*
import org.junit.Test
import org.robolectric.annotation.Config

private const val TALL = "w411dp-h1720dp-420dpi"

class TodaySnapTest : SnapTest() {
    private fun day(n: Int, more: suspend FypRepository.() -> Unit = {}) = graph { seedHistory(TODAY, n); more() }

    @Test fun luteal() = snap("today-luteal") { TodayScreen() }
    @Test fun lutealDark() = snap("today-luteal", dark = true) { TodayScreen() }
    @Test @Config(qualifiers = TALL) fun fullLight() = snap("today-full") { TodayScreen() }
    @Test @Config(qualifiers = TALL) fun fullDark() = snap("today-full", dark = true) { TodayScreen() }
    @Test @Config(qualifiers = TALL) fun menstrual() = snap("today-menstrual", day(2)) { TodayScreen() }
    @Test fun menstrualDark() = snap("today-menstrual", day(2), dark = true) { TodayScreen() }
    @Test fun follicular() = snap("today-follicular", day(9)) { TodayScreen() }
    @Test @Config(qualifiers = TALL) fun ovulatory() = snap("today-ovulatory", day(14)) { TodayScreen() }
    @Test fun ovulatoryDark() = snap("today-ovulatory", day(14), dark = true) { TodayScreen() }
    @Test @Config(qualifiers = TALL) fun late() = snap("today-late", day(33)) { TodayScreen() }
    @Test fun lateDark() = snap("today-late", day(33), dark = true) { TodayScreen() }
    @Test @Config(qualifiers = TALL) fun empty() = snap("today-empty", graph { }) { TodayScreen() }
    @Test fun emptyDark() = snap("today-empty", graph { }, dark = true) { TodayScreen() }
    @Test fun firstCycle() = snap("today-first", graph { dao.putCycles(listOf(CycleRow(TODAY.minusDays(8), TODAY.minusDays(4)))) }) { TodayScreen() }
    @Test @Config(qualifiers = TALL) fun pregnancy() = snap("today-pregnancy", day(24) { updateSettings { it.copy(stage = LifeStage.PREGNANCY, pregnancyLmp = TODAY.minusDays(101)) } }) { TodayScreen() }
    @Test fun pregnancyDark() = snap("today-pregnancy", day(24) { updateSettings { it.copy(stage = LifeStage.PREGNANCY, pregnancyLmp = TODAY.minusDays(101)) } }, dark = true) { TodayScreen() }
    @Test @Config(qualifiers = TALL) fun noBleeding() = snap("today-no-bleeding", day(24) { updateSettings { it.copy(noBleeding = true) }; updateLog(TODAY.minusDays(2)) { l -> app.fyp.core.data.DailyLog(l.date) } }) { TodayScreen() }
    @Test @Config(qualifiers = TALL) fun menopause() = snap("today-menopause", day(74) { updateSettings { it.copy(stage = LifeStage.MENOPAUSE) } }) { TodayScreen() }
    @Test @Config(qualifiers = TALL) fun teen() = snap("today-teen", day(14) { updateSettings { it.copy(stage = LifeStage.TEEN) }; updateNutrition(TODAY) { NutritionLog(it.date) } }) { TodayScreen() }
    @Test @Config(qualifiers = TALL) fun bigText() { org.robolectric.RuntimeEnvironment.setFontScale(1.3f); snap("today-bigtext") { TodayScreen() } }
}
