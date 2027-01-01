package io.github.kusl.freetv.catalog

import io.github.kusl.freetv.R

internal val categories = listOf(
    category(R.string.animation, "animation", R.drawable.animation),
    category(R.string.auto, "auto", R.drawable.auto),
    category(R.string.business, "business", R.drawable.business),
    category(R.string.classic, "classic", R.drawable.classic),
    category(R.string.comedy, "comedy", R.drawable.comedy),
    category(R.string.cooking, "cooking", R.drawable.cooking),
    category(R.string.culture, "culture", R.drawable.culture),
    category(R.string.documentary, "documentary", R.drawable.documentary),
    category(R.string.education, "education", R.drawable.education),
    category(R.string.entertainment, "entertainment", R.drawable.entertainment),
    category(R.string.family, "family", R.drawable.family),
    category(R.string.general, "general", R.drawable.general),
    category(R.string.interactive, "interactive", R.drawable.interactive),
    category(R.string.kids, "kids", R.drawable.kids),
    category(R.string.legislative, "legislative", R.drawable.legislative),
    category(R.string.lifestyle, "lifestyle", R.drawable.lifestyle),
    category(R.string.movies, "movies", R.drawable.movies),
    category(R.string.music, "music", R.drawable.music),
    category(R.string.news, "news", R.drawable.news),
    category(R.string.outdoor, "outdoor", R.drawable.outdoor),
    category(R.string.category_public, "public", R.drawable.category_public),
    category(R.string.relax, "relax", R.drawable.relax),
    category(R.string.religious, "religious", R.drawable.religious),
    category(R.string.science, "science", R.drawable.science),
    category(R.string.series, "series", R.drawable.series),
    category(R.string.shop, "shop", R.drawable.shop),
    category(R.string.sports, "sports", R.drawable.sports),
    category(R.string.travel, "travel", R.drawable.travel),
    category(R.string.weather, "weather", R.drawable.weather),
    category(R.string.undefined, "undefined", R.drawable.undefined),
)

internal val categoryTitles = categories.associate { it.code to it.title }

private fun category(title: Int, code: String, icon: Int) =
    CatalogItem(CatalogKind.Category, code, title, icon = icon)
