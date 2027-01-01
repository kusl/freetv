package io.github.kusl.freetv.relay

import okio.BufferedSink
import okio.BufferedSource
import okio.Source
import java.io.EOFException
import java.net.ProtocolException

internal class HttpRequest(
    val method: String,
    val target: String,
    val headers: Map<String, String>,
    val keepAlive: Boolean,
    val chunkedResponses: Boolean,
)

internal object HttpExchange {
    private const val MAX_LINE = 16 * 1024L
    private const val MAX_HEADERS = 100
    private const val BUFFER = 64 * 1024L

    fun read(source: BufferedSource): HttpRequest? {
        if (source.exhausted()) return null
        val parts = source.line().split(' ')
        if (parts.size != 3 || !parts[2].startsWith("HTTP/1.")) throw ProtocolException("Malformed request")
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = source.line()
            if (line.isEmpty()) break
            if (headers.size >= MAX_HEADERS) throw ProtocolException("Too many headers")
            headers[line.substringBefore(':').trim().lowercase()] = line.substringAfter(':', "").trim()
        }
        val length = headers["content-length"]?.toLongOrNull() ?: 0
        if (length != 0L || "transfer-encoding" in headers) throw ProtocolException("Request bodies are not supported")
        val modern = parts[2] == "HTTP/1.1"
        val connection = headers["connection"].orEmpty().lowercase()
        val keepAlive = if (modern) "close" !in connection else "keep-alive" in connection
        return HttpRequest(parts[0], parts[1], headers, keepAlive, modern)
    }

    fun writeHead(sink: BufferedSink, status: Int, headers: Map<String, String>) {
        sink.writeUtf8("HTTP/1.1 $status ${reason(status)}\r\n")
        headers.forEach { (name, value) -> sink.writeUtf8("$name: $value\r\n") }
        sink.writeUtf8("\r\n")
    }

    fun copy(source: Source, sink: BufferedSink, chunked: Boolean): Long {
        val buffer = okio.Buffer()
        var total = 0L
        while (true) {
            val read = source.read(buffer, BUFFER)
            if (read == -1L) break
            if (chunked) {
                sink.writeHexadecimalUnsignedLong(read).writeUtf8("\r\n")
                sink.write(buffer, read)
                sink.writeUtf8("\r\n")
            } else {
                sink.write(buffer, read)
            }
            sink.flush()
            total += read
        }
        if (chunked) sink.writeUtf8("0\r\n\r\n")
        sink.flush()
        return total
    }

    private fun BufferedSource.line(): String = try {
        readUtf8LineStrict(MAX_LINE)
    } catch (error: EOFException) {
        throw ProtocolException("Malformed request").initCause(error)
    }

    private fun reason(status: Int) = when (status) {
        200 -> "OK"
        204 -> "No Content"
        206 -> "Partial Content"
        400 -> "Bad Request"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        416 -> "Range Not Satisfiable"
        502 -> "Bad Gateway"
        else -> "Status"
    }
}
