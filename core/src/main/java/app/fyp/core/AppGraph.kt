// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.core

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import app.fyp.core.data.DatabaseKey
import app.fyp.core.data.FypDatabase
import app.fyp.core.data.FypRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** Reads the zone on every call; Clock.systemDefaultZone() keeps the one from process start, which is wrong after travel. */
private object DeviceClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()
    override fun withZone(zone: ZoneId): Clock = system(zone)
    override fun instant(): Instant = Instant.now()
}

/** Hand-rolled dependency container. Screens use [LocalGraph]; services, receivers and widgets use [AppGraph.get]. */
class AppGraph(val context: Context, val db: FypDatabase, clock: Clock = DeviceClock) {
    /** Outlives any screen. Use it for saves that must finish after the user navigates away. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val repo = FypRepository(db, scope, clock)

    companion object {
        @Volatile private var instance: AppGraph? = null

        fun get(context: Context): AppGraph = instance ?: synchronized(this) {
            instance ?: context.applicationContext.let { AppGraph(it, FypDatabase.encrypted(it)) }.also { instance = it }
        }

        /** Destroys the key first, then every file. The caller must end the process afterwards. */
        fun eraseEverything(context: Context) {
            val app = context.applicationContext
            DatabaseKey.destroy(app)
            instance?.repo?.close()
            app.deleteDatabase(FypDatabase.FILE)
            listOf(app.filesDir, app.cacheDir, app.noBackupFilesDir).forEach { dir -> dir.listFiles()?.forEach { it.deleteRecursively() } }
        }
    }
}

val LocalGraph = staticCompositionLocalOf<AppGraph> { error("No AppGraph provided") }
