package io.github.kusl.freetv

import android.content.Context
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import io.github.kusl.freetv.catalog.Catalog
import io.github.kusl.freetv.catalog.CatalogKind
import io.github.kusl.freetv.catalog.categoryLooks
import io.github.kusl.freetv.catalog.regionTitles
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.ChannelInfo
import io.github.kusl.freetv.ui.channelFacts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
class CatalogTest {
    private val catalog = Catalog(File("src/main/assets/catalog.json").readText())
    private val resources: Resources = ApplicationProvider.getApplicationContext<Context>().resources

    private fun title(kind: CatalogKind, code: String) = catalog.title(kind, code, resources)

    @Test
    fun choosesPlaylistsForEachEntry() {
        val germany = requireNotNull(catalog.find(CatalogKind.Country, "de", resources)).playlists
        assertEquals(listOf("iptv-org", "free-tv", "kodinerds"), germany.map { it.provider })
        assertEquals("https://iptv-org.github.io/iptv/countries/de.m3u", germany.first().url)
        CatalogKind.entries.forEach { kind ->
            val items = catalog.items(kind, resources)
            assertEquals(items.size, items.distinctBy { it.code }.size)
            assertEquals(items.size, items.distinctBy { it.title }.size)
            assertTrue(items.all { it.playlists.isNotEmpty() && it.title.isNotBlank() })
        }
    }

    @Test
    fun translatesEveryRegionAndCategory() {
        assertEquals(emptyList<String>(), catalog.items(CatalogKind.Region, resources).map { it.code } - regionTitles.keys)
        assertEquals(emptyList<String>(), catalog.items(CatalogKind.Category, resources).map { it.code } - categoryLooks.keys)
    }

    @Test
    @Config(qualifiers = "de")
    fun translatesCountriesAndLanguages() {
        assertEquals("Deutschland", title(CatalogKind.Country, "de"))
        assertEquals("Vereinigtes Königreich", title(CatalogKind.Country, "uk"))
        assertEquals("Nepalesisch", title(CatalogKind.Language, "nep"))
        assertEquals("Nicht zugeordnet", catalog.items(CatalogKind.Country, resources).last().title)
        assertEquals("\uD83C\uDDEC\uD83C\uDDE7", catalog.find(CatalogKind.Country, "uk", resources)?.badge)
    }

    @Test
    @Config(qualifiers = "fr")
    fun startsNamesWithACapital() = assertEquals("Allemand", title(CatalogKind.Language, "deu"))

    @Test
    fun survivesEntriesItDoesNotKnow() {
        val entry = """{"code":"new","name":"New","playlists":["a:x","missing:y"]}"""
        val unknown = Catalog(
            """{"providers":{"a":{"url":"https://a/{}.m3u"}},"countries":[$entry],"categories":[$entry],"regions":[],"languages":[]}""",
        )
        val item = unknown.items(CatalogKind.Category, resources).single()
        assertEquals("New", item.title)
        assertNotNull(item.icon)
        assertEquals(listOf("https://a/x.m3u"), item.playlists.map { it.url })
        assertEquals("Other", unknown.title(CatalogKind.Category, "other", resources))
        assertFalse(unknown.isVerified("a"))
        assertFalse(unknown.isVerified(""))
    }

    @Test
    fun describesChannelsWithAndWithoutDetails() {
        assertEquals(emptyList<Any>(), channelFacts(Channel("", ""), null, catalog, resources))
        val channel = Channel("One (720p)", "https://example.com/1", id = "One.us@HD", categories = listOf("News"))
        assertEquals(listOf("United States", "News"), channelFacts(channel, null, catalog, resources).map { it.value })
        val info = ChannelInfo(name = "One", aliases = listOf("Uno"), languages = listOf("eng", "qqq"), launched = "2001-01-01")
        assertEquals(
            listOf("Uno", "United States", "English, Qqq", "News", "2001"),
            channelFacts(channel, info, catalog, resources).map { it.value },
        )
    }
}
