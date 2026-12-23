// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import app.fyp.core.data.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.time.LocalDate

private val FAST = KdfParams(1024, 1, 1)
private const val PHRASE = "copper lantern quiet river"

class VaultTest {
    private val archive = Archive(
        cycles = listOf(CycleRow(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5))),
        dailyLogs = listOf(DailyLog(LocalDate.of(2026, 12, 1), pain = 6, note = "héllo, \"quoted\"\nline")),
        settings = Settings(onboarded = true, lockEnabled = true, pinHash = "old", biometricUnlock = true, foodLookupEnabled = true, typicalCycleLength = 31),
    )
    private val blob = Backup.seal(archive, PHRASE, FAST)
    private inline fun <reified T : Throwable> fails(block: () -> Unit) { try { block() } catch (e: Throwable) { assertTrue("got $e", e is T); return }; fail("expected ${T::class}") }

    @Test fun roundTrip() = assertEquals(archive, Backup.open(blob, PHRASE))
    @Test fun roundTripWithRealCost() = assertEquals(archive, Backup.open(Backup.seal(archive, PHRASE), PHRASE))
    @Test fun sameInputNeverSealsTheSameWay() = assertFalse(blob.contentEquals(Backup.seal(archive, PHRASE, FAST)))
    @Test fun plaintextIsNotVisible() = assertFalse(String(blob, Charsets.ISO_8859_1).contains("dailyLogs"))
    @Test fun wrongPassphrase() = fails<VaultError.WrongKey> { Backup.open(blob, "$PHRASE!") }

    @Test fun everyAuthenticatedByteMatters() {
        // Salt, nonce, ciphertext and tag. The KDF cost fields are covered below.
        (17 until blob.size step 7).forEach { i -> fails<VaultError.WrongKey> { Backup.open(blob.clone().also { it[i] = (it[i].toInt() xor 1).toByte() }, PHRASE) } }
    }
    @Test fun headerCostIsAuthenticated() = fails<VaultError.WrongKey> { Backup.open(blob.clone().also { ByteBuffer.wrap(it).putInt(9, 2) }, PHRASE) }
    @Test fun truncationAtAnyLength() = (0 until blob.size step 5).forEach { n -> fails<VaultError> { Backup.open(blob.copyOf(n), PHRASE) } }
    @Test fun hostileCostsAreRefusedBeforeAnyWork() = listOf(5 to Int.MAX_VALUE, 5 to -1, 5 to 0, 9 to Int.MAX_VALUE, 9 to 0, 13 to 1000, 13 to 0).forEach { (at, v) ->
        fails<VaultError.NotOurs> { Backup.open(blob.clone().also { ByteBuffer.wrap(it).putInt(at, v) }, PHRASE) }
    }
    @Test fun aSnapshotIsNotABackup() {
        val snap = Vault.seal(Vault.Kind.SNAPSHOT, "{}".toByteArray(), PHRASE, FAST)
        fails<VaultError.NotOurs> { Backup.open(snap, PHRASE) }
        fails<VaultError.WrongKey> { Backup.open(snap.clone().also { "FYPB".toByteArray().copyInto(it) }, PHRASE) }
    }
    @Test fun newerVersionSaysSo() = fails<VaultError.Newer> { Backup.open(blob.clone().also { it[4] = 2 }, PHRASE) }

    @Test fun recoveryKeyForgivesFormatting() {
        val key = Passphrase.recoveryKey()
        assertTrue(key.matches(Regex("([0-9A-Z]{4}-){6}[0-9A-Z]{4}")))
        assertEquals(archive, Backup.open(Backup.seal(archive, key, FAST), key.lowercase().replace("-", " ")))
        assertNotEquals(key, Passphrase.recoveryKey())
    }
    @Test fun composedAndDecomposedLettersMatch() = assertEquals(archive, Backup.open(Backup.seal(archive, "caf\u00e9 lantern", FAST), "cafe\u0301 lantern"))
    @Test fun strength() {
        assertFalse(Passphrase.strength("short").accepted); assertFalse(Passphrase.strength("aaaaaaaaaaaaa").accepted)
        assertFalse(Passphrase.strength("1234567890123").accepted); assertFalse(Passphrase.strength("abcdefghijklm").accepted)
        assertEquals(Passphrase.Strength.FAIR, Passphrase.strength("blue kettle9")); assertEquals(Passphrase.Strength.STRONG, Passphrase.strength(PHRASE))
    }

    @Test fun restoringNeverBringsALockAlong() {
        val fresh = Backup.adapt(archive, Settings()).settings
        assertFalse(fresh.lockEnabled); assertNull(fresh.pinHash); assertFalse(fresh.biometricUnlock); assertFalse(fresh.foodLookupEnabled)
        assertTrue(fresh.onboarded); assertEquals(31, fresh.typicalCycleLength)
        val locked = Backup.adapt(archive, Settings(lockEnabled = true, pinHash = "mine", identity = DiscreetIdentity.LINEN)).settings
        assertEquals("mine", locked.pinHash); assertTrue(locked.lockEnabled); assertEquals(DiscreetIdentity.LINEN, locked.identity)
    }

    @Test fun csvCellsCannotBeFormulas() {
        listOf("=1+1", "+1", "-1", "@SUM(A1)", "\t=1", "  =1", "\r=1", "＝1").forEach { assertTrue(it, Csv.cell(it).trimStart('"').startsWith("'")) }
        assertEquals("plain", Csv.cell("plain")); assertEquals("\"a,\"\"b\"\"\"", Csv.cell("a,\"b\""))
    }
    @Test fun csvHasOneRowPerDay() {
        val csv = Csv.days(archive.copy(dailyLogs = archive.dailyLogs.map { it.copy(note = "=HYPERLINK(\"x\")", bbtCenti = 3605) }, nutrition = listOf(NutritionLog(LocalDate.of(2026, 12, 3), water = 4))))
        val lines = csv.trim().split("\r\n")
        assertEquals(listOf("date", "2026-12-01", "2026-12-03", "2026-12-05"), lines.map { it.substringBefore(',') })
        assertTrue(lines[1].endsWith("\"'=HYPERLINK(\"\"x\"\")\"")); assertTrue("36.05" in lines[1])
        assertTrue(lines.map { l -> l.replace(Regex("\"([^\"]|\"\")*\""), "q").count { it == ',' } }.toSet().size == 1)
    }
}

class LockTest {
    @Test fun pinHash() {
        val h = PinHash.create("493817", FAST)
        assertFalse("493817" in h); assertNotEquals(h, PinHash.create("493817", FAST))
        assertTrue(PinHash.matches("493817", h)); assertFalse(PinHash.matches("493818", h))
        listOf("", "v1", "v1\$9999999\$1\$1\$AAAA\$AAAA", "v2" + h.drop(2)).forEach { assertFalse(PinHash.matches("493817", it)) }
    }
    @Test fun obviousPins() { listOf("000000", "123456", "654321").forEach { assertTrue(PinHash.tooObvious(it)) }; assertFalse(PinHash.tooObvious("493817")) }

    @Test fun waitsGrowAndSurviveARestart() {
        val waits = (0..9).map(Attempts::delayFor)
        assertEquals(waits.sorted(), waits); assertEquals(0L, waits[3]); assertTrue(waits[4] > 0)
        var a = Attempts(); repeat(5) { a = a.failed(100_000, 7) }
        assertEquals(60_000L, a.remaining(100_000, 7)); assertEquals(10_000L, a.remaining(150_000, 7)); assertEquals(0L, a.remaining(200_000, 7))
        // Rebooting restarts the wait rather than skipping it.
        assertEquals(55_000L, a.remaining(5_000, 8))
    }

    @Test fun relocksOnlyAfterTheGrace() {
        var now = 0L; val s = LockSession { now }
        assertFalse(s.unlocked); s.unlock()
        s.onBackground(); now += LockSession.GRACE_MS - 1; s.onForeground(); assertTrue(s.unlocked)
        s.onBackground(); now += LockSession.GRACE_MS; s.onForeground(); assertFalse(s.unlocked)
    }

    private class Fake(val fail: DiscreetIdentity? = null) : AliasStates {
        val on = mutableSetOf(DiscreetIdentity.FYP)
        override fun isEnabled(id: DiscreetIdentity) = id in on
        override fun set(id: DiscreetIdentity, enabled: Boolean) { if (id == fail) error("no"); if (enabled) on += id else on -= id; assertTrue("no launcher entry left", on.isNotEmpty()) }
    }
    @Test fun identitySwitchNeverLeavesNone() {
        val f = Fake(); assertTrue(switchIdentity(f, DiscreetIdentity.AURA)); assertEquals(setOf(DiscreetIdentity.AURA), f.on)
        assertTrue(switchIdentity(f, DiscreetIdentity.AURA)); assertEquals(setOf(DiscreetIdentity.AURA), f.on)
        val broken = Fake(DiscreetIdentity.LINEN); assertFalse(switchIdentity(broken, DiscreetIdentity.LINEN)); assertEquals(setOf(DiscreetIdentity.FYP), broken.on)
    }
}
