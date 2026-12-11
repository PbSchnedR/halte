package app.halte

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last errors in a small local file, so a user whose phone breaks Halte can copy the
 * report from the app and send it, without a cable or a debugging setup. Nothing leaves the phone.
 */
object Diagnostics {
    private const val FILE = "diagnostics.txt"
    private const val MAX_BYTES = 24_000

    fun record(context: Context, where: String, error: Throwable) {
        runCatching {
            val file = File(context.applicationContext.filesDir, FILE)
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
            val entry = "[$stamp] $where\n${error.stackTraceToString().take(4_000)}\n"
            val previous = if (file.exists()) file.readText() else ""
            // Newest first, bounded size.
            file.writeText((entry + previous).take(MAX_BYTES))
        }
    }

    fun errors(context: Context): String? = runCatching {
        File(context.filesDir, FILE).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
    }

    fun device(context: Context): String {
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
        return "Halte $version, ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    }
}

class HalteApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Record any crash, then let the system handle it as usual.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            Diagnostics.record(this, "Plantage (${thread.name})", error)
            previous?.uncaughtException(thread, error)
        }
    }
}
