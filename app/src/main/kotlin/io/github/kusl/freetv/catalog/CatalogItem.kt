package io.github.kusl.freetv.catalog

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.kusl.freetv.R

enum class CatalogKind(@StringRes val title: Int, @StringRes val searchHint: Int) {
    Country(R.string.countries, R.string.search_country),
    Category(R.string.categories, R.string.search_category),
    Region(R.string.regions, R.string.search_region),
    Language(R.string.languages, R.string.search_language),
    ;

    internal val items: List<CatalogItem>
        get() = when (this) {
            Country -> countries
            Category -> categories
            Region -> regions
            Language -> languages
        }

    fun find(code: String): CatalogItem? = items.firstOrNull { it.code == code }
}

data class CatalogItem(
    val kind: CatalogKind,
    val code: String,
    @param:StringRes val title: Int,
    val badge: String = "",
    @param:DrawableRes val icon: Int? = null,
    val freeTvCountry: String? = null,
)
