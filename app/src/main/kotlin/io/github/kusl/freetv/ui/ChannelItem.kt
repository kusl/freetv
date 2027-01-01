package io.github.kusl.freetv.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kusl.freetv.R
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.channelLabel

@Composable
fun ChannelItem(
    channel: Channel,
    favorite: Boolean,
    onOpen: () -> Unit,
    onDetails: () -> Unit,
    onFavorite: () -> Unit,
    title: String = channelLabel(channel.name).title,
    supporting: (@Composable () -> Unit)? = null,
) {
    ListItem(
        onClick = onOpen,
        onLongClick = onDetails,
        leadingContent = { ChannelLogo(channel.logo, 56.dp) },
        content = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = supporting,
        trailingContent = {
            Row {
                IconAction(R.drawable.ic_info, R.string.details, onDetails)
                FavoriteAction(favorite, onFavorite)
            }
        },
    )
}

@Composable
fun FavoriteAction(favorite: Boolean, onClick: () -> Unit) {
    if (favorite) {
        IconAction(R.drawable.ic_favorite_filled, R.string.remove_favorite, onClick)
    } else {
        IconAction(R.drawable.ic_favorite, R.string.add_favorite, onClick)
    }
}

@Composable
fun BadgeRow(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

@Composable
fun Badge(@StringRes text: Int, color: Color) = Badge(stringResource(text), color)

@Composable
fun Badge(text: String, color: Color) {
    Surface(color = color, shape = RoundedCornerShape(6.dp)) {
        Text(
            text,
            Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}
