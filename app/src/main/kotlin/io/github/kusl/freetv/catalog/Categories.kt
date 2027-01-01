package io.github.kusl.freetv.catalog

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.kusl.freetv.R

internal class CategoryLook(@param:StringRes val title: Int, @param:DrawableRes val icon: Int)

internal val categoryLooks = mapOf(
    "animation" to CategoryLook(R.string.animation, R.drawable.animation),
    "auto" to CategoryLook(R.string.auto, R.drawable.auto),
    "business" to CategoryLook(R.string.business, R.drawable.business),
    "classic" to CategoryLook(R.string.classic, R.drawable.classic),
    "comedy" to CategoryLook(R.string.comedy, R.drawable.comedy),
    "cooking" to CategoryLook(R.string.cooking, R.drawable.cooking),
    "culture" to CategoryLook(R.string.culture, R.drawable.culture),
    "documentary" to CategoryLook(R.string.documentary, R.drawable.documentary),
    "education" to CategoryLook(R.string.education, R.drawable.education),
    "entertainment" to CategoryLook(R.string.entertainment, R.drawable.entertainment),
    "family" to CategoryLook(R.string.family, R.drawable.family),
    "general" to CategoryLook(R.string.general, R.drawable.general),
    "interactive" to CategoryLook(R.string.interactive, R.drawable.interactive),
    "kids" to CategoryLook(R.string.kids, R.drawable.kids),
    "legislative" to CategoryLook(R.string.legislative, R.drawable.legislative),
    "lifestyle" to CategoryLook(R.string.lifestyle, R.drawable.lifestyle),
    "movies" to CategoryLook(R.string.movies, R.drawable.movies),
    "music" to CategoryLook(R.string.music, R.drawable.music),
    "news" to CategoryLook(R.string.news, R.drawable.news),
    "outdoor" to CategoryLook(R.string.outdoor, R.drawable.outdoor),
    "public" to CategoryLook(R.string.category_public, R.drawable.category_public),
    "relax" to CategoryLook(R.string.relax, R.drawable.relax),
    "religious" to CategoryLook(R.string.religious, R.drawable.religious),
    "science" to CategoryLook(R.string.science, R.drawable.science),
    "series" to CategoryLook(R.string.series, R.drawable.series),
    "shop" to CategoryLook(R.string.shop, R.drawable.shop),
    "sports" to CategoryLook(R.string.sports, R.drawable.sports),
    "travel" to CategoryLook(R.string.travel, R.drawable.travel),
    "weather" to CategoryLook(R.string.weather, R.drawable.weather),
    "woman" to CategoryLook(R.string.woman, R.drawable.woman),
    "undefined" to CategoryLook(R.string.undefined, R.drawable.undefined),
)
