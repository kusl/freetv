package io.github.kusl.freetv.catalog

import android.content.res.Resources
import android.icu.text.Collator
import android.icu.util.ULocale
import io.github.kusl.freetv.R
import io.github.kusl.freetv.playlist.PlaylistSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val format = Json { ignoreUnknownKeys = true }

class Catalog(json: String) {
    private val data = format.decodeFromString<CatalogData>(json)
    private val localized = ConcurrentHashMap<Pair<CatalogKind, Locale>, List<CatalogItem>>()

    fun items(kind: CatalogKind, resources: Resources): List<CatalogItem> {
        val locale = resources.configuration.locales[0]
        return localized.getOrPut(kind to locale) { localize(kind, resources, locale) }
    }

    fun find(kind: CatalogKind, code: String, resources: Resources): CatalogItem? =
        items(kind, resources).firstOrNull { it.code.equals(code, ignoreCase = true) }

    fun title(kind: CatalogKind, code: String, resources: Resources): String =
        find(kind, code, resources)?.title ?: code.replaceFirstChar(Char::titlecase)

    fun isCategory(code: String): Boolean = data.categories.any { it.code == code }

    fun isVerified(provider: String): Boolean = data.providers[provider]?.verified == true

    fun hasCategories(provider: String): Boolean = data.providers[provider]?.groups != false

    private fun entries(kind: CatalogKind) = when (kind) {
        CatalogKind.Country -> data.countries
        CatalogKind.Category -> data.categories
        CatalogKind.Region -> data.regions
        CatalogKind.Language -> data.languages
    }

    private fun localize(kind: CatalogKind, resources: Resources, locale: Locale): List<CatalogItem> {
        val titles = entries(kind).associate { it.code to title(kind, it, resources, locale) }
        val repeated = titles.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        val order = Collator.getInstance(locale)
        return entries(kind).map { entry ->
            val title = titles.getValue(entry.code)
            CatalogItem(
                kind = kind,
                code = entry.code,
                name = entry.name,
                title = if (title in repeated && title != entry.name) "$title (${entry.name})" else title,
                badge = badge(kind, entry.code),
                icon = if (kind == CatalogKind.Category) categoryLooks[entry.code]?.icon ?: R.drawable.undefined else null,
                playlists = entry.playlists.mapNotNull(::source),
            )
        }.sortedWith(
            compareBy<CatalogItem> { lastCodes.indexOf(it.code) }.thenBy(order::compare, CatalogItem::title),
        )
    }

    private fun source(playlist: String): PlaylistSource? {
        val provider = playlist.substringBefore(':')
        val template = data.providers[provider]?.url ?: return null
        return PlaylistSource(provider, template.replace("{}", playlist.substringAfter(':')))
    }

    private fun title(kind: CatalogKind, entry: CatalogEntry, resources: Resources, locale: Locale): String {
        val text = when (entry.code) {
            "undefined" -> R.string.undefined
            "int" -> R.string.international
            else -> when (kind) {
                CatalogKind.Category -> categoryLooks[entry.code]?.title
                CatalogKind.Region -> regionTitles[entry.code]
                else -> null
            }
        }
        if (text != null) return resources.getString(text)
        if (locale.language == "en") return entry.name
        val name = when (kind) {
            CatalogKind.Country -> ULocale("und", entry.code.regionCode()).getDisplayCountry(ULocale.forLocale(locale))
            CatalogKind.Language -> ULocale(entry.code).getDisplayLanguage(ULocale.forLocale(locale))
            else -> ""
        }
        val known = name.isNotBlank() && !name.equals(entry.code, true) && !name.equals(ULocale(entry.code).language, true)
        return if (known) name.replaceFirstChar { it.titlecase(locale) } else entry.name
    }

    private fun badge(kind: CatalogKind, code: String): String = when {
        kind != CatalogKind.Country -> code.take(if (kind == CatalogKind.Language) 3 else 5).uppercase(Locale.ROOT)
        code.length != 2 -> "\uD83C\uDF10"
        else -> code.regionCode().map { Character.toString(0x1F1E6 + (it - 'A')) }.joinToString("")
    }

    private fun String.regionCode() = if (this == "uk") "GB" else uppercase(Locale.ROOT)

    private companion object {
        val lastCodes = listOf("int", "undefined")
    }
}

@Serializable
private class CatalogData(
    val providers: Map<String, Provider>,
    val countries: List<CatalogEntry>,
    val categories: List<CatalogEntry>,
    val regions: List<CatalogEntry>,
    val languages: List<CatalogEntry>,
)

@Serializable
private class Provider(val url: String, val verified: Boolean = false, val groups: Boolean = true)

@Serializable
private class CatalogEntry(val code: String, val name: String, val playlists: List<String>)
