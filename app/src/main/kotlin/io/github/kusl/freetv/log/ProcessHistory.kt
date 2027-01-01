package io.github.kusl.freetv.log

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import io.github.kusl.freetv.BuildConfig
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

internal fun logStartup(context: Context) {
    AppLog.info("App", deviceSummary())
    context.getSystemService(ActivityManager::class.java)
        .getHistoricalProcessExitReasons(null, 0, 1)
        .firstOrNull()
        ?.let { AppLog.info("App", "Previous exit: ${it.reasonName()} at ${localTime(it.timestamp)}") }
}

internal fun exportedLog(): String = "Exported ${OffsetDateTime.now().truncatedTo(ChronoUnit.SECONDS)}\n" +
    "${deviceSummary()}\n\n${AppLog.read()}"

private fun deviceSummary(): String =
    "Free TV ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) on ${Build.MANUFACTURER} ${Build.MODEL}, " +
        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), " +
        "${Locale.getDefault().toLanguageTag()}, ${ZoneId.systemDefault()}"

private fun localTime(time: Long) =
    Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDateTime().truncatedTo(ChronoUnit.SECONDS)

internal fun logCrashes() {
    val next = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        try {
            AppLog.error("App", "Crash on thread ${thread.name}", error)
            AppLog.flush()
        } finally {
            next?.uncaughtException(thread, error)
        }
    }
}

private fun ApplicationExitInfo.reasonName(): String = when (reason) {
    ApplicationExitInfo.REASON_ANR -> "not responding"
    ApplicationExitInfo.REASON_CRASH -> "crash"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
    ApplicationExitInfo.REASON_EXIT_SELF -> "exit"
    ApplicationExitInfo.REASON_USER_REQUESTED -> "user request"
    ApplicationExitInfo.REASON_SIGNALED -> "signal $status"
    else -> "reason $reason"
} + description?.let { " ($it)" }.orEmpty()
