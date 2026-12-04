package com.skatemartin.app.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.skatemartin.engine.trace.SensorTrace
import com.skatemartin.engine.trace.TraceFormat
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Saves sensor traces (docs/TRACES.md) as CSV files in the app's own storage and shares them with
 * the system share sheet through a FileProvider: no storage permission is needed and no other app
 * can read the files unless the user shares one.
 */
class TraceStore(private val context: Context) {

    /** App-specific folder (Android/data/<app>/files/traces, or internal storage as fallback). */
    fun dir(): File = (context.getExternalFilesDir(DIR) ?: File(context.filesDir, DIR)).apply { mkdirs() }

    fun save(trace: SensorTrace): File {
        val label = trace.header.label?.name?.lowercase() ?: "libre"
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        var file = File(dir(), "skate-traza-$stamp-$label.csv")
        var n = 2
        while (file.exists()) file = File(dir(), "skate-traza-$stamp-$label-${n++}.csv")
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.bufferedWriter().use { TraceFormat.write(trace, it) }
        if (!tmp.renameTo(file)) {
            tmp.delete()
            throw IllegalStateException("no se pudo escribir ${file.name}")
        }
        return file
    }

    fun list(): List<File> = dir().listFiles { f -> f.isFile && f.name.endsWith(".csv") }?.sortedByDescending { it.name } ?: emptyList()

    /** ACTION_SEND intent for one saved trace (read permission granted only to the receiving app). */
    fun shareIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(context, context.packageName + AUTHORITY_SUFFIX, file)
        return Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, file.name)
            .putExtra(Intent.EXTRA_TEXT, "Traza de sensores de Skate Martin (${file.name}).")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    companion object {
        const val DIR = "traces"
        const val AUTHORITY_SUFFIX = ".traces"
    }
}
