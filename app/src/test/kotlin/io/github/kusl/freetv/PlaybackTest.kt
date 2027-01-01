package io.github.kusl.freetv

import android.content.Context
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.cast.MediaError
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.kusl.freetv.playback.CastProblem
import io.github.kusl.freetv.playback.CastRoute
import io.github.kusl.freetv.playback.CastRouter
import io.github.kusl.freetv.playback.CastStatus
import io.github.kusl.freetv.playback.PlaybackQueue
import io.github.kusl.freetv.playback.QueuePlayer
import io.github.kusl.freetv.playback.RelayMemory
import io.github.kusl.freetv.playback.channel
import io.github.kusl.freetv.playback.toMediaItem
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.relay.RelayServer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetAddress

@UnstableApi
@RunWith(RobolectricTestRunner::class)
class PlaybackTest {
    private val direct = Channel("Direct", "https://example.com/direct.m3u8")
    private val guarded = Channel("Guarded", "https://example.com/guarded.m3u8", headers = mapOf("Referer" to "https://a.b/"))
    private val status = MutableStateFlow(CastStatus())
    private val reloaded = mutableListOf<Channel>()
    private val memory = object : RelayMemory {
        override fun needsRelay(url: String) = false
        override fun remember(url: String) = Unit
    }

    private fun TestScope.router(
        alwaysRelay: Boolean = false,
        network: Boolean = true,
        allowed: Boolean = true,
    ) = CastRouter(
        context = ApplicationProvider.getApplicationContext<Context>(),
        client = OkHttpClient(),
        memory = memory,
        status = status,
        scope = backgroundScope,
        alwaysRelay = { alwaysRelay },
        reload = reloaded::add,
        createRelay = {
            if (network) RelayServer(OkHttpClient(), InetAddress.getLoopbackAddress()) {} else null
        },
        isRelayAllowed = { allowed },
    )

    private fun CastRouter.urlFor(channel: Channel) = toMediaQueueItem(channel.toMediaItem()).media?.contentUrl

    private fun loadFailed() = MediaError.Builder().setType(MediaError.ERROR_TYPE_LOAD_FAILED).build()

    @Test
    fun castsDirectlyWhenTheTvCanLoadTheStream() = runTest {
        val router = router()
        assertEquals(direct.url, router.urlFor(direct))
        assertEquals(CastRoute.Direct, status.value.route)
        router.close()
    }

    @Test
    fun relaysStreamsThatNeedHeaders() = runTest {
        val router = router()
        assertTrue(router.urlFor(guarded).orEmpty().startsWith("http://127.0.0.1:"))
        assertEquals(CastRoute.Relay, status.value.route)
        router.close()
    }

    @Test
    fun retriesThroughThePhoneOnceThenReportsTheProblem() = runTest {
        val router = router()
        router.urlFor(direct)
        router.onMediaError(loadFailed())
        assertEquals(listOf(direct), reloaded)
        assertNotEquals(direct.url, router.urlFor(direct))
        router.onMediaError(loadFailed())
        assertEquals(1, reloaded.size)
        assertEquals(CastStatus(CastRoute.Relay, CastProblem.PhoneUnreachable), status.value)
        router.close()
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun retriesWhenTheTvNeverStartsPlaying() = runTest {
        val router = router()
        router.urlFor(direct)
        advanceTimeBy(26_000)
        assertEquals(listOf(direct), reloaded)
        router.close()
    }

    @Test
    fun explainsWhyTheRelayIsUnavailable() = runTest {
        val router = router(alwaysRelay = true, network = false)
        assertEquals(direct.url, router.urlFor(direct))
        assertEquals(CastProblem.NoLocalNetwork, status.value.problem)
        router.close()
    }

    @Test
    fun asksForAccessToTheLocalNetwork() = runTest {
        val router = router(alwaysRelay = true, allowed = false)
        assertEquals(direct.url, router.urlFor(direct))
        assertEquals(CastProblem.PermissionNeeded, status.value.problem)
        router.close()
    }

    @Test
    fun selectsAnAlternativeOutsideTheList() {
        val opened = mutableListOf<Channel>()
        val queue = PlaybackQueue(opened::add)
        queue.set(listOf(direct, guarded), guarded)
        queue.select(direct)
        assertEquals(0, queue.state.value.index)
        val other = Channel("Other", "https://example.com/other.m3u8")
        queue.select(other)
        assertEquals(listOf(other, guarded), queue.state.value.channels)
        assertEquals(listOf(guarded, direct, other), opened)
    }

    @Test
    fun channelsSurviveTheTripToTheReceiver() = runTest {
        val router = router()
        assertEquals(guarded, router.toMediaItem(router.toMediaQueueItem(guarded.toMediaItem())).channel)
        router.close()
    }

    @Test
    fun nextAndPreviousMoveThroughTheList() {
        val queue = PlaybackQueue()
        val web = Channel("Web", "https://youtu.be/abc")
        queue.set(listOf(direct, web, guarded), direct)
        val opened = mutableListOf<Channel>()
        val player = QueuePlayer(IdlePlayer(), queue, opened::add)
        player.seekToNext()
        player.seekToNext()
        player.seekToPrevious()
        assertEquals(listOf(guarded, direct, guarded), opened)
    }

    private class IdlePlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(listOf(MediaItemData.Builder("one").setMediaItem(MediaItem.EMPTY).build()))
            .build()

        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            check(mediaItemIndex != C.INDEX_UNSET)
            return Futures.immediateVoidFuture()
        }
    }
}
