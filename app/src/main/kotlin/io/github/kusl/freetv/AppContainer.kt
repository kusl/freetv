package io.github.kusl.freetv

import android.content.Context
import android.os.SystemClock
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import io.github.kusl.freetv.catalog.Catalog
import io.github.kusl.freetv.data.FreeTvDatabase
import io.github.kusl.freetv.data.LibraryRepository
import io.github.kusl.freetv.data.RelayedStream
import io.github.kusl.freetv.data.Settings
import io.github.kusl.freetv.data.SettingsRepository
import io.github.kusl.freetv.playback.CastStatus
import io.github.kusl.freetv.playback.Connectivity
import io.github.kusl.freetv.playback.PlaybackConnection
import io.github.kusl.freetv.playback.PlaybackProblem
import io.github.kusl.freetv.playback.PlaybackQueue
import io.github.kusl.freetv.playback.RelayMemory
import io.github.kusl.freetv.playlist.AlternativeStreams
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.ChannelInfoRepository
import io.github.kusl.freetv.playlist.PlaylistRepository
import io.github.kusl.freetv.playlist.PlaylistSource
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.Cache
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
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

    val catalog by lazy { Catalog(context.assets.open("catalog.json").bufferedReader().use { it.readText() }) }
    val playlists by lazy { PlaylistRepository(playlistClient) }
    val channelInfo by lazy { ChannelInfoRepository(playlistClient, CHANNEL_DETAILS) }
    val alternatives by lazy { AlternativeStreams(playlists) }
    val library by lazy { LibraryRepository(database.library()) }
    val settingsRepository by lazy {
        SettingsRepository(
            PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") },
        )
    }
    val settings: StateFlow<Settings> by lazy {
        settingsRepository.settings.stateIn(scope, SharingStarted.Eagerly, Settings())
    }

    val queue = PlaybackQueue(::recordRecent)
    val connectivity = Connectivity(context)
    val problem = MutableStateFlow<PlaybackProblem?>(null)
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

    private var favoritesCheckedAt = 0L

    fun recordRecent(channel: Channel) {
        scope.launch { library.addRecent(channel) }
    }

    fun recordResult(channel: Channel, problem: PlaybackProblem?) {
        if (problem == PlaybackProblem.Offline) return
        alternatives.record(channel, playable = problem == null)
        scope.launch { library.setProblem(channel, problem?.name) }
    }

    fun checkFavorites() {
        val now = SystemClock.elapsedRealtime()
        if (favoritesCheckedAt != 0L && now - favoritesCheckedAt < FAVORITES_CHECK_MS) return
        favoritesCheckedAt = now
        scope.launch {
            library.favorites.first().filter { it.playlist.toHttpUrlOrNull() != null }
                .map { PlaylistSource(it.provider, it.playlist) }
                .distinct()
                .forEach { source ->
                    val result = playlists.load(listOf(source))
                    if (result.fromCache || result.failed > 0) {
                        favoritesCheckedAt = 0L
                    } else {
                        library.refreshFavorites(result.channels)
                    }
                }
        }
    }

    private companion object {
        const val CHANNEL_DETAILS = "https://raw.githubusercontent.com/kusl/freetv/channel-data/channels"
        const val FAVORITES_CHECK_MS = 60 * 60 * 1000L
        const val PLAYLIST_CACHE_BYTES = 32L * 1024 * 1024
    }
}
