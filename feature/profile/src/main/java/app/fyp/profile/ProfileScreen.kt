// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.Dest
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.*
import app.fyp.core.design.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ProfileScreen() {
    val graph = LocalGraph.current; val nav = LocalNavigator.current
    val settings by graph.repo.settings.collectAsStateWithLifecycle<Settings?>(null)
    val reminders by graph.repo.dao.reminders().let { remember(graph) { it } }.collectAsStateWithLifecycle(emptyList())
    val s = settings ?: return Screen {}
    fun save(change: (Settings) -> Settings) { graph.scope.launch { graph.repo.updateSettings(change) } }

    Page("you", onBack = nav::back) {
        SoftCard(tint = Fyp.colors.phase.aura, onClick = { nav.go(Dest.Stage) }, padding = 24.dp) {
            Soft("right now this app is set for")
            Text(s.stage.label.lowercase(), style = Type.title)
            Text(if (s.noBleeding) "without bleeding logs · change" else "change", style = Type.label, color = Fyp.colors.phase.ink)
        }
        val on = reminders.count { it.enabled }
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            Tile(Icons.Rounded.NotificationsNone, "reminders", if (on == 0) "none yet" else "$on on", Modifier.weight(1f)) { nav.go(Dest.Reminders) }
            Tile(Icons.Rounded.Lock, "privacy", if (s.lockEnabled) "pin lock on" else "lock, backup, export", Modifier.weight(1f)) { nav.go(Dest.Privacy) }
        }
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            Tile(Icons.Rounded.FavoriteBorder, "sharing", "a snapshot for a partner", Modifier.weight(1f)) { nav.go(Dest.Partner) }
            Tile(Icons.AutoMirrored.Rounded.MenuBook, "library", "short reads, offline", Modifier.weight(1f)) { nav.go(Dest.Library()) }
        }

        Section("your usual rhythm", "a starting point. what you log takes over as it builds up") {
            Text("cycle", Modifier.padding(top = 8.dp), style = Type.label); LengthStepper("cycle length", s.typicalCycleLength, CYCLE_LENGTHS) { v -> save { it.copy(typicalCycleLength = v) } }
            Rule()
            Text("period", Modifier.padding(top = 4.dp), style = Type.label); LengthStepper("period length", s.typicalPeriodLength, PERIOD_LENGTHS) { v -> save { it.copy(typicalPeriodLength = v) } }
        }

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Heading("make it yours", Modifier.padding(top = 12.dp))
            ThemePicker(s) { t -> save { it.copy(theme = t) } }
            Segmented(DarkMode.entries, s.darkMode, { when (it) { DarkMode.SYSTEM -> "phone"; DarkMode.LIGHT -> "light"; DarkMode.DARK -> "dark" } }, { m -> save { it.copy(darkMode = m) } })
        }
        IdentityPicker { id -> save { it.copy(identity = id) } }

        SoftCard {
            SettingToggle("temperatures in °F", if (s.fahrenheit) null else "showing °C", s.fahrenheit) { v -> save { it.copy(fahrenheit = v) } }
            SettingToggle("gentle haptics", "a soft tick when you log", s.haptics) { v -> save { it.copy(haptics = v) } }
        }
        Column(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
            Heading("about")
            Soft("For Your Period is a wellness diary. its dates and patterns are estimates from what you log. it is not contraception and can't diagnose anything. if something worries you, it's worth mentioning to your doctor.")
            Soft("the health content here has not been reviewed by a clinician yet.")
        }
    }
}

@Composable
private fun Section(title: String, detail: String, content: @Composable ColumnScope.() -> Unit) = SoftCard { Heading(title); Soft(detail); content() }

@Composable
private fun Tile(icon: ImageVector, title: String, detail: String, modifier: Modifier, onClick: () -> Unit) {
    SoftCard(modifier.fillMaxHeight(), onClick, padding = 18.dp) {
        Icon(icon, null, Modifier.size(24.dp), tint = Fyp.colors.phase.ink)
        Spacer(Modifier.height(6.dp))
        Column { Text(title, style = Type.heading); Soft(detail) }
    }
}

/** Real palettes, not pictures of them: each tile is drawn with the colours it would apply. */
@Composable
private fun ThemePicker(s: Settings, onPick: (ThemeId) -> Unit) {
    val dark = Fyp.colors.isDark
    Column(Modifier.selectableGroup(), Arrangement.spacedBy(12.dp)) {
        ThemeId.entries.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { t ->
                    val p = fypColors(t, dark); val on = t == s.theme; val c = Fyp.colors
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).selectable(on, role = Role.RadioButton) { onPick(t) }) {
                        Box(Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(22.dp)).background(p.canvas)
                            .background(Brush.radialGradient(listOf(p.of(null).aura, p.canvas.copy(alpha = 0f)), androidx.compose.ui.geometry.Offset(90f, 60f), 320f))
                            .border(if (on) 2.5.dp else 1.dp, if (on) c.phase.ink else c.hairline, RoundedCornerShape(22.dp)).padding(14.dp)) {
                            Column(Modifier.clearAndSetSemantics {}, Arrangement.spacedBy(8.dp)) {
                                Text("day 8", style = Type.heading, color = p.text)
                                Row(Modifier.clip(CircleShape).background(p.card).border(1.dp, p.hairline, CircleShape).padding(8.dp), Arrangement.spacedBy(6.dp)) {
                                    listOf(p.menstrual, p.follicular, p.ovulatory, p.luteal).forEach { Box(Modifier.size(16.dp).clip(CircleShape).background(it.accent)) }
                                }
                            }
                            if (on) Box(Modifier.align(Alignment.TopEnd).size(24.dp).clip(CircleShape).background(c.phase.ink), Alignment.Center) { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = c.onInk) }
                        }
                        Text(t.label.lowercase(), Modifier.padding(horizontal = 6.dp, vertical = 8.dp), style = Type.label)
                    }
                }
            }
        }
    }
}

@Composable
private fun IdentityPicker(onChanged: (DiscreetIdentity) -> Unit) {
    val context = LocalContext.current; val graph = LocalGraph.current; val c = Fyp.colors
    val aliases = remember { PackageAliases(context.applicationContext) }
    var current by remember { mutableStateOf(currentIdentity(aliases)) }
    var note by remember { mutableStateOf<String?>(null) }
    SoftCard {
        Heading("name and icon"); Soft("how the app looks on your home screen")
        Row(Modifier.fillMaxWidth().selectableGroup().padding(top = 6.dp), Arrangement.spacedBy(4.dp)) {
            DiscreetIdentity.entries.forEach { id ->
                val on = id == current
                Column(Modifier.weight(1f).clip(RoundedCornerShape(Radius.inner)).selectable(on, role = Role.RadioButton) {
                    if (id != current) {
                        if (switchIdentity(aliases, id)) {
                            current = id; onChanged(id)
                            note = "done. your home screen may take a moment to catch up, and you may need to place the icon again."
                            graph.scope.launch { quietly { refreshWidgets(context.applicationContext) } }
                        } else note = "your phone didn't allow that change. nothing has moved."
                    }
                }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(62.dp).border(2.5.dp, if (on) c.phase.ink else androidx.compose.ui.graphics.Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape), Alignment.Center) { LauncherIcon(aliases, id) }
                    Spacer(Modifier.height(6.dp))
                    Text(id.label, style = Type.small, color = if (on) c.text else c.textSoft, textAlign = TextAlign.Center)
                }
            }
        }
        Status(note)
        Soft("the app may close when you switch: just open it again from its new icon. android settings and notification headers always say \"FYP\".")
    }
}

@Composable
private fun LauncherIcon(aliases: PackageAliases, id: DiscreetIdentity) {
    val context = LocalContext.current
    val icon by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, id) {
        value = withContext(Dispatchers.IO) {
            @Suppress("DEPRECATION")
            runCatching { context.packageManager.run { getActivityInfo(aliases.component(id), android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS).loadIcon(this).toBitmap(156, 156).asImageBitmap() } }.getOrNull()
        }
    }
    icon?.let { Image(it, null, Modifier.fillMaxSize()) }
        ?: Box(Modifier.fillMaxSize().background(Fyp.colors.input), Alignment.Center) { Text(id.label.take(1), style = Type.heading) }
}
