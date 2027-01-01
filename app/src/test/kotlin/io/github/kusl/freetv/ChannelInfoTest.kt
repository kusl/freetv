package io.github.kusl.freetv

import io.github.kusl.freetv.playlist.AlternativeStreams
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.ChannelInfoRepository
import io.github.kusl.freetv.playlist.PlaylistRepository
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChannelInfoTest {
    private val server = MockWebServer()
    private val channel = Channel("One", "https://example.com/1", id = "One.us@HD")

    private fun repository() = ChannelInfoRepository(OkHttpClient(), server.url("/channels").toString())

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    @Test
    fun readsDetailsOncePerCountry() = runTest {
        server.enqueue(MockResponse(body = """{"One.us":{"name":"One","owners":["Owner"],"later":1},"Two.us":{}}"""))
        val repository = repository()
        assertEquals(listOf("Owner"), repository.find(channel)?.owners)
        assertEquals("", repository.find(channel.copy(id = "Two.us"))?.website)
        assertNull(repository.find(channel.copy(id = "Three.us")))
        assertEquals("/channels/us.json", server.takeRequest().url.encodedPath)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun managesWithoutDetails() = runTest {
        assertNull(repository().find(channel.copy(id = "")))
        listOf(MockResponse(code = 404), MockResponse(body = "<html>"), MockResponse(body = "[]")).forEach {
            server.enqueue(it)
            assertNull(repository().find(channel))
        }
    }

    @Test
    fun findsAStreamThatHasNotFailed() = runTest {
        server.enqueue(MockResponse(body = "#EXTINF:-1 tvg-id=\"One.us@SD\",One\nhttps://example.com/3"))
        val alternatives = AlternativeStreams(PlaylistRepository(OkHttpClient()))
        val listed = channel.copy(playlist = server.url("/us.m3u").toString())
        val nearby = listed.copy(url = "https://example.com/2")
        assertEquals(nearby, alternatives.find(listed, listOf(listed, nearby)))
        alternatives.record(nearby, playable = false)
        assertEquals("https://example.com/3", alternatives.find(listed, listOf(listed, nearby))?.url)
        assertNull(alternatives.find(channel, listOf(channel)))
    }
}
