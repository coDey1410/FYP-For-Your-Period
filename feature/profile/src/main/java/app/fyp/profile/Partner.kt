// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import app.fyp.core.data.*
import app.fyp.core.engine.CycleSnapshot
import app.fyp.core.engine.Phase
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.util.Base64

enum class ShareItem { DATES, PHASE, CUE }
enum class Cue(val own: String, val seen: String) {
    CRAMPS("a cramp day", "it's a cramp day. warmth, quiet and small kindnesses go a long way"),
    LOW_ENERGY("a low-energy day", "energy is low. a slower plan might be welcome"),
}

@Serializable
data class SharedWindow(
    val expected: @Serializable(DateSerializer::class) LocalDate,
    val earliest: @Serializable(DateSerializer::class) LocalDate,
    val latest: @Serializable(DateSerializer::class) LocalDate,
)

/**
 * Everything a partner can ever receive. Journals, flow, intimacy, fertility signs and pain scores have no field
 * here, so no toggle or mistake can send them. Add nothing without asking what it reveals.
 */
@Serializable
data class SharedSnapshot(
    val format: Int = 1,
    val madeOn: @Serializable(DateSerializer::class) LocalDate,
    val periods: List<SharedWindow>? = null,
    val phase: Phase? = null,
    val cue: Cue? = null,
)

object Partner {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private const val PREFIX = "fyp1."
    const val MAX_BYTES = 256 * 1024

    fun cue(today: DailyLog?): Cue? = when {
        today == null -> null
        (today.pain ?: 0) >= 4 -> Cue.CRAMPS
        "low_energy" in today.symptoms || "fatigue" in today.symptoms -> Cue.LOW_ENERGY
        else -> null
    }

    /** What can be offered at all right now. Phase names include the fertile one, so first-periods mode never shares them. */
    fun available(s: Settings, snap: CycleSnapshot, today: DailyLog?): Set<ShareItem> = buildSet {
        if (snap.forecast != null) add(ShareItem.DATES)
        if (snap.phase != null && s.stage.showsFertility) add(ShareItem.PHASE)
        if (cue(today) != null) add(ShareItem.CUE)
    }

    fun build(chosen: Set<ShareItem>, s: Settings, snap: CycleSnapshot, today: DailyLog?): SharedSnapshot {
        val items = chosen intersect available(s, snap, today)
        return SharedSnapshot(
            madeOn = snap.today,
            periods = if (ShareItem.DATES in items) snap.upcoming.take(3).map { SharedWindow(it.nextPeriod, it.earliest, it.latest) } else null,
            phase = if (ShareItem.PHASE in items) snap.phase else null,
            cue = if (ShareItem.CUE in items) cue(today) else null,
        )
    }

    fun encode(s: SharedSnapshot): String = json.encodeToString(SharedSnapshot.serializer(), s)
    fun seal(s: SharedSnapshot, passphrase: String, params: KdfParams = KdfParams.FILE): ByteArray =
        Vault.seal(Vault.Kind.SNAPSHOT, encode(s).toByteArray(), passphrase, params)
    fun open(blob: ByteArray, passphrase: String): SharedSnapshot {
        val text = Vault.open(Vault.Kind.SNAPSHOT, blob, passphrase).decodeToString()
        val s = try { json.decodeFromString(SharedSnapshot.serializer(), text) } catch (e: IllegalArgumentException) { throw VaultError.NotOurs() }
        if (s.format > 1) throw VaultError.Newer()
        return s
    }

    fun toCode(blob: ByteArray): String = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(blob)
    /** Tolerates the line breaks and leading words that messaging apps add. */
    fun fromCode(text: String): ByteArray {
        val body = text.substringAfter(PREFIX, "").filterNot(Char::isWhitespace).takeWhile { it.isLetterOrDigit() || it == '-' || it == '_' }
        if (body.isEmpty() || body.length > MAX_BYTES) throw VaultError.NotOurs()
        return try { Base64.getUrlDecoder().decode(body) } catch (e: IllegalArgumentException) { throw VaultError.NotOurs() }
    }
}
