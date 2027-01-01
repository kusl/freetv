package io.github.kusl.freetv.relay

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class RewriterTest {
    private val base = "https://cdn.example/live/channel/index.m3u8?key=1".toHttpUrl()
    private val mark: (HttpUrl) -> String = { "relay:$it" }

    @Test
    fun rewritesEveryHlsReference() {
        val playlist = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="../keys/1.key",IV=0x1
            #EXT-X-MAP:URI="init.mp4"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="URI, not one",URI="/audio/en.m3u8"
            #EXT-X-SESSION-KEY:METHOD=SAMPLE-AES,URI="skd://license"
            #EXTINF:4,
            segment1.ts?token=a
            https://other.example/segment2.ts
        """.trimIndent()
        val expected = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="relay:https://cdn.example/live/keys/1.key",IV=0x1
            #EXT-X-MAP:URI="relay:https://cdn.example/live/channel/init.mp4"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="URI, not one",URI="relay:https://cdn.example/audio/en.m3u8"
            #EXT-X-SESSION-KEY:METHOD=SAMPLE-AES,URI="skd://license"
            #EXTINF:4,
            relay:https://cdn.example/live/channel/segment1.ts?token=a
            relay:https://other.example/segment2.ts
        """.trimIndent()
        assertEquals(expected, HlsRewriter.rewrite(playlist, base, mark))
    }

    @Test
    fun rewritesNestedDashBases() {
        val manifest = """
            <MPD xmlns="urn:mpeg:dash:schema:mpd:2011"><Location>https://cdn.example/live/now.mpd</Location>
            <BaseURL>https://media.example/root/</BaseURL><Period><BaseURL>period/</BaseURL>
            <AdaptationSet><SegmentTemplate media="/abs/${'$'}Number%05d${'$'}.m4s" initialization="init.mp4"/></AdaptationSet>
            </Period></MPD>
        """.trimIndent()
        val result = DashRewriter.rewrite(manifest, base, mark)
        assertTrue(result, "<Location>relay:https://cdn.example/live/now.mpd</Location>" in result)
        assertTrue(result, "<BaseURL>relay:https://media.example/root/</BaseURL>" in result)
        assertTrue(result, "<BaseURL>relay:https://media.example/root/period/</BaseURL>" in result)
        assertTrue(result, "media=\"relay:https://media.example/abs/${'$'}Number%05d${'$'}.m4s\"" in result)
        assertTrue(result, "initialization=\"init.mp4\"" in result)
    }

    @Test
    fun addsDashBaseWhenMissing() {
        val result = DashRewriter.rewrite("""<?xml version="1.0"?><MPD xmlns="urn:x"><Period/></MPD>""", base, mark)
        assertTrue(result, "<BaseURL>relay:https://cdn.example/live/channel/</BaseURL><Period/>" in result)
    }

    @Test
    fun refusesDashDocumentTypes() {
        assertThrows(IOException::class.java) {
            DashRewriter.rewrite("<!DOCTYPE x><MPD/>", base, mark)
        }
        assertThrows(IOException::class.java) {
            DashRewriter.rewrite("<MPD><Period>", base, mark)
        }
    }

    @Test
    fun onlyMapsKnownDirectories() {
        val urls = RelayUrls("http://phone/token")
        val relayed = urls.toRelay("https://cdn.example/live/a.ts?x=1#f".toHttpUrl())
        val id = relayed.split('/')[4]
        assertEquals("https://cdn.example/live/b.ts?y=2".toHttpUrl(), urls.toUpstream(id, "b.ts?y=2"))
        assertNull(urls.toUpstream(id, "../admin"))
        assertNull(urls.toUpstream(id, "%2e%2e/admin"))
        assertNull(urls.toUpstream("unknown", "a.ts"))
    }
}
