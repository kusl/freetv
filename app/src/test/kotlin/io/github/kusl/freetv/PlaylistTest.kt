package io.github.kusl.freetv

import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.M3uParser
import io.github.kusl.freetv.playlist.channelLabel
import io.github.kusl.freetv.playlist.countryCode
import io.github.kusl.freetv.playlist.isSameStation
import io.github.kusl.freetv.playlist.webPlaybackUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistTest {
    @Test
    fun readsNamesCategoriesAndLogos() {
        val playlist = """
            #EXTM3U x-tvg-url="https://example.com/guide.xml"
            #EXTINF:-1 tvg-id="One.us" tvg-logo="https://example.com/a,b.png" group-title="News;Sports",One, Two (720p)
            https://example.com/one.m3u8

            #EXTINF:-1 tvg-name="Bob's Channel",
            http://example.com/two
        """.trimIndent()
        val channels = M3uParser.parse("\uFEFF$playlist", "provider", "list")
        assertEquals(
            listOf(
                Channel(
                    name = "One, Two (720p)",
                    url = "https://example.com/one.m3u8",
                    logo = "https://example.com/a,b.png",
                    provider = "provider",
                    playlist = "list",
                    categories = listOf("News", "Sports"),
                    id = "One.us",
                ),
                Channel("Bob's Channel", "http://example.com/two", provider = "provider", playlist = "list"),
            ),
            channels,
        )
    }

    @Test
    fun readsHeadersFromEverySupportedPlace() {
        val channels = M3uParser.parse(
            """
            #EXTINF:-1 http-user-agent="Agent/1.0",Attributes
            #EXTVLCOPT:http-referrer=https://example.com/
            #KODIPROP:inputstream.adaptive.manifest_type=mpd
            https://example.com/live
            #EXTINF:-1,Pipe
            https://example.com/pipe.m3u8|User-Agent=My%20Agent&Origin=https%3A%2F%2Fexample.com
            """.trimIndent(),
        )
        assertEquals(mapOf("User-Agent" to "Agent/1.0", "Referer" to "https://example.com/"), channels[0].headers)
        assertEquals("application/dash+xml", channels[0].mimeType)
        assertEquals("https://example.com/pipe.m3u8", channels[1].url)
        assertEquals(mapOf("User-Agent" to "My Agent", "Origin" to "https://example.com"), channels[1].headers)
    }

    @Test
    fun keepsTheNameWhenQuotesAreUnbalanced() {
        val channel = M3uParser.parse("#EXTINF:-1 tvg-logo=\"broken,Name\nhttps://example.com/live").single()
        assertEquals("Name", channel.name)
    }

    @Test
    fun skipsUnsupportedAddressesAndUnsafeHeaders() {
        val channels = M3uParser.parse(
            "#EXTINF:-1,Radio\nrtmp://example.com/live\n#EXTINF:-1 http-user-agent=\"ü\",Good\nhttps://example.com/live",
        )
        assertEquals("Good", channels.single().name)
        assertTrue(channels.single().headers.isEmpty())
    }

    @Test
    fun splitsChannelNamesIntoTitleAndBadges() {
        val label = channelLabel("Example TV (1080p) [Geo-blocked] [Not 24/7]")
        assertEquals("Example TV", label.title)
        assertEquals("1080p", label.resolution)
        assertTrue(label.geoBlocked)
        assertTrue(label.notAlwaysOn)
        assertEquals("Canale Ⓖ".dropLast(2), channelLabel("Canale Ⓖ").title)
        assertNull(channelLabel("Plain").resolution)
        assertFalse(channelLabel("Plain").geoBlocked)
    }

    @Test
    fun recognizesWebChannelsOnlyOnKnownDomains() {
        assertEquals("https://www.youtube.com/live/abc", webPlaybackUrl("https://www.youtube.com/live/abc"))
        assertEquals("https://youtu.be/abc", webPlaybackUrl("youtu.be/abc"))
        assertNull(webPlaybackUrl("https://youtube.com.example.com/abc"))
        assertNull(webPlaybackUrl("https://youtube.com@example.com/abc"))
        assertNull(webPlaybackUrl("https://user:secret@youtube.com/abc"))
    }

    @Test
    fun findsOtherStreamsOfTheSameStation() {
        val first = Channel("Kantipur TV (1080p)", "https://example.com/1", id = "KantipurTV.np@HD")
        assertTrue(first.isSameStation(Channel("Kantipur", "https://example.com/2", id = "KantipurTV.np@SD")))
        assertFalse(first.isSameStation(Channel("Kantipur TV", "https://example.com/2", id = "Other.np")))
        assertTrue(first.isSameStation(Channel("Kantipur TV (720p)", "https://example.com/2")))
        assertEquals("np", first.countryCode)
        assertNull(Channel("Plain", "https://example.com/1").countryCode)
    }

    @Test
    fun ignoresIdsThatAreNotStations() {
        val channel = M3uParser.parse("#EXTINF:-1 tvg-id=\"../x\",Name\nhttps://example.com/live").single()
        assertEquals("", channel.id)
    }
}
