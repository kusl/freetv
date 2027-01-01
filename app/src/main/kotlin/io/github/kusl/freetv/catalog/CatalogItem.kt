package io.github.kusl.freetv.catalog

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.kusl.freetv.R
import io.github.kusl.freetv.playlist.PlaylistSource

enum class CatalogKind(@StringRes val title: Int, @StringRes val searchHint: Int) {
    Country(R.string.countries, R.string.search_country),
    Category(R.string.categories, R.string.search_category),
    Region(R.string.regions, R.string.search_region),
    Language(R.string.languages, R.string.search_language),
}

data class CatalogItem(
    val kind: CatalogKind,
    val code: String,
    val name: String,
    val title: String,
    val badge: String,
    @param:DrawableRes val icon: Int?,
    val playlists: List<PlaylistSource>,
)
