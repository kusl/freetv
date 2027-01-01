package io.github.kusl.freetv.playlist

class AlternativeStreams(private val playlists: PlaylistRepository) {
    private val failed = mutableSetOf<String>()

    fun record(channel: Channel, playable: Boolean) {
        if (playable) failed -= channel.url else failed += channel.url
    }

    suspend fun find(channel: Channel, nearby: List<Channel>): Channel? {
        nearby.firstOrNull { it.replaces(channel) }?.let { return it }
        if (channel.playlist.isEmpty()) return null
        val source = PlaylistSource(channel.provider, channel.playlist)
        return playlists.load(listOf(source)).channels.firstOrNull { it.replaces(channel) }
    }

    private fun Channel.replaces(other: Channel) =
        url != other.url && url !in failed && isSameStation(other) && webPlaybackUrl(url) == null
}
