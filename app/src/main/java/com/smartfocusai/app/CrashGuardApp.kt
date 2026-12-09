package com.smartfocusai.app

import android.app.Application
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records the exact stack trace of any uncaught crash to filesDir/crash.log and then
 * hands the throwable back to the system handler (normal crash behaviour is unchanged).
 * MainActivity shows the recorded trace on the next launch so the exact failing line
 * can be reported instead of guessing.
 */
class CrashGuardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
                val sb = StringBuilder()
                sb.append("Time: ").append(stamp).append('\n')
                sb.append("Thread: ").append(thread.name).append('\n')
                sb.append("App version: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.VERSION_CODE).append(")\n\n")
                sb.append(throwable.toString()).append('\n')
                throwable.stackTrace.forEach { sb.append("    at ").append(it).append('\n') }
                var cause = throwable.cause
                var depth = 0
                while (cause != null && depth < 5) {
                    sb.append("\nCaused by: ").append(cause.toString()).append('\n')
                    cause.stackTrace.take(25).forEach { sb.append("    at ").append(it).append('\n') }
                    cause = cause.cause
                    depth++
                }
                File(filesDir, "crash.log").writeText(sb.toString())
            }
            previous?.uncaughtException(thread, throwable)
        }
    }
}
