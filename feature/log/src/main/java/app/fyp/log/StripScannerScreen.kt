// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.log

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.LocalGraph
import app.fyp.core.LocalNavigator
import app.fyp.core.data.DailyLog
import app.fyp.core.data.ThemeId
import app.fyp.core.design.*
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

enum class StripKind(val label: String) { LH("ovulation test (LH)"), HCG("pregnancy test (hCG)") }
fun DailyLog.withStrip(kind: StripKind, ratio: Float) = if (kind == StripKind.LH) copy(lhRatio = ratio) else copy(hcgRatio = ratio)

private enum class Step { ASK, CAMERA, BY_EYE, CONFIRM }
/** The middle band of a square preview. */
internal val stripGuide = Guide(.08f, .41f, .92f, .59f)

@Composable
fun StripScannerScreen(date: LocalDate?) {
    val graph = LocalGraph.current; val nav = LocalNavigator.current; val context = LocalContext.current
    val settings = graph.repo.settings.collectAsStateWithLifecycle(null).value ?: return Page("read a strip", onBack = nav::back) {}
    if (!settings.stage.showsFertility) return Page("read a strip", onBack = nav::back) { Soft("this isn't part of the first periods stage.") }

    val day = logDay(date, graph.repo.today())
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    fun allowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var step by rememberSaveable { mutableStateOf(if (!hasCamera) Step.BY_EYE else if (allowed()) Step.CAMERA else Step.ASK) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var ratio by rememberSaveable { mutableStateOf<Float?>(null) }
    var why by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) step = Step.CAMERA else { denied = true; step = Step.BY_EYE } }
    // Access can change in the phone's settings while we are in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (hasCamera) { if (allowed()) denied = false else if (step == Step.CAMERA) step = Step.ASK } }

    val save: (StripKind, Float) -> Unit = { kind, r ->
        graph.scope.launch(start = CoroutineStart.UNDISPATCHED) { graph.repo.updateLog(day) { it.withStrip(kind, r) } }
        nav.back()
    }
    Page("read a strip", if (day == graph.repo.today()) null else "for ${day.pretty()}", onBack = { if (step == Step.CONFIRM) { step = if (hasCamera && allowed()) Step.CAMERA else Step.BY_EYE } else nav.back() }) {
        when (step) {
            Step.ASK -> AskCamera({ ask.launch(Manifest.permission.CAMERA) }) { step = Step.BY_EYE }
            Step.CAMERA -> {
                val camera = rememberStripCamera(); val scope = rememberCoroutineScope()
                ScanPane(why, busy, { StripPreview(camera, Modifier.fillMaxSize()) }, onCapture = {
                    busy = true; why = null
                    scope.launch {
                        when (val r = camera.read(stripGuide)) {
                            is StripReading.Lines -> { ratio = r.ratio; step = Step.CONFIRM }
                            is StripReading.Failed -> why = r.why.message
                            null -> why = "the camera didn't give us a picture. try once more"
                        }
                        busy = false
                    }
                }) { ratio = null; step = Step.BY_EYE }
            }
            Step.CONFIRM -> StripResult(ratio, true, save)
            Step.BY_EYE -> {
                if (denied) Notice("camera access is off, so match the lines by eye instead. it works just as well.")
                else if (!hasCamera) Notice("this device has no camera, so match the lines by eye.")
                StripResult(null, false, save)
                if (denied) PillButton("open phone settings", { context.startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }, kind = ButtonKind.QUIET)
                else if (hasCamera) PillButton("use the camera", { if (allowed()) step = Step.CAMERA else ask.launch(Manifest.permission.CAMERA) }, kind = ButtonKind.QUIET)
            }
        }
    }
}

@Composable
internal fun AskCamera(onAllow: () -> Unit, onByEye: () -> Unit) {
    StripDrawing(.6f, Modifier.padding(vertical = 24.dp))
    Heading("let the camera compare the two lines")
    Text("we measure how dark the test line is next to the control line. the picture is read on this phone and never saved.", style = Type.body, color = Fyp.colors.textSoft)
    PillButton("use the camera", onAllow, Modifier.fillMaxWidth())
    PillButton("match by eye instead", onByEye, Modifier.fillMaxWidth(), ButtonKind.QUIET)
}

@Composable
internal fun ScanPane(why: String?, busy: Boolean, preview: @Composable () -> Unit, onCapture: () -> Unit, onByEye: () -> Unit) {
    val c = Fyp.colors
    val frame = remember { fypColors(ThemeId.BOTANICAL, false) }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(CardShape).background(c.input)) {
        preview()
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "camera view with a frame for the strip, control line on the right" }) {
            val g = Rect(stripGuide.left * size.width, stripGuide.top * size.height, stripGuide.right * size.width, stripGuide.bottom * size.height)
            val hole = Path().apply { addRoundRect(RoundRect(g, CornerRadius(14.dp.toPx()))) }
            clipPath(hole, ClipOp.Difference) { drawRect(frame.text.copy(alpha = .5f)) }
            drawPath(hole, frame.canvas, style = Stroke(2.dp.toPx()))
            // Ticks above and below where each line should fall.
            listOf(.32f, .68f).forEach { f ->
                val x = g.left + g.width * f
                listOf(g.top to -1, g.bottom to 1).forEach { (y, s) -> drawLine(frame.canvas, Offset(x, y + s * 4.dp.toPx()), Offset(x, y + s * 14.dp.toPx()), 2.dp.toPx(), StrokeCap.Round) }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val y = maxHeight * stripGuide.bottom + 18.dp; val span = maxWidth * (stripGuide.right - stripGuide.left)
            Text("test", Modifier.offset(maxWidth * stripGuide.left + span * .32f - 14.dp, y), style = Type.small, color = frame.canvas)
            Text("control", Modifier.offset(maxWidth * stripGuide.left + span * .68f - 23.dp, y), style = Type.small, color = frame.canvas)
        }
    }
    if (why != null) Notice(why, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, "couldn't read it")
    else Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Heading("fill the frame with the result window")
        Soft("lay the strip flat in soft, even light. the control line, usually the one nearest the handle, goes on the right.")
    }
    PillButton(if (busy) "reading" else "read the lines", onCapture, Modifier.fillMaxWidth(), enabled = !busy)
    PillButton("match by eye instead", onByEye, Modifier.fillMaxWidth(), ButtonKind.QUIET)
}

private val looks = listOf(0f, .25f, .6f, 1f, 1.5f)

/** Confirm, correct or enter a result. Nothing is stored until the person picks the kind of test and saves. */
@Composable
internal fun StripResult(measured: Float?, scanned: Boolean, onSave: (StripKind, Float) -> Unit) {
    var ratio by rememberSaveable(measured) { mutableStateOf(measured?.coerceIn(0f, 3f)) }
    var kind by rememberSaveable { mutableStateOf<StripKind?>(null) }
    val c = Fyp.colors
    val r = ratio
    if (scanned || r != null) {
        StripDrawing(r ?: 0f, Modifier.padding(top = 8.dp))
        Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Heading(lineLook(r ?: 0f))
            Soft("ratio %.2f. a ratio of 1 means both lines are equally dark.".format(r ?: 0f))
        }
        Slider((r ?: 0f).coerceAtMost(2f), { ratio = (it * 20).roundToInt() / 20f }, Modifier.semantics { contentDescription = "test line darkness" }, valueRange = 0f..2f,
            colors = SliderDefaults.colors(thumbColor = c.phase.ink, activeTrackColor = c.phase.accent, inactiveTrackColor = c.input))
        if (scanned) {
            Soft("doesn't match what you see? slide to adjust.")
            if (r != null && r > .05f) PillButton("i held it the other way round", { ratio = (1 / r).coerceAtMost(3f) }, Modifier.fillMaxWidth(), kind = ButtonKind.QUIET)
        }
    }
    if (!scanned) {
        Label(if (r == null) "which looks most like yours?" else "or start from one of these")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            looks.forEach { v ->
                val on = r == v
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.inner)).background(if (on) c.phase.aura else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { ratio = v }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    StripDrawing(v, Modifier.width(132.dp), 34)
                    Text(lineLook(v), Modifier.padding(start = 14.dp).weight(1f), style = Type.small)
                }
            }
        }
    }
    Label("which test is it?")
    Wrap { StripKind.entries.forEach { k -> Pill(k.label, kind == k, { kind = k }) } }
    if (kind == StripKind.LH) Soft("from 1 upwards, this can move your estimated ovulation day.")
    Notice("this only describes how the lines look. your test's own leaflet says what that means and how long to wait before reading it.")
    PillButton("save this result", { val k = kind; if (k != null && r != null) onSave(k, r) }, Modifier.fillMaxWidth(), enabled = kind != null && r != null)
}

/** A drawn strip: test line on the left, control on the right. */
@Composable
internal fun StripDrawing(ratio: Float, modifier: Modifier = Modifier, height: Int = 64) {
    val p = remember { fypColors(ThemeId.BOTANICAL, false) }; val edge = Fyp.colors.hairline
    Canvas(modifier.fillMaxWidth().height(height.dp).clearAndSetSemantics {}) {
        val r = CornerRadius(size.height * .22f)
        drawRoundRect(p.canvas, cornerRadius = r); drawRoundRect(edge, cornerRadius = r, style = Stroke(1.dp.toPx()))
        val w = size.width * .035f
        // Control is drawn at 60% ink so a darker test line can still be shown.
        fun line(at: Float, strength: Float) = drawRect(p.alertInk.copy(alpha = (.6f * strength).coerceIn(0f, 1f)), Offset(size.width * at - w / 2, 1.dp.toPx()), Size(w, size.height - 2.dp.toPx()))
        line(.32f, ratio); line(.68f, 1f)
    }
}
