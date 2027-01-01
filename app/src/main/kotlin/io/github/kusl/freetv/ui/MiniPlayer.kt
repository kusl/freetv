package io.github.kusl.freetv.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import io.github.kusl.freetv.R
import io.github.kusl.freetv.playback.CastStatus
import io.github.kusl.freetv.playback.QueueState
import io.github.kusl.freetv.playlist.channelLabel

@Composable
fun MiniPlayer(
    player: Player,
    state: PlayerState,
    queue: QueueState,
    status: CastStatus,
    onOpen: () -> Unit,
) {
    val channel = queue.current ?: return
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        ListItem(
            onClick = onOpen,
            modifier = Modifier.navigationBarsPadding(),
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = { ChannelLogo(channel.logo, 48.dp) },
            content = {
                Text(channelLabel(channel.name).title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            supportingContent = { Text(castText(status), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingContent = {
                Row {
                    IconAction(R.drawable.ic_skip_previous, R.string.previous_channel, player::seekToPrevious)
                    PlayPauseAction(player, state)
                    IconAction(R.drawable.ic_skip_next, R.string.next_channel, player::seekToNext)
                }
            },
        )
    }
}

@Composable
fun PlayPauseAction(player: Player, state: PlayerState, modifier: Modifier = Modifier) {
    if (state.playWhenReady) {
        IconAction(R.drawable.ic_pause, R.string.pause, player::pause, modifier)
    } else {
        IconAction(R.drawable.ic_play, R.string.play, player::play, modifier)
    }
}
