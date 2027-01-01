package io.github.kusl.freetv.playlist

import io.github.kusl.freetv.log.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class PlaylistResult(val channels: List<Channel>, val failed: Int, val fromCache: Boolean)

class PlaylistRepository(
    private val client: OkHttpClient,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun load(sources: List<PlaylistSource>, refresh: Boolean = false): PlaylistResult = coroutineScope {
        val results = sources.map { async(dispatcher) { load(it, refresh) } }.awaitAll()
        PlaylistResult(
            channels = withContext(dispatcher) { results.flatMap { it?.channels.orEmpty() }.distinct() },
            failed = results.count { it == null },
            fromCache = results.any { it?.fromCache == true },
        )
    }

    private fun load(source: PlaylistSource, refresh: Boolean): PlaylistResult? {
        val control = if (refresh) CacheControl.FORCE_NETWORK else null
        val online = attempt(source, control)
        if (online != null) return online
        return attempt(source, CacheControl.FORCE_CACHE)?.copy(fromCache = true)
    }

    private fun attempt(source: PlaylistSource, control: CacheControl?): PlaylistResult? = try {
        val started = System.nanoTime()
        val request = Request.Builder().url(source.url).apply { control?.let(::cacheControl) }.build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException(if (control?.onlyIfCached == true) "No saved copy" else "HTTP ${response.code}")
            }
            val channels = M3uParser.parse(response.body.string(), source.provider, source.url)
            val elapsed = (System.nanoTime() - started) / 1_000_000
            val origin = if (response.networkResponse == null) "cache" else "network"
            AppLog.info("Playlist", "${source.label}: ${channels.size} channels from $origin in ${elapsed}ms")
            PlaylistResult(channels, failed = 0, fromCache = false)
        }
    } catch (error: IOException) {
        AppLog.warn("Playlist", "${source.label} failed: ${error.javaClass.simpleName} ${error.message.orEmpty()}")
        null
    }
}
