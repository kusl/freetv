package io.github.kusl.freetv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.DeviceInfo
import androidx.media3.common.Player

data class PlayerState(
    val playing: Boolean = false,
    val playWhenReady: Boolean = false,
    val buffering: Boolean = false,
    val failed: Boolean = false,
    val ended: Boolean = false,
    val remote: Boolean = false,
    val hasMedia: Boolean = false,
    val live: Boolean = false,
    val seekable: Boolean = false,
    val volume: Int = 0,
    val maxVolume: Int = 0,
    val revision: Int = 0,
)

@Composable
fun rememberPlayerState(player: Player?): PlayerState {
    var state by remember(player) { mutableStateOf(player.snapshot(0)) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                state = player.snapshot(state.revision + 1)
            }
        }
        player?.addListener(listener)
        state = player.snapshot(state.revision + 1)
        onDispose { player?.removeListener(listener) }
    }
    return state
}

private fun Player?.snapshot(revision: Int): PlayerState {
    if (this == null) return PlayerState(buffering = true, revision = revision)
    return PlayerState(
        playing = isPlaying,
        playWhenReady = playWhenReady,
        buffering = playbackState == Player.STATE_BUFFERING,
        failed = playerError != null,
        ended = playbackState == Player.STATE_ENDED,
        remote = deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE,
        hasMedia = mediaItemCount > 0,
        live = isCurrentMediaItemLive,
        seekable = isCurrentMediaItemSeekable && !isCurrentMediaItemDynamic,
        volume = deviceVolume,
        maxVolume = deviceInfo.maxVolume,
        revision = revision,
    )
}
