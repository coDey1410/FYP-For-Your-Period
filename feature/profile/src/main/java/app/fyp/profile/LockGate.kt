// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.profile

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings.Global
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import app.fyp.core.LocalGraph
import app.fyp.core.data.Settings
import app.fyp.core.design.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce

/** Replaced in tests. */
internal val LocalLockSession = staticCompositionLocalOf { LockSession.shared }

internal fun Context.activity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

/**
 * Shows [content] only while unlocked. Wraps the entire app, sheets included: while locked it is not composed at all,
 * so nothing behind the lock can be focused, read out or reached by a deep link.
 *
 * To be candid about its strength: the PIN is a gate in the interface, for someone who picks up an unlocked phone.
 * It is not what encrypts the data. At rest that is SQLCipher, with a random key wrapped by the Android Keystore.
 */
@Composable
fun LockGate(content: @Composable () -> Unit) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val session = LocalLockSession.current
    // Null until read: until then neither the app nor the lock is drawn, so nothing can flash past.
    val settings by graph.repo.settings.collectAsStateWithLifecycle<Settings?>(null)
    val s = settings
    val activity = remember(context) { context.activity() }

    DisposableEffect(owner, session) {
        val watch = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> session.onForeground()
                Lifecycle.Event.ON_STOP -> { session.onBackground(); graph.scope.launch { Upkeep.run(context.applicationContext, graph) } }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(watch)
        onDispose { owner.lifecycle.removeObserver(watch) }
    }
    val secure = s == null || s.lockEnabled
    LaunchedEffect(activity, secure) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        activity?.window?.run { if (secure) addFlags(flag) else clearFlags(flag) }
    }
    LaunchedEffect(activity, s?.identity) { if (activity != null && s != null) nameTask(activity) }
    LaunchedEffect(graph, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            @OptIn(FlowPreview::class)
            combine(graph.repo.snapshot, graph.repo.settings, graph.repo.dao.reminders()) { _, _, _ -> }.debounce(800)
                .collect { withContext(Dispatchers.Default) { Upkeep.run(context.applicationContext, graph) } }
        }
    }

    val saved = rememberSaveableStateHolder()
    when {
        s == null -> Screen {}
        s.lockEnabled && s.pinHash != null && !session.unlocked -> LockScreen(s.biometricUnlock, session::unlock)
        // Keeps the place you were in across a lock, without keeping the screens themselves.
        else -> saved.SaveableStateProvider("app") { content() }
    }
}

/** The recent-apps card should carry the chosen name too. */
private fun nameTask(activity: Activity) = runCatching {
    val aliases = PackageAliases(activity); val id = currentIdentity(aliases)
    @Suppress("DEPRECATION")
    val info = activity.packageManager.getActivityInfo(aliases.component(id), PackageManager.MATCH_DISABLED_COMPONENTS)
    @Suppress("DEPRECATION")
    activity.setTaskDescription(if (Build.VERSION.SDK_INT >= 33) ActivityManager.TaskDescription.Builder().setLabel(id.label).setIcon(info.iconResource).build() else ActivityManager.TaskDescription(id.label))
}

internal fun Context.pinChecker(repo: app.fyp.core.data.FypRepository) =
    PinChecker(repo, { SystemClock.elapsedRealtime() }) { Global.getInt(contentResolver, Global.BOOT_COUNT, 0) }

internal object Biometrics {
    /** Strong only. Null host (not a FragmentActivity) simply means no biometrics. */
    fun available(context: Context) = context.activity() is FragmentActivity && BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

    fun ask(context: Context, onSuccess: () -> Unit) {
        val host = context.activity() as? FragmentActivity ?: return
        BiometricPrompt(host, ContextCompat.getMainExecutor(context), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("unlock").setNegativeButtonText("use pin").setAllowedAuthenticators(BIOMETRIC_STRONG).build())
    }
}

@Composable
internal fun LockScreen(biometric: Boolean, onUnlock: () -> Unit) {
    var erasing by rememberSaveable { mutableStateOf(false) }
    if (erasing) return EraseView({ erasing = false }, forgotten = true)
    val context = LocalContext.current; val graph = LocalGraph.current; val owner = LocalLifecycleOwner.current
    val useBiometric = biometric && remember { Biometrics.available(context) }
    val unlock by rememberUpdatedState(onUnlock)
    val ask = { Biometrics.ask(context) { graph.scope.launch { context.pinChecker(graph.repo).forgive() }; unlock() } }
    // Once per visit. Keyed to started, not resumed, so a prompt that briefly pauses us cannot ask again in a loop.
    if (useBiometric) LaunchedEffect(Unit) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { owner.withResumed { ask() }; awaitCancellation() } }
    Screen {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(horizontal = 20.dp, vertical = 24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            PinCheck("welcome back", "enter your pin", onUnlock, onBiometric = if (useBiometric) ask else null)
            Spacer(Modifier.height(20.dp))
            PillButton("forgot your pin?", { erasing = true }, kind = ButtonKind.QUIET)
        }
    }
}

/** Asks for the current PIN, with the shared limit on tries. */
@Composable
internal fun PinCheck(title: String, detail: String, onRight: () -> Unit, onBiometric: (() -> Unit)? = null) {
    val context = LocalContext.current; val graph = LocalGraph.current
    val checker = remember { context.pinChecker(graph.repo) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf<String?>(null) }
    var waitUntil by remember { mutableLongStateOf(0L) }
    var left by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { waitUntil = SystemClock.elapsedRealtime() + checker.waitMillis() }
    LaunchedEffect(waitUntil) {
        while (true) { left = ((waitUntil - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0); if (left == 0) break; delay(500) }
    }
    val message = when {
        left > 0 -> "let's pause for a moment. try again in ${clockText(left)}"
        busy -> "checking"
        trouble != null -> trouble!!
        wrong -> "that's not it. have another go"
        else -> detail
    }
    PinPad(title, message, !busy && left == 0, onBiometric) { pin ->
        busy = true; wrong = false; trouble = null
        scope.launch {
            try {
                when (val r = withContext(Dispatchers.Default) { checker.check(pin) }) {
                    PinResult.Right -> onRight()
                    PinResult.Wrong -> wrong = true
                    is PinResult.Wait -> waitUntil = SystemClock.elapsedRealtime() + r.millis
                }
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { trouble = e.friendly() } finally { busy = false }
        }
    }
}

@Composable
internal fun PinPad(title: String, message: String, enabled: Boolean, onBiometric: (() -> Unit)? = null, onComplete: (String) -> Unit) {
    val c = Fyp.colors
    val haptic = rememberSoftHaptic()
    // Plain remember on purpose: digits must not end up in saved instance state.
    var pin by remember { mutableStateOf("") }
    Column(Modifier.widthIn(max = 340.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, Modifier.semantics { heading() }, style = Type.title, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(message, Modifier.heightIn(min = 44.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.body, color = c.textSoft, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.clearAndSetSemantics { contentDescription = "${pin.length} of ${PinHash.LENGTH} digits entered" }, Arrangement.spacedBy(16.dp)) {
            repeat(PinHash.LENGTH) { i ->
                val fill by animateColorAsState(if (i < pin.length) c.phase.ink else Color.Transparent, Motion.soft(250), label = "dot")
                Box(Modifier.size(14.dp).clip(CircleShape).background(fill).border(1.5.dp, if (i < pin.length) c.phase.ink else c.textSoft, CircleShape))
            }
        }
        Spacer(Modifier.height(28.dp))
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "bio", "0", "del")
        keys.chunked(3).forEach { row ->
            Row(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(24.dp)) {
                row.forEach { k ->
                    val live = enabled && (k != "del" || pin.isNotEmpty())
                    val shape = Modifier.size(76.dp).clip(CircleShape)
                    when {
                        k == "bio" && onBiometric == null -> Spacer(shape)
                        k == "bio" -> Box(shape.clickable(role = Role.Button, onClick = onBiometric!!), Alignment.Center) { Icon(Icons.Rounded.Fingerprint, "Unlock with biometrics", Modifier.size(30.dp), tint = c.phase.ink) }
                        k == "del" -> Box(shape.clickable(live, role = Role.Button) { haptic(); pin = pin.dropLast(1) }, Alignment.Center) {
                            Icon(Icons.AutoMirrored.Rounded.Backspace, "Delete", Modifier.size(24.dp), tint = c.textSoft.copy(alpha = if (live) 1f else .4f)) }
                        else -> Box(shape.background(c.input.copy(alpha = if (enabled) .9f else .45f)).clickable(live, role = Role.Button) {
                            if (pin.length < PinHash.LENGTH) { haptic(); pin += k; if (pin.length == PinHash.LENGTH) { val whole = pin; pin = ""; onComplete(whole) } }
                        }, Alignment.Center) { Text(k, style = Type.title, color = if (enabled) c.text else c.textSoft) }
                    }
                }
            }
        }
    }
}

/** Choose, repeat, save. Calls [onDone] once the lock is on. */
@Composable
internal fun PinSetup(onDone: () -> Unit) {
    val graph = LocalGraph.current; val session = LocalLockSession.current
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        PinPad(if (first == null) "choose a pin" else "once more", when { busy -> "saving"; note != null -> note!!; first == null -> "six digits you'll remember"; else -> "the same six digits" }, !busy) { pin ->
            when {
                first == null && PinHash.tooObvious(pin) -> note = "that one is easy to guess. try another"
                first == null -> { first = pin; note = null }
                first != pin -> { first = null; note = "those didn't match. let's start over" }
                else -> {
                    busy = true
                    scope.launch {
                        try {
                            val hash = withContext(Dispatchers.Default) { PinHash.create(pin) }
                            // Unlocked before the lock exists, or the gate would close on the person setting it.
                            session.unlock()
                            graph.repo.updateSettings { it.copy(lockEnabled = true, pinHash = hash) }
                            AttemptStore(graph.repo).save(Attempts())
                            onDone()
                        } catch (e: CancellationException) { throw e } catch (e: Throwable) { first = null; note = e.friendly() } finally { busy = false }
                    }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Notice("there is no way to recover a forgotten pin, for you or for us. you could only erase the app and restore a backup.", title = "keep it somewhere safe")
    }
}
