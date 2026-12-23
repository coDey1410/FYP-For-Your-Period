// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import android.content.Context
import android.net.Uri
import app.fyp.core.data.*
import app.fyp.core.design.days
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

object Backup {
    /** Years of daily logging is a few megabytes; anything past this is not a backup of ours. */
    const val MAX_BYTES = 64 * 1024 * 1024

    fun seal(archive: Archive, passphrase: String, params: KdfParams = KdfParams.FILE): ByteArray =
        Vault.seal(Vault.Kind.BACKUP, archive.toJson().toByteArray(), passphrase, params)

    fun open(blob: ByteArray, passphrase: String): Archive {
        val text = Vault.open(Vault.Kind.BACKUP, blob, passphrase).decodeToString()
        val archive = try { Archive.fromJson(text) } catch (e: IllegalArgumentException) { throw VaultError.NotOurs() }
        if (archive.format > Archive().format) throw VaultError.Newer()
        return archive
    }

    /**
     * What may cross from one install to another. The lock, icon, and anything that is really a permission or a
     * consent given on this phone stay as they are here; otherwise an old backup could lock its owner out.
     */
    fun adapt(archive: Archive, here: Settings): Archive = archive.copy(settings = archive.settings.copy(
        onboarded = true, lockEnabled = here.lockEnabled, pinHash = here.pinHash, biometricUnlock = here.biometricUnlock,
        identity = here.identity, healthConnectEnabled = here.healthConnectEnabled, foodLookupEnabled = here.foodLookupEnabled,
        widgetShowsCycle = here.widgetShowsCycle,
    ))

    fun summary(a: Archive): String {
        val dates = a.dailyLogs.map { it.date } + a.cycles.map { it.start }
        if (dates.isEmpty()) return "this backup has no logged days in it"
        val periods = if (a.cycles.size == 1) "1 period" else "${a.cycles.size} periods"
        return "$periods and ${a.dailyLogs.size.days()} of notes, from ${dates.min()} to ${dates.max()}"
    }
}

object Csv {
    /** One row per day. The JSON export is the complete copy; this is the one that opens in a spreadsheet. */
    fun days(a: Archive): String {
        val food = a.nutrition.associateBy { it.date }
        val logs = a.dailyLogs.associateBy { it.date }
        val starts = a.cycles.associateBy { it.start }
        val dates = (food.keys + logs.keys + starts.keys).toSortedSet()
        val header = listOf("date", "period_start", "period_end", "atypical", "flow", "pain_0_10", "pain_areas", "mood", "symptoms", "blood_color", "clots",
            "pads", "tampons", "cups", "discs", "bbt_celsius", "cervical_fluid", "lh_ratio", "hcg_ratio", "ovulation_marked", "intimacy", "protected",
            "sleep_minutes", "weight_kg", "water", "iron", "magnesium", "omega3", "protein", "fiber", "caffeine", "salt", "sugar", "alcohol", "note")
        val ends = a.cycles.mapNotNull { it.end }.toSet()
        val rows = (dates + ends).toSortedSet().map { d ->
            val l = logs[d]; val f = food[d]
            listOf(d, if (d in starts) "yes" else null, if (d in ends) "yes" else null, if (starts[d]?.atypical == true) starts[d]?.atypicalReason ?: "yes" else null,
                l?.flow?.name, l?.pain, l?.painAreas?.joinToString("; ") { it.label }, l?.mood?.label,
                l?.symptoms?.entries?.joinToString("; ") { "${Symptoms.label(it.key)} ${it.value}" }, l?.bloodColor?.name, l?.clots?.name,
                l?.padChanges, l?.tamponChanges, l?.cupChanges, l?.discChanges, l?.bbtCenti?.let { "%d.%02d".format(java.util.Locale.ROOT, it / 100, it % 100) },
                l?.fluid?.name, l?.lhRatio, l?.hcgRatio, l?.manualOvulation?.takeIf { it }?.let { "yes" }, l?.intimacy, l?.protectedIntimacy, l?.sleepMinutes,
                l?.weightGrams?.let { it / 1000.0 }, f?.water, f?.iron, f?.magnesium, f?.omega3, f?.protein, f?.fiber, f?.caffeine, f?.salt, f?.sugar, f?.alcohol, l?.note)
        }
        return (listOf(header) + rows).joinToString("\r\n", postfix = "\r\n") { it.joinToString(",") { v -> cell(v?.toString().orEmpty()) } }
    }

    /** Spreadsheets run cells that begin like a formula, and notes are free text. A leading apostrophe makes them plain text. */
    fun cell(value: String): String {
        val first = value.trimStart(' ', '\u00A0', '\uFEFF').firstOrNull()
        val safe = if (first != null && first in "=+-@\t\r\n|%＝＋－＠") "'$value" else value
        return if (safe.any { it in ",;\"\r\n\t'" }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}

internal fun InputStream.readCapped(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val chunk = ByteArray(64 * 1024)
    while (true) {
        val n = read(chunk)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > limit) throw VaultError.NotOurs()
        out.write(chunk, 0, n)
    }
}

internal fun Context.readUri(uri: Uri, limit: Int): ByteArray =
    (contentResolver.openInputStream(uri) ?: throw IOException("could not open that file")).use { it.readCapped(limit) }

internal fun Context.writeUri(uri: Uri, bytes: ByteArray) =
    (contentResolver.openOutputStream(uri, "wt") ?: throw IOException("could not write that file")).use { it.write(bytes) }

/** Calm words for anything that can go wrong with a file or a key. */
internal fun Throwable.friendly(): String = when (this) {
    is VaultError -> message!!
    is OutOfMemoryError -> "this phone ran low on memory. close a few apps and try again"
    else -> "that didn't work. nothing here was changed. try another place or file"
}
