// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import android.os.Build
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sin

object Radius { val card = 26.dp; val inner = 18.dp }
val CardShape = RoundedCornerShape(Radius.card)
/** Leave this much room at the bottom of tab screens so content clears the floating nav bar. */
val NavClearance = 120.dp

/** Two soft phase-tinted blobs drifting behind content. Purely decorative. */
@Composable
fun Aura(modifier: Modifier = Modifier) {
    val c = Fyp.colors
    // Ten small steps a second look the same as full frame rate on a blur this soft, for a fraction of the battery.
    // Read only while drawing, so a step never recomposes the page.
    val drift = remember { mutableFloatStateOf(0f) }
    if (!LocalReduceMotion.current) {
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(owner) {
            owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) { delay(100); drift.floatValue = (drift.floatValue + 6.283f / 240) % 6.283f }
            }
        }
    }
    Box(modifier.fillMaxWidth().height(520.dp).drawBehind {
        val w = size.width
        fun blob(x: Float, y: Float, r: Float, color: Color) = drawRect(Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), Offset(x, y), r))
        blob(w * (.25f + .05f * sin(drift.floatValue)), size.height * .22f, w * .8f, c.phase.aura)
        blob(w * (.85f - .05f * sin(drift.floatValue)), size.height * .42f, w * .62f, c.phase.accent.copy(alpha = if (c.isDark) .13f else .17f))
    })
}

/** Full-bleed canvas with the aura. Every root screen sits in one. Does not consume insets. */
@Composable
fun Screen(modifier: Modifier = Modifier, aura: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize().background(Fyp.colors.canvas)) { if (aura) Aura(); content() }
}

/** Standard scrolling page: insets, 20dp gutters, 16dp between items. [onBack] adds a back button. */
@Composable
fun Page(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, bottomRoom: Dp = 32.dp,
         trailing: @Composable (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    Screen {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).safeDrawingPadding().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) { RoundIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack); Spacer(Modifier.width(12.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(title, style = Type.title, modifier = Modifier.semantics { heading() })
                    if (subtitle != null) Text(subtitle, style = Type.body, color = Fyp.colors.textSoft)
                }
                trailing?.invoke()
            }
            content()
            Spacer(Modifier.height(bottomRoom))
        }
        StatusBarVeil { scroll.value > 0 }
    }
}

/** Fades scrolled content out under the status bar, so it never runs into the clock. Place it last in the screen's Box. */
@Composable
fun BoxScope.StatusBarVeil(scrolled: () -> Boolean) {
    val canvas = Fyp.colors.canvas
    val on by remember { derivedStateOf(scrolled) }
    val alpha by animateFloatAsState(if (on) 1f else 0f, Motion.soft(250), label = "veil")
    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars.add(WindowInsets(top = 16.dp)))
        .drawBehind { drawRect(Brush.verticalGradient(0f to canvas, .6f to canvas.copy(alpha = .94f), 1f to canvas.copy(alpha = 0f)), alpha = alpha) })
}

/** Frosted card. Pass [onClick] to make the whole card a button. */
@Composable
fun SoftCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, tint: Color? = null, padding: Dp = 20.dp, content: @Composable ColumnScope.() -> Unit) {
    val c = Fyp.colors
    Column(
        modifier.fillMaxWidth().clip(CardShape).background(tint ?: c.card).border(1.dp, c.hairline.copy(alpha = .7f), CardShape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(padding),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
    )
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = Type.heading)
@Composable
fun Soft(text: String, modifier: Modifier = Modifier, align: TextAlign? = null) = Text(text, modifier, style = Type.small, color = Fyp.colors.textSoft, textAlign = align)

enum class ButtonKind { PRIMARY, SOFT, QUIET }

@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: ButtonKind = ButtonKind.PRIMARY, icon: ImageVector? = null, enabled: Boolean = true) {
    val c = Fyp.colors
    val (bg, fg) = when (kind) {
        ButtonKind.PRIMARY -> c.phase.ink to c.onInk
        ButtonKind.SOFT -> c.input to c.text
        ButtonKind.QUIET -> Color.Transparent to c.phase.ink
    }
    Row(
        modifier.heightIn(min = 52.dp).clip(CircleShape).background(if (enabled) bg else c.input)
            .clickable(enabled, role = Role.Button, onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        val color = if (enabled) fg else c.textSoft
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp), tint = color); Spacer(Modifier.width(8.dp)) }
        Text(text, style = Type.label, color = color, textAlign = TextAlign.Center)
    }
}

@Composable
fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = true) {
    Box(modifier.size(48.dp).clip(CircleShape).background(if (filled) Fyp.colors.input else Color.Transparent)
        .clickable(role = Role.Button, onClickLabel = label, onClick = onClick), Alignment.Center) {
        Icon(icon, label, Modifier.size(22.dp), tint = Fyp.colors.text)
    }
}

/** Toggle pill for quick logging. Selection is carried by fill, border and semantics, not colour alone. */
@Composable
fun Pill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, accent: Color? = null) {
    val c = Fyp.colors
    val haptic = rememberSoftHaptic()
    val tint = accent ?: c.phase.accent
    val bg by animateColorAsState(if (selected) tint.copy(alpha = if (c.isDark) .34f else .28f) else c.input, Motion.soft(250), label = "pill")
    Row(
        modifier.heightIn(min = 48.dp).clip(CircleShape).background(bg)
            .border(1.5.dp, if (selected) tint else Color.Transparent, CircleShape)
            .selectable(selected, role = Role.Checkbox) { haptic(); onClick() }.padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = c.text); Spacer(Modifier.width(6.dp)) }
        Text(text, style = Type.label, color = c.text)
    }
}

/** Wrapping row of pills where at most one is chosen; tapping the chosen one clears it. */
@Composable
fun <T> PillGroup(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T?) -> Unit, modifier: Modifier = Modifier, accent: Color? = null) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> Pill(label(o), o == selected, { onSelect(if (o == selected) null else o) }, accent = accent) }
    }
}

/** iOS-style segmented switcher used for the Care tab and similar. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = Fyp.colors
    Row(modifier.fillMaxWidth().clip(CircleShape).background(c.input).padding(4.dp).selectableGroup()) {
        options.forEach { o ->
            val on = o == selected
            val bg by animateColorAsState(if (on) c.phase.ink else Color.Transparent, Motion.soft(), label = "seg")
            Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(CircleShape).background(bg).selectable(on, role = Role.Tab) { onSelect(o) }.padding(horizontal = 6.dp), Alignment.Center) {
                Text(label(o), style = Type.label, color = if (on) c.onInk else c.text, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Minus / value / plus counter with 48dp targets. */
@Composable
fun Counter(label: String, value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, max: Int = 99, hint: String? = null) {
    val haptic = rememberSoftHaptic()
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(label, style = Type.bodyStrong); if (hint != null) Soft(hint) }
        RoundIcon(Icons.Rounded.Remove, "Less $label", { if (value > 0) { haptic(); onChange(value - 1) } })
        Text("$value", Modifier.widthIn(min = 40.dp).semantics { contentDescription = "$label: $value" }, style = Type.bodyStrong, textAlign = TextAlign.Center)
        RoundIcon(Icons.Rounded.Add, "More $label", { if (value < max) { haptic(); onChange(value + 1) } })
    }
}

fun painWord(v: Int?): String = when (v) { null -> "not logged"; 0 -> "none"; in 1..3 -> "mild"; in 4..6 -> "moderate"; in 7..8 -> "strong"; else -> "severe" }

/** 0..10 pain slider. [value] null means not logged yet. */
@Composable
fun PainSlider(value: Int?, onChange: (Int) -> Unit, modifier: Modifier = Modifier, label: String = "pain") {
    val c = Fyp.colors
    val haptic = rememberSoftHaptic()
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = Type.bodyStrong)
            Text(if (value == null) "slide to log" else "$value · ${painWord(value)}", style = Type.label, color = if ((value ?: 0) >= 4) c.alertInk else c.textSoft)
        }
        Slider(
            value = (value ?: 0).toFloat(), valueRange = 0f..10f, steps = 9,
            onValueChange = { val n = it.roundToInt(); if (n != value) { haptic(); onChange(n) } },
            modifier = Modifier.semantics { contentDescription = "$label level"; stateDescription = "${value ?: 0} of 10, ${painWord(value)}" },
            colors = SliderDefaults.colors(thumbColor = c.alert, activeTrackColor = c.alert, inactiveTrackColor = c.input, activeTickColor = Color.Transparent, inactiveTickColor = c.textSoft.copy(alpha = .35f)),
        )
    }
}

@Composable
fun SettingToggle(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Fyp.colors
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(title, style = Type.bodyStrong); if (detail != null) Soft(detail) }
        Switch(checked, null, colors = SwitchDefaults.colors(checkedTrackColor = c.phase.ink, checkedThumbColor = c.onInk, uncheckedTrackColor = c.input, uncheckedThumbColor = c.textSoft, uncheckedBorderColor = c.hairline))
    }
}

/** Gentle notice, for example a medical disclaimer. */
@Composable
fun Notice(text: String, modifier: Modifier = Modifier, title: String? = null) {
    val c = Fyp.colors
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inner)).background(c.phase.aura).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (title != null) Text(title, style = Type.bodyStrong)
        Text(text, style = Type.small, color = c.text)
    }
}

/** Slow 0..1..0 breathing value for the orb and similar. Constant when the user asked for less motion. */
@Composable
fun rememberBreath(periodMs: Int = 5200): State<Float> {
    if (LocalReduceMotion.current) return remember { mutableFloatStateOf(.5f) }
    return rememberInfiniteTransition(label = "breath").animateFloat(0f, 1f, infiniteRepeatable(tween(periodMs / 2, easing = Motion.ease), RepeatMode.Reverse), label = "breath")
}

/** A light tick for confirmations. Honours the user's haptics setting. */
@Composable
fun rememberSoftHaptic(): () -> Unit {
    val h = LocalHapticFeedback.current
    val on = LocalHapticsEnabled.current
    return remember(h, on) { { if (on) h.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
}

/** Call first inside a bottom sheet: its own window otherwise paints a white strip behind three-button navigation. */
@Composable
fun SheetWindowFix() {
    val view = LocalView.current
    LaunchedEffect(view) {
        val window = generateSequence(view.parent) { it.parent }.filterIsInstance<DialogWindowProvider>().firstOrNull()?.window
        if (Build.VERSION.SDK_INT >= 29) window?.isNavigationBarContrastEnforced = false
    }
}
