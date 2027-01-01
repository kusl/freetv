package io.github.kusl.freetv

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import io.github.kusl.freetv.data.CustomLink
import io.github.kusl.freetv.data.FreeTvDatabase
import io.github.kusl.freetv.data.LibraryRepository
import io.github.kusl.freetv.playlist.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryRepositoryTest {
    private lateinit var database: FreeTvDatabase
    private lateinit var library: LibraryRepository

    @Before
    fun open() {
        database = Room.inMemoryDatabaseBuilder<FreeTvDatabase>(ApplicationProvider.getApplicationContext<Context>())
            .setDriver(AndroidSQLiteDriver())
            .build()
        library = LibraryRepository(database.library())
    }

    @After
    fun close() = database.close()

    @Test
    fun favoritesSurviveABackup() = runTest {
        val channel = Channel(
            name = "A \"quoted\", name\nwith a line break",
            url = "https://example.com/a.m3u8",
            logo = "https://example.com/a.png",
            headers = mapOf("User-Agent" to "Agent"),
            mimeType = "application/x-mpegURL",
            provider = "iptv-org",
            playlist = "https://example.com/list.m3u",
        )
        library.addFavorite(channel)
        val backup = library.exportFavorites()
        library.clearFavorites()
        assertTrue(library.favorites.first().isEmpty())
        assertEquals(1, library.importFavorites(backup))
        assertEquals(listOf(channel), library.favorites.first())
    }

    @Test
    fun readsBackupsFromTheOriginalApp() = runTest {
        val backup = "\"1\",\"First\",\"https://example.com/1.png\",\"https://example.com/1.m3u8\"\n" +
            "\"2\",\"Second\",\"\",\"https://example.com/2.m3u8\",\"{\"\"Referer\"\":\"\"https://example.com/\"\"}\"," +
            "\"\",\"free-tv\",\"list\",\"identity\",\"\"\n"
        assertEquals(2, library.importFavorites(backup))
        val (first, second) = library.favorites.first()
        assertEquals("First", first.name)
        assertEquals(mapOf("Referer" to "https://example.com/"), second.headers)
    }

    @Test
    fun rejectsFilesThatAreNotBackups() {
        assertThrows(IllegalArgumentException::class.java) { runTest { library.importCustomLinks("hello,world") } }
        assertThrows(IllegalArgumentException::class.java) { runTest { library.importCustomLinks("\"open") } }
    }

    @Test
    fun customLinksSurviveABackup() = runTest {
        library.saveCustomLink(CustomLink(name = "Mine", logo = "", url = "https://example.com/mine.m3u8"))
        val backup = library.exportCustomLinks()
        library.clearCustomLinks()
        library.importCustomLinks(backup)
        assertEquals("Mine", library.customLinks.first().single().name)
    }

    @Test
    fun refreshUpdatesOnlyFavoritesFromTheSamePlaylist() = runTest {
        val saved = Channel("One", "https://example.com/1.m3u8", logo = "old", playlist = "a")
        library.addFavorite(saved)
        library.refreshFavorites(listOf(saved.copy(logo = "other", playlist = "b")))
        assertEquals("old", library.favorites.first().single().logo)
        library.refreshFavorites(listOf(saved.copy(logo = "new")))
        assertEquals("new", library.favorites.first().single().logo)
    }
}
