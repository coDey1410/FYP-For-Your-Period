// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.insights

import android.content.*
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** Own subclass so its manifest entry cannot clash with another module's provider. Also sweeps up old copies at launch. */
class ReportFileProvider : FileProvider() {
    override fun onCreate(): Boolean { context?.let { ReportFiles.purge(it) }; return super.onCreate() }
}

/** The short-lived copy made for sharing. */
object ReportFiles {
    /** Long enough for the receiving app to finish reading. */
    const val KEEP_MS = 5 * 60_000L
    private fun dir(c: Context) = File(c.cacheDir, "report_share")

    fun create(c: Context, name: String, pages: ReportPages): File {
        val file = File(dir(c).apply { mkdirs() }, name)
        file.outputStream().use(pages::write)
        return file
    }

    fun shareIntent(c: Context, file: File): Intent {
        val uri: Uri = FileProvider.getUriForFile(c, "${c.packageName}.insights.report", file)
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, uri) }
        return Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun purge(c: Context, olderThanMs: Long = KEEP_MS) {
        dir(c).listFiles()?.filter { System.currentTimeMillis() - it.lastModified() >= olderThanMs }?.forEach { it.delete() }
    }
}
