package io.github.kusl.freetv

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import io.github.kusl.freetv.playback.PlaybackProblem
import io.github.kusl.freetv.playback.PlaybackSupervisor
import io.github.kusl.freetv.playback.problemOf
import io.github.kusl.freetv.playback.toMediaItem
import io.github.kusl.freetv.playlist.Channel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.lang.reflect.Proxy
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

@UnstableApi
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SupervisorTest {
    private val online = MutableStateFlow(true)
    private val problem = MutableStateFlow<PlaybackProblem?>(null)
    private val results = mutableListOf<PlaybackProblem?>()
    private val calls = mutableListOf<String>()
    private var item = Channel("One", "https://example.com/live").toMediaItem()
    private lateinit var supervisor: PlaybackSupervisor

    private val player = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Player::class.java)) { _, method, arguments ->
        when (method.name) {
            "getCurrentMediaItem" -> item
            "isCurrentMediaItemLive" -> true
            "setMediaItem" -> {
                item = arguments[0] as MediaItem
                supervisor.onMediaItemTransition(item, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
                calls += "set"
                null
            }
            else -> {
                calls += method.name
                null
            }
        }
    } as Player

    private fun TestScope.start() {
        supervisor = PlaybackSupervisor(player, backgroundScope, online, problem) { _, result -> results += result }
    }

    private fun failure(code: Int, cause: Throwable? = null) = PlaybackException("failed", cause, code)

    private fun status(code: Int) = failure(
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        InvalidResponseCodeException(code, "", null, emptyMap(), DataSpec(Uri.EMPTY), ByteArray(0)),
    )

    @Test
    fun namesTheReason() {
        val network = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
        mapOf(
            status(404) to PlaybackProblem.Gone,
            status(403) to PlaybackProblem.Refused,
            status(503) to PlaybackProblem.ServerError,
            failure(network, IOException(UnknownHostException())) to PlaybackProblem.Unreachable,
            failure(network, SocketTimeoutException()) to PlaybackProblem.TimedOut,
            failure(network, SSLHandshakeException("")) to PlaybackProblem.Insecure,
            failure(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED) to PlaybackProblem.Unsupported,
            failure(PlaybackException.ERROR_CODE_DRM_SCHEME_UNSUPPORTED) to PlaybackProblem.Protected,
            failure(PlaybackException.ERROR_CODE_UNSPECIFIED) to PlaybackProblem.Unknown,
        ).forEach { (error, expected) -> assertEquals(expected, problemOf(error, online = true)) }
        assertEquals(PlaybackProblem.Offline, problemOf(failure(network, UnknownHostException()), online = false))
    }

    @Test
    fun reportsStreamsThatNeverStart() = runTest {
        start()
        supervisor.onPlayerError(status(404))
        assertEquals(PlaybackProblem.Gone, problem.value)
        assertEquals(listOf<PlaybackProblem?>(PlaybackProblem.Gone), results)
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun reconnectsThreeTimesAfterPlaybackStarted() = runTest {
        start()
        supervisor.onPlaybackStateChanged(Player.STATE_READY)
        repeat(3) {
            supervisor.onPlayerError(status(503))
            assertNull(problem.value)
            advanceTimeBy(9_000)
        }
        assertEquals(3, calls.count { it == "prepare" })
        supervisor.onPlayerError(status(503))
        assertEquals(PlaybackProblem.ServerError, problem.value)
    }

    @Test
    fun waitsForTheConnectionToReturn() = runTest {
        start()
        online.value = false
        supervisor.onPlayerError(failure(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        runCurrent()
        assertEquals(PlaybackProblem.Offline, problem.value)
        assertEquals(emptyList<String>(), calls)
        online.value = true
        runCurrent()
        assertEquals(listOf("seekToDefaultPosition", "prepare"), calls)
    }

    @Test
    fun triesAddressesWithoutAnExtensionAsHlsOnce() = runTest {
        start()
        val unsupported = failure(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)
        supervisor.onPlayerError(unsupported)
        runCurrent()
        assertEquals(MimeTypes.APPLICATION_M3U8, item.localConfiguration?.mimeType)
        assertEquals(listOf("set", "prepare"), calls)
        assertNull(problem.value)
        supervisor.onPlayerError(unsupported)
        assertEquals(PlaybackProblem.Unsupported, problem.value)
    }
}
