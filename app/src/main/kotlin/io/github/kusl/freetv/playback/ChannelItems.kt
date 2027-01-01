package io.github.kusl.freetv.playback

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.channelLabel
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val CHANNEL = "io.github.kusl.freetv.channel"

internal val MediaItem.channel: Channel?
    get() = requestMetadata.extras?.getString(CHANNEL)?.let { Json.decodeFromString<Channel>(it) }

@OptIn(UnstableApi::class)
internal fun Channel.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(url)
    .setUri(url)
    .setMimeType(streamMimeType())
    .setRequestMetadata(
        MediaItem.RequestMetadata.Builder()
            .setMediaUri(url.toUri())
            .setExtras(Bundle().apply { putString(CHANNEL, Json.encodeToString(this@toMediaItem)) })
            .build(),
    )
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(channelLabel(name).title)
            .setArtworkUri(logo.takeIf(String::isNotBlank)?.toUri())
            .setMediaType(MediaMetadata.MEDIA_TYPE_TV_CHANNEL)
            .build(),
    )
    .build()

@OptIn(UnstableApi::class)
internal fun Channel.streamMimeType(): String? {
    mimeType?.let { return it }
    val file = url.toHttpUrlOrNull()?.pathSegments?.lastOrNull(String::isNotEmpty).orEmpty()
    return when (file.substringAfterLast('.', "").lowercase()) {
        "m3u8", "m3u" -> MimeTypes.APPLICATION_M3U8
        "mpd" -> MimeTypes.APPLICATION_MPD
        "mp4", "m4v" -> MimeTypes.VIDEO_MP4
        "webm" -> MimeTypes.VIDEO_WEBM
        "mkv" -> MimeTypes.VIDEO_MATROSKA
        "ts" -> MimeTypes.VIDEO_MP2T
        "mp3" -> MimeTypes.AUDIO_MPEG
        "aac" -> MimeTypes.AUDIO_AAC
        else -> null
    }
}
