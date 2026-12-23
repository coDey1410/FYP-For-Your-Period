// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core

import androidx.test.core.app.ApplicationProvider
import app.fyp.core.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class RepositoryTest {
    private val today = LocalDate.of(2026, 5, 10)
    private val repo = AppGraph(ApplicationProvider.getApplicationContext(),
        FypDatabase.inMemory(ApplicationProvider.getApplicationContext()), Clock.fixed(today.atTime(12, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)).repo

    @Test fun startAndEndDriveTheSnapshot() = runTest {
        repo.startPeriod(today.minusDays(3))
        assertTrue(repo.snapshot.first().isBleeding)
        repo.endPeriod(today.minusDays(1))
        val s = repo.snapshotNow()
        assertFalse(s.isBleeding); assertEquals(4, s.cycleDay)
    }
    @Test fun concurrentEditsToOneDayBothSurvive() = runTest {
        val a = launch { repo.updateLog(today) { it.copy(pain = 5) } }
        val b = launch { repo.updateLog(today) { it.copy(mood = Mood.CALM) } }
        a.join(); b.join()
        val log = repo.log(today).first()
        assertEquals(5, log.pain); assertEquals(Mood.CALM, log.mood)
    }
    @Test fun archiveRoundTrips() = runTest {
        repo.startPeriod(today.minusDays(40)); repo.setAtypical(today.minusDays(40), true, "travel"); repo.startPeriod(today)
        repo.updateLog(today) { it.copy(flow = Flow.HEAVY, painAreas = setOf(PainArea.PELVIS), symptoms = mapOf("custom:a,\"b" to 2), note = "héllo") }
        repo.updateNutrition(today) { it.copy(water = 3) }
        repo.addRelief(ReliefType.HEAT, 1L, 900, 7, 4)
        repo.updateSettings { it.copy(stage = LifeStage.TTC, theme = ThemeId.MATCHA) }
        val before = repo.archive()
        val parsed = Archive.fromJson(before.toJson())
        assertEquals(before, parsed)
        repo.restore(Archive()); assertTrue(repo.archive().cycles.isEmpty())
        repo.restore(parsed); assertEquals(before, repo.archive())
        assertEquals("travel", repo.archive().cycles.first().atypicalReason)
    }
    @Test fun pregnancyPausesPredictions() = runTest {
        repo.startPeriod(today); repo.updateSettings { it.copy(stage = LifeStage.PREGNANCY) }
        assertNull(repo.snapshotNow().forecast)
    }
}
