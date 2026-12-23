// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fyp.core.LocalGraph
import app.fyp.core.data.Settings
import app.fyp.core.data.WorkoutSession
import app.fyp.core.design.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

enum class HealthStatus { MISSING, NEEDS_UPDATE, READY }

/** The one-way door to Health Connect: finished workouts go out, nothing is read. */
interface HealthLink {
    fun status(): HealthStatus
    suspend fun allowed(): Boolean
    suspend fun write(row: WorkoutSession, activity: Activity)

    companion object {
        val permissions = setOf(HealthPermission.getWritePermission(ExerciseSessionRecord::class))
        fun of(app: Context): HealthLink = RealHealthLink(app)
    }
}

/** What leaves the app: when, how long, and a plain type. Never the routine's own name, cycle day, phase or pain. */
internal fun exerciseRecord(row: WorkoutSession, activity: Activity, zone: ZoneId = ZoneId.systemDefault()): ExerciseSessionRecord {
    val start = Instant.ofEpochMilli(row.startedAtMillis)
    // Active time only. Counting pauses would overstate the exercise.
    val end = start.plusSeconds(row.totalDurationSeconds.toLong())
    return ExerciseSessionRecord(
        startTime = start, startZoneOffset = zone.rules.getOffset(start), endTime = end, endZoneOffset = zone.rules.getOffset(end),
        // The same session always has the same id, so writing it twice updates instead of duplicating.
        metadata = Metadata.activelyRecorded(Device(Device.TYPE_PHONE), "session-${row.startedAtMillis}", 1),
        exerciseType = when (activity) {
            Activity.STRETCH -> ExerciseSessionRecord.EXERCISE_TYPE_STRETCHING; Activity.YOGA -> ExerciseSessionRecord.EXERCISE_TYPE_YOGA
            Activity.PILATES -> ExerciseSessionRecord.EXERCISE_TYPE_PILATES; Activity.STRENGTH -> ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
            Activity.WALK -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING; Activity.CARDIO -> ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS
            Activity.BREATHING -> ExerciseSessionRecord.EXERCISE_TYPE_GUIDED_BREATHING
        },
        title = activity.plainTitle,
    )
}

private class RealHealthLink(private val app: Context) : HealthLink {
    override fun status() = when (HealthConnectClient.getSdkStatus(app)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthStatus.READY
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthStatus.NEEDS_UPDATE
        else -> HealthStatus.MISSING
    }
    override suspend fun allowed() = status() == HealthStatus.READY &&
        runCatching { HealthConnectClient.getOrCreate(app).permissionController.getGrantedPermissions().containsAll(HealthLink.permissions) }.getOrDefault(false)
    override suspend fun write(row: WorkoutSession, activity: Activity) {
        if (allowed()) HealthConnectClient.getOrCreate(app).insertRecords(listOf(exerciseRecord(row, activity)))
    }
}

/** Turns sharing finished workouts with Health Connect on or off. Shows nothing on phones that cannot have it. */
@Composable
fun HealthConnectSetting() {
    val context = LocalContext.current
    HealthConnectSetting(remember { HealthLink.of(context.applicationContext) })
}

@Composable
internal fun HealthConnectSetting(link: HealthLink) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val settings by graph.repo.settings.collectAsStateWithLifecycle(Settings())
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(link.status()) }
    var allowed by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    // Permission can be taken away in system settings at any time, so look again on every return.
    LifecycleResumeEffect(link) {
        status = link.status(); val job = scope.launch { allowed = link.allowed() }
        onPauseOrDispose { job.cancel() }
    }
    fun set(on: Boolean) { graph.scope.launch { graph.repo.updateSettings { it.copy(healthConnectEnabled = on) } } }
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        allowed = granted.containsAll(HealthLink.permissions); refused = !allowed; if (allowed) set(true)
    }
    when (status) {
        HealthStatus.MISSING -> Unit
        HealthStatus.NEEDS_UPDATE -> SoftCard {
            Heading("Health Connect")
            Soft("it needs an update before we can save workouts there.")
            PillButton("open the Play Store", {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata")).setPackage("com.android.vending")) }
            }, Modifier.fillMaxWidth(), ButtonKind.SOFT)
        }
        HealthStatus.READY -> SoftCard {
            SettingToggle("save to Health Connect", "just the type, time and length. never your cycle or pain.", settings.healthConnectEnabled && allowed) { on ->
                refused = false
                when { !on -> set(false); allowed -> set(true); else -> runCatching { ask.launch(HealthLink.permissions) } }
            }
            if (refused) Soft("no permission yet. you can allow it in Health Connect's own settings whenever you like.")
            else if (settings.healthConnectEnabled && !allowed) Soft("permission was turned off in Health Connect, so nothing is being shared.")
        }
    }
}

/** Opened by the system from Health Connect's permission screens. Static text: it must not reveal anything before the app is unlocked. */
class HealthRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { FypTheme { HealthRationale(::finish) } }
    }
}

@Composable
internal fun HealthRationale(onBack: () -> Unit) = Page("what we share", onBack = onBack) {
    SoftCard {
        Heading("Only finished workouts")
        Soft("if you turn this on, we save each finished session to Health Connect: what type of exercise it was, when it started and how long you moved.")
    }
    SoftCard {
        Heading("Never the rest")
        Soft("nothing about your cycle, symptoms, pain, mood or notes is shared. the name of the session isn't either. we don't read anything from Health Connect.")
    }
    SoftCard {
        Heading("Where it goes")
        Soft("it stays on this phone, in Health Connect. other apps can only see it if you allow them there. you can stop sharing, or delete what was saved, at any time in Health Connect.")
    }
}
