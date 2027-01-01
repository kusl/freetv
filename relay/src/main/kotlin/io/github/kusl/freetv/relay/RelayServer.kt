package io.github.kusl.freetv.relay

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Response
import okio.BufferedSink
import okio.ByteString.Companion.toByteString
import okio.buffer
import okio.sink
import okio.source
import java.io.Closeable
import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import java.net.ProtocolException
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

class RelayServer(
    private val client: OkHttpClient,
    private val address: InetAddress,
    private val log: (String) -> Unit,
) : Closeable {
    private val socket = ServerSocket(0, BACKLOG, address)
    private val connections = ConcurrentHashMap.newKeySet<Socket>()
    private val workers = Executors.newCachedThreadPool { task ->
        Thread(task, "relay").apply { isDaemon = true }
    }
    private val origin = "http://${address.urlHost()}:${socket.localPort}"

    @Volatile
    private var session: RelaySession? = null

    val requestCount: Long get() = session?.requests?.get() ?: 0

    init {
        workers.execute(::accept)
        log("Relay listening on port ${socket.localPort}")
    }

    @Synchronized
    fun open(source: String, headers: Map<String, String>): String {
        val url = source.toHttpUrlOrNull() ?: throw IOException("The stream address is not valid")
        session?.let { current ->
            if (current.source == url && current.headers == headers) return current.entryUrl
            current.close()
        }
        val token = ByteArray(TOKEN_BYTES).also(SecureRandom()::nextBytes).toByteString().hex()
        return RelaySession(client, token, url, headers, origin).also { session = it }.entryUrl
    }

    @Synchronized
    override fun close() {
        if (socket.isClosed) return
        val requests = requestCount
        session?.close()
        session = null
        socket.close()
        connections.forEach(Socket::close)
        workers.shutdownNow()
        log("Relay stopped after $requests requests")
    }

    private fun accept() {
        while (!socket.isClosed) {
            val connection = try {
                socket.accept()
            } catch (error: IOException) {
                if (!socket.isClosed) log("Relay stopped accepting connections: ${error.message}")
                return
            }
            connections += connection
            if (socket.isClosed) {
                connection.close()
                return
            }
            try {
                workers.execute { serve(connection) }
            } catch (_: RejectedExecutionException) {
                connection.close()
                return
            }
        }
    }

    private fun serve(connection: Socket) {
        try {
            connection.use {
                it.soTimeout = IDLE_TIMEOUT_MS
                it.tcpNoDelay = true
                val input = it.source().buffer()
                val output = it.sink().buffer()
                do {
                    val keepAlive = try {
                        val request = HttpExchange.read(input) ?: return
                        respond(request, output)
                    } catch (error: ProtocolException) {
                        log("Relay rejected a request: ${error.message}")
                        plain(output, 400, keepAlive = false)
                    }
                    output.flush()
                } while (keepAlive)
            }
        } catch (_: SocketTimeoutException) {
            return
        } catch (error: IOException) {
            if (!socket.isClosed) log("Relay connection ended: ${error.javaClass.simpleName}")
        } finally {
            connections -= connection
        }
    }

    private fun respond(request: HttpRequest, output: BufferedSink): Boolean {
        if (request.method == "OPTIONS") return preflight(request, output)
        if (request.method != "GET" && request.method != "HEAD") return plain(output, 405, request.keepAlive)
        val parts = request.target.removePrefix("/").split('/', limit = 3)
        val current = session?.takeIf { parts.size == 3 && sameToken(parts[0], it.token) }
            ?: return plain(output, 403, request.keepAlive)
        val upstream = current.urls.toUpstream(parts[1], parts[2])
            ?: return plain(output, 403, request.keepAlive)
        current.requests.incrementAndGet()
        val started = System.nanoTime()
        var headSent = false
        return try {
            current.fetch(upstream, request.method, request.headers["range"]) { response ->
                val bytes = forward(request, response, current, output) { headSent = true }
                val elapsed = (System.nanoTime() - started) / 1_000_000
                log("Relay ${request.method} ${response.code} ${upstream.host} $bytes bytes ${elapsed}ms")
                request.keepAlive && (request.chunkedResponses || response.body.contentLength() >= 0)
            }
        } catch (error: IOException) {
            log("Relay failed for ${upstream.host}: ${error.javaClass.simpleName} ${error.message.orEmpty()}")
            if (headSent) throw error
            plain(output, 502, request.keepAlive)
        }
    }

    private fun forward(
        request: HttpRequest,
        response: Response,
        session: RelaySession,
        output: BufferedSink,
        onHead: () -> Unit,
    ): Long {
        val manifest = if (request.method == "GET" && response.code == 200) rewrite(response, session) else null
        val headers = cors().toMutableMap()
        headers["Connection"] = if (request.keepAlive) "keep-alive" else "close"
        if (manifest != null) {
            val bytes = manifest.body.encodeToByteArray()
            headers["Content-Type"] = manifest.type
            headers["Cache-Control"] = "no-store"
            headers["Content-Length"] = bytes.size.toString()
            onHead()
            HttpExchange.writeHead(output, response.code, headers)
            output.write(bytes)
            return bytes.size.toLong()
        }
        FORWARDED_HEADERS.forEach { name -> response.header(name)?.let { headers[name] = it } }
        val length = response.body.contentLength()
        val empty = request.method == "HEAD" || response.code == 204 || response.code == 304
        val chunked = length < 0 && !empty && request.chunkedResponses
        when {
            length >= 0 && !empty -> headers["Content-Length"] = length.toString()
            request.method == "HEAD" -> response.header("Content-Length")?.let { headers["Content-Length"] = it }
            chunked -> headers["Transfer-Encoding"] = "chunked"
            !empty -> headers["Connection"] = "close"
        }
        onHead()
        HttpExchange.writeHead(output, response.code, headers)
        return if (empty) 0 else HttpExchange.copy(response.body.source(), output, chunked)
    }

    private fun rewrite(response: Response, session: RelaySession): Manifest? {
        val source = response.body.source()
        source.request(SNIFF_BYTES)
        val head = source.buffer.snapshot(minOf(source.buffer.size, SNIFF_BYTES).toInt()).utf8()
        val base: HttpUrl = response.request.url
        val hls = HlsRewriter.matches(head)
        if (!hls && !DashRewriter.matches(head)) return null
        if (source.request(MAX_MANIFEST_BYTES + 1)) throw IOException("Manifest is too large")
        val text = source.readUtf8()
        return if (hls) {
            Manifest("application/vnd.apple.mpegurl", HlsRewriter.rewrite(text, base, session.urls::toRelay))
        } else {
            Manifest("application/dash+xml", DashRewriter.rewrite(text, base, session.urls::toRelay))
        }
    }

    private fun preflight(request: HttpRequest, output: BufferedSink): Boolean {
        val headers = cors().toMutableMap()
        headers["Access-Control-Allow-Methods"] = "GET, HEAD, OPTIONS"
        headers["Access-Control-Allow-Headers"] = request.headers["access-control-request-headers"] ?: "Range"
        headers["Access-Control-Max-Age"] = "600"
        if (request.headers["access-control-request-private-network"] == "true") {
            headers["Access-Control-Allow-Private-Network"] = "true"
        }
        HttpExchange.writeHead(output, 204, headers)
        return request.keepAlive
    }

    private fun plain(output: BufferedSink, status: Int, keepAlive: Boolean): Boolean {
        val connection = if (keepAlive) "keep-alive" else "close"
        HttpExchange.writeHead(output, status, cors() + mapOf("Content-Length" to "0", "Connection" to connection))
        return keepAlive
    }

    private fun cors() = mapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Expose-Headers" to "Content-Length, Content-Range, Accept-Ranges, Content-Type",
    )

    private fun sameToken(given: String, expected: String) =
        MessageDigest.isEqual(given.encodeToByteArray(), expected.encodeToByteArray())

    private fun InetAddress.urlHost() =
        if (this is Inet6Address) "[${hostAddress.orEmpty().substringBefore('%')}]" else hostAddress.orEmpty()

    private class Manifest(val type: String, val body: String)

    private companion object {
        const val BACKLOG = 50
        const val TOKEN_BYTES = 16
        const val IDLE_TIMEOUT_MS = 30_000
        const val SNIFF_BYTES = 1024L
        const val MAX_MANIFEST_BYTES = 8L * 1024 * 1024
        val FORWARDED_HEADERS = listOf("Content-Type", "Content-Range", "Accept-Ranges", "Last-Modified", "ETag")
    }
}
