package io.github.kusl.freetv.relay

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList

class RelayServerTest {
    private val upstream = MockWebServer()
    private val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()
    private val logs = CopyOnWriteArrayList<String>()
    private lateinit var relay: RelayServer

    @Before
    fun start() {
        upstream.start()
        relay = RelayServer(client, InetAddress.getByName("127.0.0.1")) { logs += it }
    }

    @After
    fun stop() {
        relay.close()
        upstream.close()
    }

    private fun answer(block: (RecordedRequest) -> MockResponse) {
        upstream.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = block(request)
        }
    }

    private fun get(url: String, method: String = "GET", vararg headers: Pair<String, String>) =
        client.newCall(Request.Builder().url(url).method(method, null).apply {
            headers.forEach { (name, value) -> header(name, value) }
        }.build()).execute()

    @Test
    fun playsAPlaylistThroughToItsSegments() {
        answer { request ->
            assertEquals("Agent", request.headers["User-Agent"])
            assertEquals("https://site.example/", request.headers["Referer"])
            when (request.url.encodedPath) {
                "/live/index.m3u8" -> MockResponse(body = "#EXTM3U\n#EXTINF:4,\nseg/1.ts?k=v\n")
                "/live/seg/1.ts" -> MockResponse(body = "segment ${request.url.query}")
                else -> MockResponse(code = 404)
            }
        }
        val entry = relay.open(
            upstream.url("/live/index.m3u8").toString(),
            mapOf("User-Agent" to "Agent", "Referer" to "https://site.example/"),
        )
        val playlist = get(entry).use {
            assertEquals("*", it.header("Access-Control-Allow-Origin"))
            assertEquals("application/vnd.apple.mpegurl", it.header("Content-Type"))
            it.body.string()
        }
        val segment = playlist.lines().first { it.startsWith("http://127.0.0.1") }
        assertFalse(segment.contains(upstream.port.toString()))
        assertEquals("segment k=v", get(segment).use { it.body.string() })
        assertEquals(2, relay.requestCount)
    }

    @Test
    fun forwardsRangesAndStatus() {
        answer { request ->
            assertEquals("bytes=2-4", request.headers["Range"])
            MockResponse.Builder().code(206).addHeader("Content-Range", "bytes 2-4/10").body("cde").build()
        }
        get(relay.open(upstream.url("/movie.mp4").toString(), emptyMap()), "GET", "Range" to "bytes=2-4").use {
            assertEquals(206, it.code)
            assertEquals("bytes 2-4/10", it.header("Content-Range"))
            assertEquals("3", it.header("Content-Length"))
            assertEquals("cde", it.body.string())
        }
    }

    @Test
    fun streamsUnknownLengthsAndHeads() {
        val payload = "x".repeat(200_000)
        answer { MockResponse.Builder().chunkedBody(payload, 7000).build() }
        val entry = relay.open(upstream.url("/a.ts").toString(), emptyMap())
        assertEquals(payload, get(entry).use { it.body.string() })
        answer { MockResponse.Builder().addHeader("Content-Length", "55").build() }
        assertEquals("55", get(entry, "HEAD").use { it.header("Content-Length") })
        answer { MockResponse(code = 403) }
        assertEquals(403, get(entry).use { it.code })
    }

    @Test
    fun answersPreflight() {
        val entry = relay.open(upstream.url("/a.ts").toString(), emptyMap())
        get(entry, "OPTIONS", "Access-Control-Request-Headers" to "range,x-a",
            "Access-Control-Request-Private-Network" to "true").use {
            assertEquals(204, it.code)
            assertEquals("range,x-a", it.header("Access-Control-Allow-Headers"))
            assertEquals("true", it.header("Access-Control-Allow-Private-Network"))
        }
    }

    @Test
    fun isNotAnOpenProxy() {
        answer { MockResponse(body = "ok") }
        val entry = relay.open(upstream.url("/live/a.ts").toString(), emptyMap())
        val origin = entry.substringBeforeLast('/').substringBeforeLast('/').substringBeforeLast('/')
        assertEquals(403, get("$origin/").use { it.code })
        assertEquals(403, get("$origin/${"0".repeat(32)}/${entry.split('/')[4]}/a.ts").use { it.code })
        assertEquals(403, get("${entry.substringBeforeLast('/')}/%2e%2e%2fsecret").use { it.code }.also {
            assertEquals(0, upstream.requestCount)
        })
        assertEquals(405, get(entry, "DELETE").use { it.code })
        val next = relay.open(upstream.url("/live/b.ts").toString(), emptyMap())
        assertNotEquals(entry, next)
        assertEquals(next, relay.open(upstream.url("/live/b.ts").toString(), emptyMap()))
        assertEquals(403, get(entry).use { it.code })
        assertEquals(200, get(next).use { it.code })
    }

    @Test
    fun reportsUpstreamFailureAndMalformedRequests() {
        answer { MockResponse.Builder().onResponseStart(SocketEffect.ShutdownConnection).build() }
        val entry = relay.open(upstream.url("/a.ts").toString(), emptyMap())
        assertEquals(502, get(entry).use { it.code })
        Socket("127.0.0.1", entry.split(':')[2].substringBefore('/').toInt()).use {
            it.getOutputStream().write("nonsense\r\n\r\n".toByteArray())
            assertTrue(it.getInputStream().bufferedReader().readLine().startsWith("HTTP/1.1 400"))
        }
    }

    @Test
    fun countsRequestsPerStreamAndRefusesInvalidAddresses() {
        answer { MockResponse(body = "media") }
        get(relay.open(upstream.url("/one.ts").toString(), emptyMap())).close()
        assertEquals(1, relay.requestCount)
        relay.open(upstream.url("/two.ts").toString(), emptyMap())
        assertEquals(0, relay.requestCount)
        assertThrows(IOException::class.java) { relay.open("not a link", emptyMap()) }
    }

    @Test
    fun neverLogsPathsOrTokens() {
        answer { MockResponse(body = "ok") }
        val entry = relay.open(upstream.url("/secret/a.ts?password=1").toString(), emptyMap())
        get(entry).close()
        val deadline = System.nanoTime() + 5_000_000_000
        while (logs.none { "GET 200" in it } && System.nanoTime() < deadline) Thread.sleep(10)
        relay.close()
        assertTrue(logs.any { "GET 200" in it })
        assertFalse(logs.any { "secret" in it || "password" in it || entry.split('/')[3] in it })
        assertThrows(IOException::class.java) { get(entry) }
    }
}
