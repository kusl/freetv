package io.github.kusl.freetv.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.kusl.freetv.log.AppLog
import io.github.kusl.freetv.playlist.Channel
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@UnstableApi
internal class PlaybackSupervisor(
    private val player: Player,
    private val scope: CoroutineScope,
    private val online: StateFlow<Boolean>,
    private val problem: MutableStateFlow<PlaybackProblem?>,
    private val onResult: (Channel, PlaybackProblem?) -> Unit,
) : Player.Listener {
    private var recovery: Job? = null
    private var settling: Job? = null
    private var attempts = 0
    private var hasPlayed = false
    private var hlsItem: MediaItem? = null

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (mediaItem != null && mediaItem == hlsItem) return
        recovery?.cancel()
        settling?.cancel()
        attempts = 0
        hasPlayed = false
        hlsItem = null
        problem.value = null
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_READY) return
        recovery?.cancel()
        hasPlayed = true
        problem.value = null
        player.currentMediaItem?.channel?.let { onResult(it, null) }
        settling?.cancel()
        settling = scope.launch {
            delay(SETTLE_TIME)
            attempts = 0
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        val item = player.currentMediaItem ?: return
        val found = problemOf(error, online.value)
        recovery?.cancel()
        settling?.cancel()
        when {
            found == PlaybackProblem.Offline -> {
                report(item, found)
                recovery = scope.launch {
                    online.first { it }
                    AppLog.info("Player", "Back online, trying again")
                    prepareAgain()
                }
            }
            error.errorCode in unknownContainers && item.localConfiguration?.mimeType == null -> {
                AppLog.info("Player", "Trying the stream as HLS")
                recovery = scope.launch {
                    val next = item.buildUpon().setMimeType(MimeTypes.APPLICATION_M3U8).build()
                    hlsItem = next
                    player.setMediaItem(next)
                    player.prepare()
                }
            }
            hasPlayed && found !in permanentProblems && attempts < delays.size -> {
                val wait = if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    Duration.ZERO
                } else {
                    delays[attempts]
                }
                attempts++
                AppLog.info("Player", "Reconnecting in $wait, attempt $attempts of ${delays.size}")
                recovery = scope.launch {
                    delay(wait)
                    prepareAgain()
                }
            }
            else -> report(item, found)
        }
    }

    private fun prepareAgain() {
        if (player.isCurrentMediaItemLive) player.seekToDefaultPosition()
        player.prepare()
    }

    private fun report(item: MediaItem, found: PlaybackProblem) {
        problem.value = found
        val channel = item.channel ?: return
        AppLog.warn("Player", "Gave up on ${channel.name}: $found")
        onResult(channel, found)
    }

    private companion object {
        val SETTLE_TIME = 30.seconds
        val delays = listOf(1.seconds, 3.seconds, 8.seconds)
        val permanentProblems = setOf(PlaybackProblem.Unsupported, PlaybackProblem.Protected)
        val unknownContainers = setOf(
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        )
    }
}
