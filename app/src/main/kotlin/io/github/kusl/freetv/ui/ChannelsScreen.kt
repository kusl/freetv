package io.github.kusl.freetv.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.kusl.freetv.AppContainer
import io.github.kusl.freetv.R
import io.github.kusl.freetv.catalog.categoryTitles
import io.github.kusl.freetv.playlist.Channel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelsScreen(
    container: AppContainer,
    key: ChannelsKey,
    onBack: () -> Unit,
    onOpenChannel: (List<Channel>, Channel) -> Unit,
) {
    val item = key.kind.find(key.code) ?: return
    val model = viewModel { ChannelsViewModel(item, container.playlists, container.library) }
    val state by model.state.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(item.title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconAction(R.drawable.ic_arrow_left, R.string.navigate_up, onBack) },
                actions = {
                    CastButton(container.castAvailable)
                    IconAction(R.drawable.ic_refresh, R.string.refresh, model::refresh, enabled = !state.loading)
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            SearchField(
                query = state.query,
                hint = R.string.search_channel,
                onChange = model::search,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            CategoryFilters(state, model)
            if (state.fromCache) {
                Text(
                    stringResource(R.string.list_saved_copy),
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            PullToRefreshBox(
                isRefreshing = state.loading && state.total > 0,
                onRefresh = model::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    state.rows.isNotEmpty() -> ChannelGrid(state.rows, favorites, model::toggleFavorite) { channel ->
                        onOpenChannel(state.rows.map(ChannelRow::channel), channel)
                    }
                    state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    state.total > 0 -> Message(
                        icon = R.drawable.ic_search,
                        title = stringResource(R.string.list_no_results),
                        action = stringResource(R.string.list_reset),
                        onAction = model::clearFilters,
                    )
                    state.offline -> Message(
                        icon = R.drawable.ic_offline,
                        title = stringResource(R.string.list_unavailable),
                        text = stringResource(R.string.list_no_internet_message),
                        action = stringResource(R.string.retry),
                        onAction = model::refresh,
                    )
                    else -> Message(
                        icon = R.drawable.ic_tv,
                        title = stringResource(R.string.list_no_channels),
                        text = stringResource(R.string.list_no_channels_message),
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryFilters(state: ChannelsState, model: ChannelsViewModel) {
    if (state.categories.size < 2) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(state.categories, key = ChannelCategory::id) { category ->
            FilterChip(
                selected = category.id in state.selected,
                onClick = { model.toggleCategory(category.id) },
                label = { Text(categoryName(category)) },
            )
        }
    }
}

@Composable
private fun ChannelGrid(
    rows: List<ChannelRow>,
    favorites: Set<String>,
    onFavorite: (Channel) -> Unit,
    onOpen: (Channel) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(320.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        itemsIndexed(rows) { _, row ->
            val channel = row.channel
            val favorite = channel.url in favorites
            ListItem(
                onClick = { onOpen(channel) },
                leadingContent = { ChannelLogo(channel.logo, 56.dp) },
                content = { Text(row.label.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                supportingContent = { ChannelBadges(row) },
                trailingContent = {
                    if (favorite) {
                        IconAction(R.drawable.ic_favorite_filled, R.string.remove_favorite, { onFavorite(channel) })
                    } else {
                        IconAction(R.drawable.ic_favorite, R.string.add_favorite, { onFavorite(channel) })
                    }
                },
            )
        }
    }
}

@Composable
private fun ChannelBadges(row: ChannelRow) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val colors = MaterialTheme.colorScheme
        row.label.resolution?.let { Badge(it, colors.primaryContainer) }
        row.categories.forEach { Badge(categoryName(it), colors.secondaryContainer) }
        if (row.label.geoBlocked) Badge(R.string.channel_geo_blocked, colors.errorContainer)
        if (row.label.notAlwaysOn) Badge(R.string.channel_not_always_on, colors.tertiaryContainer)
        if (row.channel.provider != "iptv-org") Badge(R.string.channel_unverified, colors.surfaceVariant)
    }
}

@Composable
private fun Badge(@StringRes text: Int, color: Color) = Badge(stringResource(text), color)

@Composable
private fun Badge(text: String, color: Color) {
    Surface(color = color, shape = RoundedCornerShape(6.dp)) {
        Text(
            text,
            Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

@Composable
private fun categoryName(category: ChannelCategory): String =
    categoryTitles[category.id]?.let { stringResource(it) } ?: category.name
