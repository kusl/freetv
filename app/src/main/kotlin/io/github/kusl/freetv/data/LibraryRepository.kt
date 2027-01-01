package io.github.kusl.freetv.data

import io.github.kusl.freetv.log.AppLog
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.channelIdPattern
import io.github.kusl.freetv.playlist.isHeaderValue
import io.github.kusl.freetv.playlist.manifestMimeType
import io.github.kusl.freetv.playlist.webPlaybackUrl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class WatchedChannel(val channel: Channel, val playedAt: Long, val problem: String?)

class LibraryRepository(private val dao: LibraryDao) {
    val favorites: Flow<List<Channel>> = dao.favorites().map { rows -> rows.map { it.toChannel() } }
    val recent: Flow<List<WatchedChannel>> = dao.recentChannels().map { rows -> rows.map { it.toWatched() } }
    val recentFailures: Flow<Set<String>> = recent.map { rows ->
        val oldest = System.currentTimeMillis() - FAILURE_MEMORY_MS
        rows.filter { it.problem != null && it.playedAt > oldest }.mapTo(mutableSetOf()) { it.channel.url }
    }
    val customLinks: Flow<List<CustomLink>> = dao.customLinks()

    suspend fun addFavorite(channel: Channel) =
        dao.addFavorites(listOf(channel.toFavorite(System.currentTimeMillis())))

    suspend fun removeFavorite(channel: Channel) = dao.removeFavorite(channel.url)

    suspend fun clearFavorites() = dao.clearFavorites()

    suspend fun refreshFavorites(channels: List<Channel>) {
        val playlists = channels.groupBy(Channel::playlist)
        val saved = favorites.first()
        val taken = saved.mapTo(mutableSetOf(), Channel::url)
        saved.forEach { favorite ->
            val listed = playlists[favorite.playlist] ?: return@forEach
            val latest = listed.firstOrNull { it.url == favorite.url }
                ?: listed.firstOrNull { favorite.id.isNotEmpty() && it.id == favorite.id && it.url !in taken }
                ?: return@forEach
            if (latest.url != favorite.url) {
                AppLog.info("Library", "${favorite.name} moved to a new address")
                taken += latest.url
            }
            val row = latest.toFavorite(0)
            if (row != favorite.toFavorite(0).copy(name = row.name)) {
                dao.refreshFavorite(favorite.url, row.url, row.logo, row.headers, row.mimeType, row.channelId)
            }
        }
    }

    suspend fun addRecent(channel: Channel) {
        dao.saveRecentChannel(channel.toRecent(System.currentTimeMillis()))
        dao.trimRecentChannels()
    }

    suspend fun setProblem(channel: Channel, problem: String?) = dao.setProblem(channel.url, problem)

    suspend fun removeRecent(channel: Channel) = dao.removeRecentChannel(channel.url)

    suspend fun clearRecent() = dao.clearRecentChannels()

    suspend fun exportFavorites(): String = Csv.write(
        listOf(FAVORITE_COLUMNS) + dao.favorites().first().mapIndexed { index, row ->
            listOf(
                "${index + 1}", row.name, row.logo, row.url, row.headers, row.mimeType, row.provider, row.playlist,
                row.channelId, "",
            )
        },
    )

    suspend fun importFavorites(text: String): Int {
        val now = System.currentTimeMillis()
        val rows = backupRows(text) { it.toHttpUrlOrNull() != null }
        dao.addFavorites(
            rows.mapIndexed { index, row ->
                Channel(
                    name = row[1],
                    logo = row[2],
                    url = row[3],
                    headers = decodeHeaders(row.getOrElse(4) { "" }),
                    mimeType = manifestMimeType(row.getOrElse(5) { "" }),
                    provider = row.getOrElse(6) { "" },
                    playlist = row.getOrElse(7) { "" },
                    id = row.getOrElse(8) { "" }.takeIf(channelIdPattern::matches).orEmpty(),
                ).toFavorite(now + index)
            },
        )
        return rows.size
    }

    suspend fun saveCustomLink(link: CustomLink) = dao.saveCustomLinks(listOf(link))

    suspend fun removeCustomLink(link: CustomLink) = dao.removeCustomLink(link.id)

    suspend fun clearCustomLinks() = dao.clearCustomLinks()

    suspend fun exportCustomLinks(): String = Csv.write(
        listOf(CUSTOM_COLUMNS) + dao.customLinks().first().map { listOf("${it.id}", it.name, it.logo, it.url) },
    )

    suspend fun importCustomLinks(text: String): Int {
        val known = dao.customLinks().first().mapTo(mutableSetOf()) { it.name to it.url }
        val links = backupRows(text) { it.toHttpUrlOrNull() != null || webPlaybackUrl(it) != null }
            .filter { known.add(it[1] to it[3]) }
            .map { CustomLink(name = it[1], logo = it[2], url = it[3]) }
        dao.saveCustomLinks(links)
        return links.size
    }

    private fun backupRows(text: String, isPlayable: (String) -> Boolean): List<List<String>> {
        val rows = Csv.read(text).filterNot { it.take(4) == CUSTOM_COLUMNS }
        require(rows.all { it.size >= 4 }) { "Not a Free TV backup" }
        val (playable, skipped) = rows.partition { isPlayable(it[3]) }
        require(playable.isNotEmpty()) { "The backup has no addresses that can be played" }
        if (skipped.isNotEmpty()) AppLog.warn("Backup", "Skipped ${skipped.size} rows without a valid address")
        return playable
    }

    private fun RecentChannel.toWatched() = WatchedChannel(
        channel = Channel(
            name = name,
            url = url,
            logo = logo,
            headers = decodeHeaders(headers),
            mimeType = mimeType.ifEmpty { null },
            provider = provider,
            playlist = playlist,
            id = channelId,
        ),
        playedAt = playedAt,
        problem = problem,
    )

    private fun Channel.toRecent(time: Long) = RecentChannel(
        url = url,
        name = name,
        logo = logo,
        headers = Json.encodeToString(headers),
        mimeType = mimeType.orEmpty(),
        provider = provider,
        playlist = playlist,
        channelId = id,
        playedAt = time,
    )

    private fun Favorite.toChannel() = Channel(
        name = name,
        url = url,
        logo = logo,
        headers = decodeHeaders(headers),
        mimeType = mimeType.ifEmpty { null },
        provider = provider,
        playlist = playlist,
        id = channelId,
    )

    private fun Channel.toFavorite(time: Long) = Favorite(
        url = url,
        name = name,
        logo = logo,
        headers = Json.encodeToString(headers),
        mimeType = mimeType.orEmpty(),
        provider = provider,
        playlist = playlist,
        addedAt = time,
        channelId = id,
    )

    private fun decodeHeaders(text: String): Map<String, String> = try {
        if (text.isBlank()) emptyMap() else Json.decodeFromString<Map<String, String>>(text).filter { (name, value) ->
            headerName.matches(name) && isHeaderValue(value)
        }
    } catch (_: SerializationException) {
        emptyMap()
    }

    private companion object {
        const val FAILURE_MEMORY_MS = 3 * 24 * 60 * 60 * 1000L
        val CUSTOM_COLUMNS = listOf("id", "name", "logo", "url")
        val FAVORITE_COLUMNS = CUSTOM_COLUMNS +
            listOf("headers", "mime_type", "provider", "playlist", "channel_identity", "replacement_logo")
        val headerName = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")
    }
}
