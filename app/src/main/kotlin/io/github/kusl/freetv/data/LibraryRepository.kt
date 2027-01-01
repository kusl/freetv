package io.github.kusl.freetv.data

import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.isHeaderValue
import io.github.kusl.freetv.playlist.manifestMimeType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class LibraryRepository(private val dao: LibraryDao) {
    val favorites: Flow<List<Channel>> = dao.favorites().map { rows -> rows.map { it.toChannel() } }
    val customLinks: Flow<List<CustomLink>> = dao.customLinks()

    suspend fun addFavorite(channel: Channel) =
        dao.addFavorites(listOf(channel.toFavorite(System.currentTimeMillis())))

    suspend fun removeFavorite(channel: Channel) = dao.removeFavorite(channel.url)

    suspend fun clearFavorites() = dao.clearFavorites()

    suspend fun refreshFavorites(channels: List<Channel>) {
        val current = favorites.first().associateBy(Channel::url)
        channels.filter { channel ->
            val saved = current[channel.url]
            saved != null && saved.playlist == channel.playlist &&
                (saved.logo != channel.logo || saved.headers != channel.headers || saved.mimeType != channel.mimeType)
        }.map { it.toFavorite(0) }.forEach { dao.refreshFavorite(it.url, it.logo, it.headers, it.mimeType) }
    }

    suspend fun exportFavorites(): String = Csv.write(
        listOf(FAVORITE_COLUMNS) + dao.favorites().first().mapIndexed { index, row ->
            listOf(
                "${index + 1}", row.name, row.logo, row.url, row.headers, row.mimeType, row.provider, row.playlist, "", "",
            )
        },
    )

    suspend fun importFavorites(text: String): Int {
        val now = System.currentTimeMillis()
        val rows = backupRows(text)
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
        val links = backupRows(text).map { CustomLink(name = it[1], logo = it[2], url = it[3]) }
        dao.saveCustomLinks(links)
        return links.size
    }

    private fun backupRows(text: String): List<List<String>> {
        val rows = Csv.read(text).filterNot { it.take(4) == CUSTOM_COLUMNS }
        require(rows.isNotEmpty() && rows.all { it.size >= 4 && it[3].isNotBlank() }) { "Not a Free TV backup" }
        return rows
    }

    private fun Favorite.toChannel() = Channel(
        name = name,
        url = url,
        logo = logo,
        headers = decodeHeaders(headers),
        mimeType = mimeType.ifEmpty { null },
        provider = provider,
        playlist = playlist,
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
    )

    private fun decodeHeaders(text: String): Map<String, String> = try {
        if (text.isBlank()) emptyMap() else Json.decodeFromString<Map<String, String>>(text).filter { (name, value) ->
            headerName.matches(name) && isHeaderValue(value)
        }
    } catch (_: SerializationException) {
        emptyMap()
    }

    private companion object {
        val CUSTOM_COLUMNS = listOf("id", "name", "logo", "url")
        val FAVORITE_COLUMNS = CUSTOM_COLUMNS +
            listOf("headers", "mime_type", "provider", "playlist", "channel_identity", "replacement_logo")
        val headerName = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]+")
    }
}
