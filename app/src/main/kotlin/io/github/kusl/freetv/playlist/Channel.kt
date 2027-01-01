package io.github.kusl.freetv.playlist

import kotlinx.serialization.Serializable

@Serializable
data class Channel(
    val name: String,
    val url: String,
    val logo: String = "",
    val headers: Map<String, String> = emptyMap(),
    val mimeType: String? = null,
    val provider: String = "",
    val playlist: String = "",
    val categories: List<String> = emptyList(),
    val id: String = "",
) {
    val stationId: String get() = id.substringBefore('@')
}

internal val channelIdPattern = Regex("""[^\s@/]+\.[A-Za-z]{2}(@[^\s/]+)?""")

internal fun Channel.isSameStation(other: Channel): Boolean = if (id.isNotEmpty() && other.id.isNotEmpty()) {
    stationId.equals(other.stationId, ignoreCase = true)
} else {
    channelLabel(name).title.equals(channelLabel(other.name).title, ignoreCase = true)
}
