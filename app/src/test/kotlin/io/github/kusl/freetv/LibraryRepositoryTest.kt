package io.github.kusl.freetv

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import io.github.kusl.freetv.data.CustomLink
import io.github.kusl.freetv.data.FreeTvDatabase
import io.github.kusl.freetv.data.LibraryRepository
import io.github.kusl.freetv.playlist.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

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
            id = "A.us@HD",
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
    fun skipsRowsThatCannotBePlayed() = runTest {
        val backup = "1,Good,,https://example.com/1.m3u8\n2,Bad,,not a link\n"
        assertEquals(1, library.importFavorites(backup))
        assertEquals(1, library.importCustomLinks(backup))
        assertEquals(0, library.importCustomLinks(backup))
        assertEquals("Good", library.customLinks.first().single().name)
    }

    @Test
    fun favoritesFollowStreamsThatMove() = runTest {
        val saved = Channel("One", "https://example.com/old.m3u8", playlist = "a", id = "One.us@SD")
        library.addFavorite(saved)
        val moved = saved.copy(url = "https://example.com/new.m3u8")
        library.refreshFavorites(listOf(moved.copy(id = "One.us@HD"), moved.copy(playlist = "b")))
        assertEquals(saved, library.favorites.first().single())
        library.refreshFavorites(listOf(moved))
        assertEquals(moved, library.favorites.first().single())
    }

    @Test
    fun remembersRecentChannelsAndFailures() = runTest {
        val one = Channel("One", "https://example.com/1.m3u8")
        library.addRecent(one)
        library.setProblem(one, "Gone")
        assertEquals("Gone", library.recent.first().single().problem)
        assertEquals(setOf(one.url), library.recentFailures.first())
        library.addRecent(one)
        assertTrue(library.recentFailures.first().isEmpty())
        repeat(120) { library.addRecent(Channel("$it", "https://example.com/$it.m3u8")) }
        assertEquals(100, library.recent.first().size)
        library.clearRecent()
        assertTrue(library.recent.first().isEmpty())
    }

    @Test
    fun keepsFavoritesFromTheFirstVersion() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val schema = JSONObject(File("schemas/${FreeTvDatabase::class.java.name}/1.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath("old.db").apply { parentFile?.mkdirs() }
        val connection = AndroidSQLiteDriver().open(file.path)
        val entities = schema.getJSONArray("entities")
        repeat(entities.length()) { index ->
            val entity = entities.getJSONObject(index)
            connection.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
        }
        val setup = schema.getJSONArray("setupQueries")
        repeat(setup.length()) { connection.execSQL(setup.getString(it)) }
        connection.execSQL("INSERT INTO favorites VALUES ('https://example.com/1', 'One', '', '{}', '', '', '', 5)")
        connection.execSQL("PRAGMA user_version = 1")
        connection.close()
        val upgraded = Room.databaseBuilder<FreeTvDatabase>(context, "old.db").setDriver(AndroidSQLiteDriver()).build()
        val favorites = LibraryRepository(upgraded.library()).favorites.first()
        upgraded.close()
        assertEquals(listOf(Channel("One", "https://example.com/1")), favorites)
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
