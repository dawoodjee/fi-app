package com.fi.app.core

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight global uncaught-exception handler for Android.
 * Records a secret-free crash summary to internal storage so the next launch can show a calm recovery notice.
 */
object FiCrashGuard {
    private const val CRASH_FILE = "last_crash.txt"
    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                val summary = buildString {
                    append(stamp)
                    append(" | ")
                    append(throwable.javaClass.simpleName)
                    append(": ")
                    append((throwable.message ?: "unexpected error").take(160))
                    append('\n')
                    append(sw.toString().lineSequence().take(12).joinToString("\n"))
                }
                File(appCtx.filesDir, CRASH_FILE).writeText(summary)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun consumeLastCrashNotice(context: Context): String? {
        return runCatching {
            val file = File(context.applicationContext.filesDir, CRASH_FILE)
            if (!file.exists()) return null
            val firstLine = file.readText().lineSequence().firstOrNull()?.trim().orEmpty()
            file.delete()
            if (firstLine.isEmpty()) null
            else "Recovered from an issue on the previous run."
        }.getOrNull()
    }
}
