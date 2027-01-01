package io.github.kusl.freetv.log

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

enum class LogLevel { Info, Warning, Error }

data class LogEntry(val level: LogLevel, val text: String)

private val entryStart = Regex("""^\d{4}-\d{2}-\d{2}T\S+ ([IWE]) """)
private val fileTime = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")

internal fun logEntries(text: String): List<LogEntry> {
    val entries = mutableListOf<LogEntry>()
    text.lineSequence().filter(String::isNotBlank).forEach { line ->
        val level = when (entryStart.find(line)?.groupValues?.get(1)) {
            "I" -> LogLevel.Info
            "W" -> LogLevel.Warning
            "E" -> LogLevel.Error
            else -> null
        }
        val last = entries.lastOrNull()
        when {
            level != null -> entries += LogEntry(level, line)
            last == null -> entries += LogEntry(LogLevel.Info, line)
            else -> entries[entries.lastIndex] = last.copy(text = last.text + "\n" + line)
        }
    }
    return entries
}

internal fun fileTimestamp(time: LocalDateTime = LocalDateTime.now()): String = time.format(fileTime)

internal fun logFileName(time: LocalDateTime = LocalDateTime.now()): String = "freetv-log-${fileTimestamp(time)}.txt"
