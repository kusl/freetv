package io.github.kusl.freetv.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kusl.freetv.catalog.Catalog
import io.github.kusl.freetv.catalog.CatalogItem
import io.github.kusl.freetv.catalog.CatalogKind
import io.github.kusl.freetv.data.LibraryRepository
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.ChannelLabel
import io.github.kusl.freetv.playlist.PlaylistRepository
import io.github.kusl.freetv.playlist.channelLabel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class ChannelCategory(val id: String, val name: String)

data class ChannelRow(
    val channel: Channel,
    val label: ChannelLabel,
    val categories: List<ChannelCategory>,
    val searchKey: String,
)

data class ChannelsState(
    val loading: Boolean = true,
    val rows: List<ChannelRow> = emptyList(),
    val total: Int = 0,
    val categories: List<ChannelCategory> = emptyList(),
    val selected: Set<String> = emptySet(),
    val query: String = "",
    val offline: Boolean = false,
    val fromCache: Boolean = false,
)

class ChannelsViewModel(
    private val item: CatalogItem,
    private val catalog: Catalog,
    private val playlists: PlaylistRepository,
    private val library: LibraryRepository,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private data class Loaded(
        val loading: Boolean = true,
        val rows: List<ChannelRow> = emptyList(),
        val offline: Boolean = false,
        val fromCache: Boolean = false,
    )

    private val loaded = MutableStateFlow(Loaded())
    private val query = MutableStateFlow("")
    private val selected = MutableStateFlow(emptySet<String>())

    val state: StateFlow<ChannelsState> = combine(loaded, query, selected) { loaded, query, selected ->
        val term = searchKey(query)
        ChannelsState(
            loading = loaded.loading,
            rows = loaded.rows.filter { row ->
                term in row.searchKey && (selected.isEmpty() || row.categories.any { it.id in selected })
            },
            total = loaded.rows.size,
            categories = loaded.rows.flatMap(ChannelRow::categories).distinctBy(ChannelCategory::id)
                .sortedWith(compareBy({ !catalog.isCategory(it.id) }, ChannelCategory::id)),
            selected = selected,
            query = query,
            offline = loaded.offline,
            fromCache = loaded.fromCache,
        )
    }.flowOn(dispatcher).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChannelsState())

    val favorites: StateFlow<Set<String>> = library.favorites
        .map { channels -> channels.mapTo(mutableSetOf(), Channel::url) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val failures: StateFlow<Set<String>> = library.recentFailures
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    init {
        load(refresh = false)
    }

    fun refresh() = load(refresh = true)

    fun search(text: String) {
        query.value = text
    }

    fun toggleCategory(id: String) = selected.update { if (id in it) it - id else it + id }

    fun clearFilters() {
        query.value = ""
        selected.value = emptySet()
    }

    fun toggleFavorite(channel: Channel) {
        viewModelScope.launch {
            if (channel.url in favorites.value) library.removeFavorite(channel) else library.addFavorite(channel)
        }
    }

    private fun load(refresh: Boolean) {
        loaded.update { it.copy(loading = true) }
        viewModelScope.launch {
            val sources = item.playlists
            val result = playlists.load(sources, refresh)
            loaded.value = Loaded(
                loading = false,
                rows = result.channels.map(::row),
                offline = result.failed == sources.size,
                fromCache = result.fromCache,
            )
            if (!result.fromCache) library.refreshFavorites(result.channels)
        }
    }

    private fun row(channel: Channel): ChannelRow {
        val fallback = item.code.takeIf { item.kind == CatalogKind.Category && it != "undefined" }
        val label = channelLabel(channel.name)
        return ChannelRow(
            channel = channel,
            label = label,
            categories = channel.categories.takeIf { catalog.hasCategories(channel.provider) }.orEmpty()
                .ifEmpty { listOfNotNull(fallback) }
                .map { ChannelCategory(it.lowercase(Locale.ROOT), it) }
                .distinctBy(ChannelCategory::id),
            searchKey = searchKey(label.title),
        )
    }
}
