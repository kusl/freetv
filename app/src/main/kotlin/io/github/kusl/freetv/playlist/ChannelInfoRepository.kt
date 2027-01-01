package io.github.kusl.freetv.playlist

import io.github.kusl.freetv.log.AppLog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale

@Serializable
data class ChannelInfo(
    val name: String = "",
    val aliases: List<String> = emptyList(),
    val network: String = "",
    val owners: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val launched: String = "",
    val closed: String = "",
    val replacedBy: String = "",
    val website: String = "",
)

class ChannelInfoRepository(
    private val client: OkHttpClient,
    private val address: String,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val format = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var latest: Pair<String, Map<String, ChannelInfo>>? = null

    suspend fun find(channel: Channel): ChannelInfo? {
        val country = channel.countryCode ?: return null
        val stations = lock.withLock {
            latest?.takeIf { it.first == country }?.second
                ?: withContext(dispatcher) { attempt(country, null) ?: attempt(country, CacheControl.FORCE_CACHE) }
                    ?.also { latest = country to it }
        }
        return stations?.get(channel.stationId)
    }

    private fun attempt(country: String, control: CacheControl?): Map<String, ChannelInfo>? = try {
        val request = Request.Builder().url("$address/$country.json").apply { control?.let(::cacheControl) }.build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            format.decodeFromString<Map<String, ChannelInfo>>(response.body.string())
        }
    } catch (error: IOException) {
        if (control == null) AppLog.warn("Details", "No details for $country", error)
        null
    } catch (error: SerializationException) {
        AppLog.warn("Details", "The details for $country cannot be read", error)
        null
    }
}

internal val Channel.countryCode: String?
    get() = stationId.substringAfterLast('.', "").lowercase(Locale.ROOT).takeIf { it.length == 2 }
