package io.github.kusl.freetv

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import io.github.kusl.freetv.data.FreeTvDatabase
import io.github.kusl.freetv.data.LibraryRepository
import io.github.kusl.freetv.data.RelayedStream
import io.github.kusl.freetv.data.Settings
import io.github.kusl.freetv.data.SettingsRepository
import io.github.kusl.freetv.playback.CastStatus
import io.github.kusl.freetv.playback.PlaybackConnection
import io.github.kusl.freetv.playback.PlaybackQueue
import io.github.kusl.freetv.playback.RelayMemory
import io.github.kusl.freetv.playlist.PlaylistRepository
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class AppContainer(private val context: Context, val castAvailable: Boolean) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val userAgent = "FreeTV/${BuildConfig.VERSION_NAME} (Android; https://github.com/kusl/freetv)"

    private val database by lazy {
        Room.databaseBuilder<FreeTvDatabase>(context, "freetv.db")
            .setDriver(AndroidSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
    }

    val streamClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15.seconds)
        .readTimeout(20.seconds)
        .addInterceptor { chain ->
            val request = chain.request()
            chain.proceed(
                if (request.header("User-Agent") != null) {
                    request
                } else {
                    request.newBuilder().header("User-Agent", userAgent).build()
                },
            )
        }
        .build()

    private val playlistClient by lazy {
        streamClient.newBuilder().cache(Cache(File(context.cacheDir, "playlists"), PLAYLIST_CACHE_BYTES)).build()
    }

    val playlists by lazy { PlaylistRepository(playlistClient) }
    val library by lazy { LibraryRepository(database.library()) }
    val settingsRepository by lazy {
        SettingsRepository(
            PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") },
        )
    }
    val settings: StateFlow<Settings> by lazy {
        settingsRepository.settings.stateIn(scope, SharingStarted.Eagerly, Settings())
    }

    val queue = PlaybackQueue()
    val castStatus = MutableStateFlow(CastStatus())
    val playback = PlaybackConnection(context, queue, scope)

    val relayMemory = object : RelayMemory {
        private val urls = ConcurrentHashMap.newKeySet<String>()

        fun load() {
            scope.launch { urls += database.library().relayedStreams() }
        }

        override fun needsRelay(url: String) = url in urls

        override fun remember(url: String) {
            if (urls.add(url)) scope.launch { database.library().addRelayedStream(RelayedStream(url)) }
        }
    }.also { it.load() }

    private companion object {
        const val PLAYLIST_CACHE_BYTES = 32L * 1024 * 1024
    }
}
