// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.care

import app.fyp.core.data.FypRepository
import app.fyp.core.data.SettingRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/**
 * This module's small bits of state, kept as extra rows of the encrypted settings table rather than in plain
 * preferences: a pain level or "used a heat timer" is health data too. "Delete everything" removes them as well.
 */
internal class CareStore(private val repo: FypRepository) {
    fun row(key: String): Flow<String?> = repo.dao.settings().map { rows -> rows.find { it.key == key }?.value?.ifEmpty { null } }.distinctUntilChanged()
    suspend fun now(key: String): String? = repo.dao.settingsNow().find { it.key == key }?.value?.ifEmpty { null }
    suspend fun put(key: String, value: String?) = repo.dao.putSettings(listOf(SettingRow(key, value.orEmpty())))

    val heat: Flow<HeatRun?> = row(HEAT).map(::decode)
    suspend fun heatNow(): HeatRun? = decode(now(HEAT))
    suspend fun putHeat(run: HeatRun?) = put(HEAT, run?.let { Json.encodeToString(HeatRun.serializer(), it) })
    private fun decode(text: String?) = text?.let { runCatching { Json.decodeFromString(HeatRun.serializer(), it) }.getOrNull() }

    companion object {
        const val PROMPT_DISMISSED = "care.prompt_dismissed"
        const val DIET = "care.diet"
        private const val HEAT = "care.heat"
    }
}
