// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core.design

import android.provider.Settings.Global
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.sp
import app.fyp.core.R
import app.fyp.core.data.DarkMode
import app.fyp.core.data.ThemeId
import app.fyp.core.engine.Phase

@Immutable
data class PhaseColors(
    /** Decorative: ring strokes, blobs, dots, icons over 24dp. Too light for small text in light mode. */
    val accent: Color,
    /** Same hue, readable (4.5:1) as text on canvas and cards; also the fill of primary buttons. */
    val ink: Color,
    val aura: Color,
)

@Immutable
data class FypColors(
    val canvas: Color, val card: Color, val input: Color,
    val text: Color, val textSoft: Color, val hairline: Color,
    /** Period days, pain, gentle warnings. Never a harsher red than this. */
    val alert: Color, val alertInk: Color,
    val menstrual: PhaseColors, val follicular: PhaseColors, val ovulatory: PhaseColors, val luteal: PhaseColors,
    /** The current phase's colours, animated on change. */
    val phase: PhaseColors,
    /** Text on top of an [PhaseColors.ink] fill. */
    val onInk: Color,
    val isDark: Boolean,
) {
    fun of(p: Phase?): PhaseColors = when (p) {
        Phase.MENSTRUAL -> menstrual; Phase.FOLLICULAR, null -> follicular
        Phase.OVULATORY -> ovulatory; Phase.LUTEAL -> luteal
    }
}

private fun pc(accent: Long, ink: Long, aura: Long) = PhaseColors(Color(accent), Color(ink), Color(aura))

private fun base(dark: Boolean): FypColors = if (!dark) {
    val f = pc(0xFF7FA38B, 0xFF4A6B55, 0xFFE2EFE6)
    FypColors(
        Color(0xFFFAF7F2), Color(0xD1FFFFFF), Color(0xFFF2ECE4), Color(0xFF2B2523), Color(0xFF746A65), Color(0xFFE8E0D6),
        Color(0xFFC96A63), Color(0xFF9E4740),
        pc(0xFFC87D72, 0xFF96503F, 0xFFF4E1DC), f, pc(0xFFD99B66, 0xFF8A5526, 0xFFF9EBDC), pc(0xFF9B8BB4, 0xFF6A5A87, 0xFFEBE6F4),
        f, Color(0xFFFFFBF6), false,
    )
} else {
    val f = pc(0xFF7FA38B, 0xFF9CC0A8, 0xFF1E2E26)
    FypColors(
        Color(0xFF171419), Color(0xFF221E26), Color(0xFF2C2632), Color(0xFFF4EFEA), Color(0xFFA89EA6), Color(0xFF352E3B),
        Color(0xFFD9827B), Color(0xFFE59A93),
        pc(0xFFC87D72, 0xFFE0A196, 0xFF382224), f, pc(0xFFD99B66, 0xFFE8B486, 0xFF36281C), pc(0xFF9B8BB4, 0xFFBDAFD3, 0xFF282236),
        f, Color(0xFF1B171D), true,
    )
}

fun fypColors(theme: ThemeId, dark: Boolean): FypColors {
    val b = base(dark)
    return when (theme) {
        ThemeId.BOTANICAL -> b
        ThemeId.MATCHA -> if (dark) b.copy(canvas = Color(0xFF131815), card = Color(0xFF1C2420), input = Color(0xFF26302B), hairline = Color(0xFF2F3B35), textSoft = Color(0xFF9DABA3))
            else b.copy(canvas = Color(0xFFF4F7F2), input = Color(0xFFE6EEE5), text = Color(0xFF222B26), textSoft = Color(0xFF5F6E65), hairline = Color(0xFFD9E3D9))
        ThemeId.LAVENDER -> if (dark) b.copy(canvas = Color(0xFF16131D), card = Color(0xFF211C2B), input = Color(0xFF2C2539), hairline = Color(0xFF382F47))
            else b.copy(canvas = Color(0xFFF8F5FB), input = Color(0xFFECE6F3), text = Color(0xFF292433), textSoft = Color(0xFF6C6479), hairline = Color(0xFFE1D9EB))
        ThemeId.MONO -> if (dark) {
            fun g(a: Long, i: Long) = pc(a, i, 0xFF262626)
            b.copy(canvas = Color(0xFF161616), card = Color(0xFF202020), input = Color(0xFF2A2A2A), hairline = Color(0xFF343434), textSoft = Color(0xFFA3A3A3),
                menstrual = g(0xFFC9C4C0, 0xFFDAD6D2), follicular = g(0xFF9A9A98, 0xFFC4C4C2), ovulatory = g(0xFFB4B0AA, 0xFFD0CCC6), luteal = g(0xFF7F7F85, 0xFFB5B5BB))
        } else {
            fun g(a: Long, i: Long) = pc(a, i, 0xFFEDECEA)
            b.copy(canvas = Color(0xFFF8F8F6), input = Color(0xFFEDEDEA), text = Color(0xFF222222), textSoft = Color(0xFF6A6A68), hairline = Color(0xFFE0E0DC),
                menstrual = g(0xFF5C5856, 0xFF3F3C3A), follicular = g(0xFF999995, 0xFF5B5B58), ovulatory = g(0xFF7B7772, 0xFF4B4844), luteal = g(0xFFB0B0B4, 0xFF5E5E64))
        }
    }.let { it.copy(phase = it.follicular) }
}

val LocalFypColors = staticCompositionLocalOf { fypColors(ThemeId.BOTANICAL, false) }
val LocalReduceMotion = staticCompositionLocalOf { false }
val LocalHapticsEnabled = staticCompositionLocalOf { true }

@OptIn(ExperimentalTextApi::class)
private fun fraunces(w: Int) = Font(R.font.fraunces, FontWeight(w), variationSettings = FontVariation.Settings(
    FontVariation.weight(w), FontVariation.Setting("SOFT", 100f), FontVariation.Setting("WONK", 0f), FontVariation.Setting("opsz", 72f)))
@OptIn(ExperimentalTextApi::class)
private fun jakarta(w: Int) = Font(R.font.jakarta, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Serif = FontFamily(fraunces(300), fraunces(400), fraunces(500))
val Sans = FontFamily(jakarta(400), jakarta(500), jakarta(600), jakarta(700))

private const val TNUM = "tnum"
/** The app's type scale. Serif for headings and the big day number, sans for everything else. */
object Type {
    val display = TextStyle(fontFamily = Serif, fontWeight = FontWeight(300), fontSize = 64.sp, lineHeight = 68.sp, letterSpacing = (-1).sp)
    val title = TextStyle(fontFamily = Serif, fontWeight = FontWeight(400), fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.3).sp)
    val heading = TextStyle(fontFamily = Serif, fontWeight = FontWeight(400), fontSize = 21.sp, lineHeight = 27.sp)
    val body = TextStyle(fontFamily = Sans, fontWeight = FontWeight(400), fontSize = 15.sp, lineHeight = 22.sp, fontFeatureSettings = TNUM)
    val bodyStrong = body.copy(fontWeight = FontWeight(600))
    val label = TextStyle(fontFamily = Sans, fontWeight = FontWeight(600), fontSize = 14.sp, lineHeight = 18.sp, fontFeatureSettings = TNUM)
    val small = TextStyle(fontFamily = Sans, fontWeight = FontWeight(500), fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = TNUM)
    /** Countdown digits that must not jitter. */
    val timer = TextStyle(fontFamily = Sans, fontWeight = FontWeight(500), fontSize = 56.sp, lineHeight = 60.sp, letterSpacing = (-1.5).sp, fontFeatureSettings = TNUM)
}

object Fyp {
    val colors: FypColors @Composable @ReadOnlyComposable get() = LocalFypColors.current
}

/** Slow, soft motion. Use [Motion.soft] for nearly everything. */
object Motion {
    val ease = CubicBezierEasing(0.33f, 0f, 0.15f, 1f)
    const val SHORT = 400
    const val LONG = 600
    fun <T> soft(ms: Int = SHORT) = tween<T>(ms, easing = ease)
}

@Composable
fun FypTheme(
    theme: ThemeId = ThemeId.BOTANICAL,
    darkMode: DarkMode = DarkMode.SYSTEM,
    phase: Phase? = null,
    haptics: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = when (darkMode) { DarkMode.SYSTEM -> isSystemInDarkTheme(); DarkMode.LIGHT -> false; DarkMode.DARK -> true }
    val base = remember(theme, dark) { fypColors(theme, dark) }
    val target = base.of(phase)
    val accent by animateColorAsState(target.accent, Motion.soft(Motion.LONG), label = "accent")
    val ink by animateColorAsState(target.ink, Motion.soft(Motion.LONG), label = "ink")
    val aura by animateColorAsState(target.aura, Motion.soft(Motion.LONG), label = "aura")
    val c = base.copy(phase = PhaseColors(accent, ink, aura))
    val m3 = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = c.phase.ink, onPrimary = c.onInk, secondary = c.phase.accent, background = c.canvas, onBackground = c.text,
        surface = c.canvas, onSurface = c.text, surfaceVariant = c.input, onSurfaceVariant = c.textSoft,
        surfaceContainer = c.input, surfaceContainerHigh = c.input, surfaceContainerHighest = c.input, surfaceContainerLow = c.canvas,
        primaryContainer = c.phase.aura, onPrimaryContainer = c.text, secondaryContainer = c.phase.aura, onSecondaryContainer = c.text,
        outline = c.hairline, outlineVariant = c.hairline, error = c.alertInk, onError = c.onInk,
    )
    val context = LocalContext.current
    val inherited = LocalReduceMotion.current
    val reduce = remember(inherited) { inherited || Global.getFloat(context.contentResolver, Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    CompositionLocalProvider(LocalFypColors provides c, LocalReduceMotion provides reduce, LocalHapticsEnabled provides haptics) {
        MaterialTheme(m3, typography = Typography(
            bodyLarge = Type.body, bodyMedium = Type.body, bodySmall = Type.small, labelLarge = Type.label, labelMedium = Type.small,
            titleLarge = Type.heading, titleMedium = Type.bodyStrong, headlineMedium = Type.title,
        )) {
            CompositionLocalProvider(LocalContentColor provides c.text, LocalTextStyle provides Type.body, content = content)
        }
    }
}
