package io.github.kusl.freetv.log

import android.util.Log
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object AppLog {
    private const val MAX_BYTES = 1024 * 1024L
    private const val FLUSH_SECONDS = 2L

    private val writer = Executors.newSingleThreadExecutor { task -> Thread(task, "log").apply { isDaemon = true } }

    @Volatile
    private var directory: File? = null

    fun start(directory: File) {
        this.directory = directory
    }

    fun info(tag: String, message: String) = record(Log.INFO, tag, message, null)

    fun warn(tag: String, message: String, error: Throwable? = null) = record(Log.WARN, tag, message, error)

    fun error(tag: String, message: String, error: Throwable? = null) = record(Log.ERROR, tag, message, error)

    fun read(): String = onWriter { files().filter(File::isFile).joinToString("") { it.readText() } }

    fun clear() {
        onWriter { files().forEach(File::delete) }
    }

    fun flush() {
        onWriter { }
    }

    private fun record(level: Int, tag: String, message: String, error: Throwable?) {
        val trace = error?.let { "\n" + it.stackTraceToString().trimEnd() }.orEmpty()
        val text = redactUrls(message + trace)
        Log.println(level, "FreeTV/$tag", text)
        val time = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS)
        val letter = when (level) {
            Log.ERROR -> 'E'
            Log.WARN -> 'W'
            else -> 'I'
        }
        writer.execute { append("$time $letter $tag: $text\n") }
    }

    private fun append(line: String) {
        val (previous, current) = files().ifEmpty { return }
        try {
            current.parentFile?.mkdirs()
            if (current.length() > MAX_BYTES) {
                previous.delete()
                current.renameTo(previous)
            }
            current.appendText(line)
        } catch (error: IOException) {
            Log.e("FreeTV/Log", "Cannot write the log file", error)
        }
    }

    private fun files(): List<File> =
        directory?.let { listOf(File(it, "freetv.1.log"), File(it, "freetv.log")) }.orEmpty()

    private fun <T> onWriter(block: () -> T): T = writer.submit(block).get(FLUSH_SECONDS, TimeUnit.SECONDS)
}
