package io.github.kusl.freetv.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.cast.Cast
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.RemoteCastPlayer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.kusl.freetv.AppContainer
import io.github.kusl.freetv.FreeTvApplication
import io.github.kusl.freetv.log.AppLog
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.relay.RelayServer
import io.github.kusl.freetv.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val scope: CoroutineScope = MainScope()
    private val container: AppContainer get() = (application as FreeTvApplication).container
    private var router: CastRouter? = null
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val local = ExoPlayer.Builder(this, ChannelMediaSourceFactory(this, container.streamClient))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        local.addAnalyticsListener(PlaybackLogger())
        local.addAnalyticsListener(sessionLogger())
        local.addListener(
            PlaybackSupervisor(local, scope, container.connectivity.online, container.problem, container::recordResult),
        )
        val player = QueuePlayer(if (container.castAvailable) castPlayer(local) else local, container.queue, ::open)
        val activity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).setAction(MainActivity.SHOW_PLAYER),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setCallback(ChannelCallback())
            .setSessionActivity(activity)
            .build()
    }

    private fun castPlayer(local: ExoPlayer): Player {
        val cast = Cast.getSingletonInstance(this)
        val castRouter = CastRouter(
            context = this,
            client = container.streamClient,
            memory = container.relayMemory,
            status = container.castStatus,
            scope = scope,
            alwaysRelay = { container.settings.value.alwaysRelay },
            reload = ::open,
            createRelay = {
                LocalNetwork.address()?.let { RelayServer(container.streamClient, it) { line -> AppLog.info("Relay", line) } }
            },
        )
        router = castRouter
        val remote = RemoteCastPlayer.Builder(this).setMediaItemConverter(castRouter).build()
        val player = CastPlayer.Builder(this).setLocalPlayer(local).setRemotePlayer(remote).build()
        cast.addSessionManagerListener(castRouter)
        castRouter.attach(cast.currentCastSession)
        return player
    }

    private fun open(channel: Channel) {
        val player = session?.player ?: return
        player.setMediaItem(channel.toMediaItem())
        player.prepare()
        player.play()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (session?.player?.deviceInfo?.playbackType != DeviceInfo.PLAYBACK_TYPE_REMOTE) pauseAllPlayersAndStopSelf()
    }

    override fun onDestroy() {
        router?.let {
            Cast.getSingletonInstance(this).removeSessionManagerListener(it)
            it.close()
        }
        router = null
        session?.run {
            player.release()
            release()
        }
        session = null
        scope.cancel()
        container.problem.value = null
        super.onDestroy()
    }

    private class ChannelCallback : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { item -> item.channel?.toMediaItem() ?: item })
    }
}
