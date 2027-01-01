package io.github.kusl.freetv.playlist

import io.github.kusl.freetv.catalog.CatalogItem
import io.github.kusl.freetv.catalog.CatalogKind

data class PlaylistSource(val provider: String, val url: String) {
    val label: String get() = "$provider ${url.substringAfterLast('/')}"
}

private const val IPTV_ORG = "https://iptv-org.github.io/iptv"
private const val FREE_TV = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlists/playlist_"
private const val KODINERDS = "https://raw.githubusercontent.com/jnk22/kodinerds-iptv/master/iptv/kodi/kodi_tv.m3u"

private val freeTvCategories = mapOf(
    "news" to listOf("zz_news_en", "zz_news_ar", "zz_news_es"),
    "music" to listOf("zz_music_en"),
    "documentary" to listOf("zz_documentaries_ar", "zz_documentaries_en"),
    "entertainment" to listOf("zz_vod_it"),
    "movies" to listOf("zz_movies"),
)

internal fun playlistSources(item: CatalogItem): List<PlaylistSource> = buildList {
    val directory = when (item.kind) {
        CatalogKind.Country -> "countries"
        CatalogKind.Category -> "categories"
        CatalogKind.Region -> "regions"
        CatalogKind.Language -> "languages"
    }
    add(PlaylistSource("iptv-org", "$IPTV_ORG/$directory/${item.code}.m3u"))
    val freeTv = if (item.kind == CatalogKind.Category) {
        freeTvCategories[item.code].orEmpty()
    } else {
        listOfNotNull(item.freeTvCountry)
    }
    freeTv.forEach { add(PlaylistSource("free-tv", "$FREE_TV$it.m3u8")) }
    if (item.freeTvCountry == "germany") add(PlaylistSource("kodinerds", KODINERDS))
}
