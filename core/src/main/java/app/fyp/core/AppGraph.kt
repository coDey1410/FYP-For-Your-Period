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

/** Hand-rolled dependency container. Screens use [LocalGraph]; services, receivers and widgets use [AppGraph.get]. */
class AppGraph(val context: Context, val db: FypDatabase, clock: Clock = Clock.systemDefaultZone()) {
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
