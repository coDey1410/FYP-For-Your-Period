// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import app.fyp.core.data.DiscreetIdentity

/** Turns launcher entries on and off. The phone's own answer is the truth, not the setting. */
interface AliasStates {
    fun isEnabled(id: DiscreetIdentity): Boolean
    fun set(id: DiscreetIdentity, enabled: Boolean)
}

class PackageAliases(private val context: Context) : AliasStates {
    private val pm = context.packageManager
    fun component(id: DiscreetIdentity) = ComponentName(context.packageName, "app.fyp.launcher.${id.name}")
    override fun isEnabled(id: DiscreetIdentity) = when (runCatching { pm.getComponentEnabledSetting(component(id)) }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)) {
        PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> id == DiscreetIdentity.FYP
        else -> false
    }
    override fun set(id: DiscreetIdentity, enabled: Boolean) = pm.setComponentEnabledSetting(component(id),
        if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
}

/** The new entry goes on first, and nothing goes off until it is confirmed on: with none enabled the app could not be opened. */
fun switchIdentity(aliases: AliasStates, to: DiscreetIdentity): Boolean {
    if (runCatching { aliases.set(to, true) }.isFailure || !aliases.isEnabled(to)) return false
    DiscreetIdentity.entries.filter { it != to && aliases.isEnabled(it) }.forEach { runCatching { aliases.set(it, false) } }
    return true
}
fun currentIdentity(aliases: AliasStates): DiscreetIdentity = DiscreetIdentity.entries.lastOrNull(aliases::isEnabled) ?: DiscreetIdentity.FYP
