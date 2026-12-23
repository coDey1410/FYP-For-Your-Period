// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.fyp.core.data.FypRepository
import app.fyp.core.data.SettingRow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.util.Base64
import kotlin.math.max

/*
 * What the lock is and is not: the PIN decides whether this app draws its screens. It does not encrypt anything.
 * Data at rest is protected by SQLCipher, whose random key is wrapped by the Android Keystore (core DatabaseKey).
 * Someone who can already read this app's memory or run code as it is not stopped by a six-digit PIN.
 */

/** "v1$memoryKib$passes$lanes$salt$hash". Parameters travel with the hash so they can be raised later. */
object PinHash {
    const val LENGTH = 6

    fun create(pin: String, p: KdfParams = KdfParams.PIN): String {
        require(pin.length == LENGTH && pin.all { it in '0'..'9' })
        val salt = ByteArray(16).also(random::nextBytes)
        val b64 = Base64.getEncoder()
        return listOf("v1", p.memoryKib, p.passes, p.lanes, b64.encodeToString(salt), b64.encodeToString(argon2(pin.toByteArray(), salt, p))).joinToString("$")
    }

    fun matches(pin: String, stored: String): Boolean {
        val f = stored.split("$")
        if (f.size != 6 || f[0] != "v1") return false
        return try {
            val expected = Base64.getDecoder().decode(f[5])
            MessageDigest.isEqual(expected, argon2(pin.toByteArray(), Base64.getDecoder().decode(f[4]), KdfParams(f[1].toInt(), f[2].toInt(), f[3].toInt()), expected.size))
        } catch (e: IllegalArgumentException) { false }
    }

    /** Refused at setup: the handful of PINs everyone tries first. */
    fun tooObvious(pin: String): Boolean = pin.toSet().size == 1 || pin.zipWithNext().all { (a, b) -> b - a == 1 } || pin.zipWithNext().all { (a, b) -> a - b == 1 }
}

/** Failed tries, timed by the clock that counts since boot, so changing the date does not shorten a wait. */
@Serializable
data class Attempts(val failures: Int = 0, val atElapsed: Long = 0, val boot: Int = 0) {
    fun failed(elapsed: Long, bootCount: Int) = Attempts(failures + 1, elapsed, bootCount)

    /** Milliseconds until another try is allowed. After a restart the full wait is served again from boot. */
    fun remaining(elapsed: Long, bootCount: Int): Long {
        val since = if (bootCount == boot && elapsed >= atElapsed) elapsed - atElapsed else elapsed
        return max(0, delayFor(failures) - since)
    }

    companion object {
        fun delayFor(failures: Int): Long = 1000L * when (failures) { in 0..3 -> 0; 4 -> 30; 5 -> 60; 6 -> 5 * 60; 7 -> 15 * 60; else -> 60 * 60 }
    }
}

class AttemptStore(private val repo: FypRepository) {
    suspend fun load(): Attempts = repo.dao.settingsNow().find { it.key == KEY }?.let { runCatching { Json.decodeFromString<Attempts>(it.value) }.getOrNull() } ?: Attempts()
    suspend fun save(a: Attempts) = repo.dao.putSettings(listOf(SettingRow(KEY, Json.encodeToString(Attempts.serializer(), a))))
    private companion object { const val KEY = "profile.lock_attempts" }
}

sealed interface PinResult { data object Right : PinResult; data object Wrong : PinResult; data class Wait(val millis: Long) : PinResult }

/** Checks PINs for the lock screen and before changing the lock. One instance per screen. */
class PinChecker(private val repo: FypRepository, private val elapsed: () -> Long, private val bootCount: () -> Int) {
    private val store = AttemptStore(repo)
    suspend fun waitMillis(): Long = store.load().remaining(elapsed(), bootCount())

    suspend fun check(pin: String): PinResult {
        val before = store.load()
        before.remaining(elapsed(), bootCount()).let { if (it > 0) return PinResult.Wait(it) }
        // Counted before it is checked: killing the app mid-check must not buy a free guess.
        val counted = before.failed(elapsed(), bootCount())
        store.save(counted)
        if (PinHash.matches(pin, repo.settingsNow().pinHash ?: return PinResult.Wrong)) { forgive(); return PinResult.Right }
        val wait = counted.remaining(elapsed(), bootCount())
        return if (wait > 0) PinResult.Wait(wait) else PinResult.Wrong
    }
    suspend fun forgive() = store.save(Attempts())
}

/** Lives as long as the process, so a new process always starts locked and a rotation does not. */
class LockSession(private val elapsed: () -> Long) {
    var unlocked by mutableStateOf(false); private set
    private var leftAt: Long? = null

    fun unlock() { unlocked = true; leftAt = null }
    fun lock() { unlocked = false }
    fun onBackground() { leftAt = elapsed() }
    fun onForeground() { leftAt?.let { if (elapsed() - it >= GRACE_MS) lock() }; leftAt = null }

    companion object {
        /** Long enough to copy a code from another app, short enough to matter if the phone is put down. */
        const val GRACE_MS = 30_000L
        val shared = LockSession { android.os.SystemClock.elapsedRealtime() }
    }
}
