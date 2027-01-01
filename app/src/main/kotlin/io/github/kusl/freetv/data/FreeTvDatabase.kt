package io.github.kusl.freetv.data

import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "favorites")
data class Favorite(
    @PrimaryKey val url: String,
    val name: String,
    val logo: String,
    val headers: String,
    val mimeType: String,
    val provider: String,
    val playlist: String,
    val addedAt: Long,
)

@Entity(tableName = "custom_links")
data class CustomLink(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val logo: String,
    val url: String,
)

@Entity(tableName = "relayed_streams")
data class RelayedStream(@PrimaryKey val url: String)

@Dao
interface LibraryDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt, name")
    fun favorites(): Flow<List<Favorite>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavorites(favorites: List<Favorite>)

    @Query("UPDATE favorites SET logo = :logo, headers = :headers, mimeType = :mimeType WHERE url = :url")
    suspend fun refreshFavorite(url: String, logo: String, headers: String, mimeType: String)

    @Query("DELETE FROM favorites WHERE url = :url")
    suspend fun removeFavorite(url: String)

    @Query("DELETE FROM favorites")
    suspend fun clearFavorites()

    @Query("SELECT * FROM custom_links ORDER BY id")
    fun customLinks(): Flow<List<CustomLink>>

    @Upsert
    suspend fun saveCustomLinks(links: List<CustomLink>)

    @Query("DELETE FROM custom_links WHERE id = :id")
    suspend fun removeCustomLink(id: Long)

    @Query("DELETE FROM custom_links")
    suspend fun clearCustomLinks()

    @Query("SELECT url FROM relayed_streams")
    suspend fun relayedStreams(): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addRelayedStream(stream: RelayedStream)
}

@Database(entities = [Favorite::class, CustomLink::class, RelayedStream::class], version = 1)
abstract class FreeTvDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao
}
