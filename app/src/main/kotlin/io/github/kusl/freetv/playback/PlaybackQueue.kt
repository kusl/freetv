package io.github.kusl.freetv.playback

import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.webPlaybackUrl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class QueueState(val channels: List<Channel> = emptyList(), val index: Int = 0) {
    val current: Channel? get() = channels.getOrNull(index)
}

class PlaybackQueue {
    private val mutable = MutableStateFlow(QueueState())
    val state: StateFlow<QueueState> = mutable

    fun set(channels: List<Channel>, selected: Channel) {
        val playable = channels.filter { it == selected || webPlaybackUrl(it.url) == null }
        mutable.value = QueueState(playable, playable.indexOf(selected).coerceAtLeast(0))
    }

    fun move(step: Int): Channel? {
        val state = mutable.value
        if (state.channels.size < 2) return null
        val next = state.copy(index = Math.floorMod(state.index + step, state.channels.size))
        mutable.value = next
        return next.current
    }
}
