package io.github.kusl.freetv.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.kusl.freetv.AppContainer
import io.github.kusl.freetv.R
import io.github.kusl.freetv.catalog.Catalog
import io.github.kusl.freetv.catalog.CatalogKind
import io.github.kusl.freetv.playlist.Channel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelsScreen(
    container: AppContainer,
    key: ChannelsKey,
    onBack: () -> Unit,
    onOpenChannel: (List<Channel>, Channel) -> Unit,
) {
    val item = container.catalog.find(key.kind, key.code, LocalResources.current)
    LaunchedEffect(item == null) { if (item == null) onBack() }
    if (item == null) return
    val model = viewModel { ChannelsViewModel(item, container.catalog, container.playlists, container.library) }
    val state by model.state.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    val failures by model.failures.collectAsStateWithLifecycle()
    var details by remember { mutableStateOf<Channel?>(null) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
            CategoryFilters(state, container.catalog, model)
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
                    state.rows.isNotEmpty() -> ChannelGrid(
                        rows = state.rows,
                        catalog = container.catalog,
                        favorites = favorites,
                        failures = failures,
                        onFavorite = model::toggleFavorite,
                        onDetails = { details = it },
                        onOpen = { onOpenChannel(state.rows.map(ChannelRow::channel), it) },
                    )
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
    details?.let { channel ->
        ChannelDetailsSheet(
            container = container,
            channel = channel,
            onDismiss = { details = null },
            onPlay = {
                details = null
                onOpenChannel(state.rows.map(ChannelRow::channel), channel)
            },
        )
    }
}

@Composable
private fun CategoryFilters(state: ChannelsState, catalog: Catalog, model: ChannelsViewModel) {
    if (state.categories.size < 2) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(state.categories, key = ChannelCategory::id) { category ->
            FilterChip(
                selected = category.id in state.selected,
                onClick = { model.toggleCategory(category.id) },
                label = { Text(categoryName(category, catalog)) },
            )
        }
    }
}

@Composable
private fun ChannelGrid(
    rows: List<ChannelRow>,
    catalog: Catalog,
    favorites: Set<String>,
    failures: Set<String>,
    onFavorite: (Channel) -> Unit,
    onDetails: (Channel) -> Unit,
    onOpen: (Channel) -> Unit,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(320.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        itemsIndexed(rows) { _, row ->
            ChannelItem(
                channel = row.channel,
                favorite = row.channel.url in favorites,
                onOpen = { onOpen(row.channel) },
                onDetails = { onDetails(row.channel) },
                onFavorite = { onFavorite(row.channel) },
                title = row.label.title,
                supporting = { ChannelBadges(row, catalog, failed = row.channel.url in failures) },
            )
        }
    }
}

@Composable
private fun ChannelBadges(row: ChannelRow, catalog: Catalog, failed: Boolean) {
    BadgeRow {
        val colors = MaterialTheme.colorScheme
        if (failed) Badge(R.string.channel_did_not_play, colors.errorContainer)
        row.label.resolution?.let { Badge(it, colors.primaryContainer) }
        row.categories.forEach { Badge(categoryName(it, catalog), colors.secondaryContainer) }
        if (row.label.geoBlocked) Badge(R.string.channel_geo_blocked, colors.errorContainer)
        if (row.label.notAlwaysOn) Badge(R.string.channel_not_always_on, colors.tertiaryContainer)
        if (!catalog.isVerified(row.channel.provider)) Badge(R.string.channel_unverified, colors.surfaceVariant)
    }
}

@Composable
private fun categoryName(category: ChannelCategory, catalog: Catalog): String {
    val resources = LocalResources.current
    return if (catalog.isCategory(category.id)) {
        catalog.title(CatalogKind.Category, category.id, resources)
    } else {
        category.name
    }
}
