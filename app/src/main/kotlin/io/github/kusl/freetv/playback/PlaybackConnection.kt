package io.github.kusl.freetv.playback

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.DeviceInfo
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.kusl.freetv.log.AppLog
import io.github.kusl.freetv.playlist.Channel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import java.util.concurrent.ExecutionException

class PlaybackConnection(
    private val context: Context,
    private val queue: PlaybackQueue,
    private val scope: CoroutineScope,
) {
    private val mutable = MutableStateFlow<MediaController?>(null)
    val controller: StateFlow<MediaController?> = mutable
    private var connecting: Job? = null
    private var opening: Job? = null
    private var resumeOnReturn = false

    fun connect() {
        connecting?.cancel()
        connecting = scope.launch {
            val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            try {
                val player = future.await()
                mutable.value = player
                if (resumeOnReturn && player.mediaItemCount > 0) {
                    if (player.isCurrentMediaItemLive) player.seekToDefaultPosition()
                    player.play()
                }
                resumeOnReturn = false
            } catch (error: CancellationException) {
                MediaController.releaseFuture(future)
                throw error
            } catch (error: ExecutionException) {
                AppLog.error("Player", "Cannot connect to the playback service", error)
            } catch (error: SecurityException) {
                AppLog.error("Player", "The playback service refused the connection", error)
            }
        }
    }

    fun disconnect(keepPlaying: Boolean) {
        connecting?.cancel()
        mutable.value?.let { player ->
            val local = player.deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_LOCAL
            resumeOnReturn = local && !keepPlaying && player.playWhenReady
            if (resumeOnReturn) player.pause()
        }
        mutable.value?.release()
        mutable.value = null
    }

    fun play(channels: List<Channel>, selected: Channel) {
        queue.set(channels, selected)
        reload()
    }

    fun switchTo(channel: Channel) {
        queue.select(channel)
        reload()
    }

    fun reload() {
        opening?.cancel()
        val channel = queue.state.value.current ?: return
        opening = scope.launch {
            controller.filterNotNull().first().run {
                setMediaItem(channel.toMediaItem())
                prepare()
                play()
            }
        }
    }

    fun stop() {
        opening?.cancel()
        controller.value?.run {
            stop()
            clearMediaItems()
        }
    }
}
