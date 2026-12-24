package com.josh.translator

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * v0.7.1 crash diagnostics: both v0.7 builds crashed "after sometime"
 * with no stack trace available, so the next crash must explain
 * itself. An uncaught-exception handler writes timestamp, thread,
 * app version, device, and stack trace to an app-private file the
 * user can view/share from Profile. Privacy: stack traces only —
 * never translation text, audio, email, or tokens. Exception
 * messages are redacted for emails/tokens just in case.
 */
object CrashLog {
    private const val FILE_NAME = "last-crash.txt"
    private const val MAX_BYTES = 64 * 1024

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val version = runCatching {
                    appContext.packageManager
                        .getPackageInfo(appContext.packageName, 0).versionName
                }.getOrNull() ?: "unknown"
                val text = format(
                    timestampIso = isoNow(),
                    threadName = thread.name,
                    appVersion = version ?: "unknown",
                    device = "${Build.MANUFACTURER} ${Build.MODEL} " +
                        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    throwable = throwable
                )
                val file = File(appContext.filesDir, FILE_NAME)
                file.writeText(text.take(MAX_BYTES))
            }
            // Always hand off to the system handler so Android shows
            // its normal crash dialog / kills the process cleanly.
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    fun read(context: Context): String? = runCatching {
        val file = File(context.filesDir, FILE_NAME)
        if (file.isFile) file.readText().take(MAX_BYTES) else null
    }.getOrNull()

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }

    private fun isoNow(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    /** Pure formatting, unit-tested. */
    fun format(
        timestampIso: String,
        threadName: String,
        appVersion: String,
        device: String,
        throwable: Throwable
    ): String {
        val stack = StringWriter().also { writer ->
            throwable.printStackTrace(PrintWriter(writer))
        }.toString()
        return buildString {
            appendLine("TingDong 聽懂 crash log")
            appendLine("Time (UTC): $timestampIso")
            appendLine("App version: $appVersion")
            appendLine("Device: $device")
            appendLine("Thread: $threadName")
            appendLine("Exception: ${throwable.javaClass.name}")
            appendLine()
            append(redact(stack))
        }
    }

    /** Strip anything that looks like an email or token. */
    fun redact(text: String): String = text
        .replace(
            Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"),
            "[email]"
        )
        .replace(Regex("(?i)(token|password|api[_-]?key)=\\S+"), "$1=[redacted]")
        .replace(Regex("AIza[0-9A-Za-z_-]{10,}"), "[api-key]")
}
