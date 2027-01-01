package io.github.kusl.freetv.playback

import android.content.Context
import android.net.wifi.WifiManager
import android.os.PowerManager
import androidx.core.net.toUri
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.MediaError
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.images.WebImage
import io.github.kusl.freetv.log.AppLog
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.channelLabel
import io.github.kusl.freetv.relay.RelayServer
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.io.IOException

enum class CastRoute { Direct, Relay }

enum class CastProblem { PermissionNeeded, NoLocalNetwork, PhoneUnreachable, Unplayable }

data class CastStatus(val route: CastRoute? = null, val problem: CastProblem? = null)

interface RelayMemory {
    fun needsRelay(url: String): Boolean
    fun remember(url: String)
}

@UnstableApi
internal class CastRouter(
    private val context: Context,
    private val client: OkHttpClient,
    private val memory: RelayMemory,
    private val status: MutableStateFlow<CastStatus>,
    private val scope: CoroutineScope,
    private val alwaysRelay: () -> Boolean,
    private val reload: (Channel) -> Unit,
    private val createRelay: () -> RelayServer?,
    private val isRelayAllowed: () -> Boolean = { LocalNetwork.isAllowed(context) },
) : RemoteMediaClient.Callback(), MediaItemConverter, SessionManagerListener<CastSession> {
    private val fallback = DefaultMediaItemConverter()
    private val wakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "freetv:relay")
        .apply { setReferenceCounted(false) }
    private val wifiLock = context.getSystemService(WifiManager::class.java)
        .createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "freetv:relay")
        .apply { setReferenceCounted(false) }

    private var remote: RemoteMediaClient? = null
    private var relay: RelayServer? = null
    private var active: ActiveStream? = null
    private var watchdog: Job? = null

    private class ActiveStream(val channel: Channel, val url: String, val route: CastRoute, val retried: Boolean) {
        var started = false
        var failed = false
    }

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val channel = mediaItem.channel ?: return fallback.toMediaQueueItem(mediaItem)
        val stream = route(channel)
        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, channelLabel(channel.name).title)
            if (channel.logo.isNotBlank()) addImage(WebImage(channel.logo.toUri()))
        }
        val type = channel.streamMimeType() ?: MimeTypes.APPLICATION_M3U8
        val live = type == MimeTypes.APPLICATION_M3U8 || type == MimeTypes.APPLICATION_MPD || type == MimeTypes.VIDEO_MP2T
        val info = MediaInfo.Builder(channel.url)
            .setContentUrl(stream.url)
            .setContentType(type)
            .setStreamType(if (live) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
            .setMetadata(metadata)
            .setCustomData(JSONObject().put(CHANNEL, Json.encodeToString(channel)))
            .build()
        return MediaQueueItem.Builder(info).build()
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem {
        val encoded = mediaQueueItem.media?.customData?.optString(CHANNEL).orEmpty()
        if (encoded.isEmpty()) return fallback.toMediaItem(mediaQueueItem)
        return Json.decodeFromString<Channel>(encoded).toMediaItem()
    }

    private fun route(channel: Channel): ActiveStream {
        val previous = active?.takeIf { it.channel == channel }
        val fellBack = previous?.retried == true
        val wantsRelay = fellBack || alwaysRelay() || channel.headers.isNotEmpty() || memory.needsRelay(channel.url)
        val relayUrl = if (wantsRelay) openRelay(channel) else null
        val stream = if (relayUrl != null) {
            ActiveStream(channel, relayUrl, CastRoute.Relay, fellBack)
        } else {
            if (!wantsRelay) status.value = CastStatus(CastRoute.Direct)
            closeRelay()
            ActiveStream(channel, channel.url, CastRoute.Direct, retried = wantsRelay)
        }
        active = stream
        AppLog.info("Cast", "${channel.name}: ${stream.route.name.lowercase()} route")
        watch(stream)
        return stream
    }

    private fun openRelay(channel: Channel): String? {
        if (!isRelayAllowed()) {
            AppLog.warn("Cast", "The relay needs local network access")
            status.value = CastStatus(CastRoute.Direct, CastProblem.PermissionNeeded)
            return null
        }
        return try {
            val server = relay ?: createRelay()
            if (server == null) {
                AppLog.warn("Cast", "No local network address for the relay")
                status.value = CastStatus(CastRoute.Direct, CastProblem.NoLocalNetwork)
                return null
            }
            relay = server
            wakeLock.acquire(WAKE_LOCK_MS)
            wifiLock.acquire()
            server.open(channel.url, channel.headers).also { status.value = CastStatus(CastRoute.Relay) }
        } catch (error: IOException) {
            AppLog.warn("Cast", "The relay cannot start", error)
            status.value = CastStatus(CastRoute.Direct, CastProblem.NoLocalNetwork)
            null
        }
    }

    private fun watch(stream: ActiveStream) {
        watchdog?.cancel()
        watchdog = scope.launch {
            delay(START_TIMEOUT)
            if (!stream.started) {
                AppLog.warn("Cast", "${stream.channel.name}: the TV did not start playing in time")
                fail(stream)
            }
        }
    }

    private fun fail(stream: ActiveStream) {
        if (stream !== active || stream.failed) return
        stream.failed = true
        watchdog?.cancel()
        if (stream.route == CastRoute.Direct && !stream.retried && !stream.started) {
            AppLog.info("Cast", "${stream.channel.name}: trying again through the phone")
            active = ActiveStream(stream.channel, stream.url, CastRoute.Relay, retried = true)
            reload(stream.channel)
            return
        }
        val known = status.value.problem
        val problem = when {
            known != null -> known
            stream.route == CastRoute.Relay && relay?.requestCount == 0L -> CastProblem.PhoneUnreachable
            else -> CastProblem.Unplayable
        }
        AppLog.warn("Cast", "${stream.channel.name}: $problem")
        status.value = CastStatus(stream.route, problem)
    }

    override fun onStatusUpdated() {
        val media = remote?.mediaStatus ?: return
        val stream = active ?: return
        val loaded = media.mediaInfo?.contentUrl
        if (loaded != null && loaded != stream.url) return
        when (media.playerState) {
            MediaStatus.PLAYER_STATE_PLAYING -> if (!stream.started) {
                stream.started = true
                stream.failed = false
                watchdog?.cancel()
                status.value = CastStatus(stream.route)
                AppLog.info("Cast", "${stream.channel.name}: playing, ${stream.route.name.lowercase()} route")
                if (stream.route == CastRoute.Relay && stream.retried) memory.remember(stream.channel.url)
            }
            MediaStatus.PLAYER_STATE_IDLE -> if (loaded != null && media.idleReason == MediaStatus.IDLE_REASON_ERROR) {
                fail(stream)
            }
        }
    }

    override fun onMediaError(error: MediaError) {
        AppLog.warn("Cast", "Receiver error ${error.type} ${error.detailedErrorCode} ${error.reason.orEmpty()}")
        if (error.type == MediaError.ERROR_TYPE_LOAD_FAILED) active?.let(::fail)
    }

    fun close() {
        attach(null)
        closeRelay()
        watchdog?.cancel()
        active = null
        status.value = CastStatus()
    }

    private fun closeRelay() {
        relay?.close()
        relay = null
        if (wakeLock.isHeld) wakeLock.release()
        if (wifiLock.isHeld) wifiLock.release()
    }

    fun attach(session: CastSession?) {
        remote?.unregisterCallback(this)
        remote = session?.remoteMediaClient?.also { it.registerCallback(this) }
    }

    override fun onSessionStarting(session: CastSession) = AppLog.info("Cast", "Session starting")

    override fun onSessionStarted(session: CastSession, sessionId: String) {
        AppLog.info("Cast", "Session started on ${session.castDevice?.modelName}")
        attach(session)
    }

    override fun onSessionStartFailed(session: CastSession, error: Int) =
        AppLog.warn("Cast", "Session start failed with $error")

    override fun onSessionEnding(session: CastSession) = Unit

    override fun onSessionEnded(session: CastSession, error: Int) {
        AppLog.info("Cast", "Session ended with $error")
        close()
    }

    override fun onSessionResuming(session: CastSession, sessionId: String) = Unit

    override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
        AppLog.info("Cast", "Session resumed")
        attach(session)
    }

    override fun onSessionResumeFailed(session: CastSession, error: Int) =
        AppLog.warn("Cast", "Session resume failed with $error")

    override fun onSessionSuspended(session: CastSession, reason: Int) =
        AppLog.warn("Cast", "Session suspended with $reason")

    private companion object {
        const val CHANNEL = "freetvChannel"
        const val WAKE_LOCK_MS = 6 * 60 * 60 * 1000L
        val START_TIMEOUT = 25.seconds
    }
}
