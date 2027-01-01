package io.github.kusl.freetv

import io.github.kusl.freetv.playlist.PlaylistRepository
import io.github.kusl.freetv.playlist.PlaylistSource
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Cache
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaylistRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val server = MockWebServer()
    private lateinit var repository: PlaylistRepository
    private val source get() = PlaylistSource("test", server.url("/list.m3u").toString())

    @Before
    fun start() {
        server.start()
        repository = PlaylistRepository(OkHttpClient.Builder().cache(Cache(folder.newFolder(), 1_000_000)).build())
    }

    @After
    fun stop() = server.close()

    @Test
    fun fallsBackToTheSavedCopy() = runTest {
        server.enqueue(MockResponse(body = "#EXTINF:-1,One\nhttps://example.com/one.m3u8"))
        server.enqueue(MockResponse(code = 503))
        assertFalse(repository.load(listOf(source)).fromCache)
        val second = repository.load(listOf(source), refresh = true)
        assertTrue(second.fromCache)
        assertEquals(0, second.failed)
        assertEquals("One", second.channels.single().name)
    }

    @Test
    fun keepsWorkingWhenOneSourceFails() = runTest {
        server.enqueue(MockResponse(code = 404))
        val missing = repository.load(listOf(source))
        assertEquals(1, missing.failed)
        assertTrue(missing.channels.isEmpty())
    }
}
