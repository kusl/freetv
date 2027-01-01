package io.github.kusl.freetv.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime
import androidx.media3.exoplayer.analytics.PlaybackStats
import androidx.media3.exoplayer.analytics.PlaybackStatsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import io.github.kusl.freetv.log.AppLog
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import java.io.IOException

@UnstableApi
internal class PlaybackLogger : AnalyticsListener {
    private var bufferingSince = 0L
    private var starting = true

    override fun onMediaItemTransition(eventTime: EventTime, mediaItem: MediaItem?, reason: Int) {
        starting = true
        mediaItem?.channel?.let { channel ->
            val origin = channel.provider.ifEmpty { "custom link" }
            val headers = if (channel.headers.isEmpty()) "" else " with ${channel.headers.keys.joinToString()}"
            AppLog.info("Player", "Opening ${channel.name} from $origin at ${channel.url}$headers")
        }
    }

    override fun onPlaybackStateChanged(eventTime: EventTime, state: Int) {
        when (state) {
            Player.STATE_BUFFERING -> bufferingSince = SystemClock.elapsedRealtime()
            Player.STATE_READY -> {
                val waited = (SystemClock.elapsedRealtime() - bufferingSince).milliseconds
                val duration = waited.toString(DurationUnit.SECONDS, 1)
                if (starting) {
                    AppLog.info("Player", "Ready after $duration")
                } else if (waited >= NOTABLE_STALL) {
                    AppLog.info("Player", "Stalled for $duration")
                }
                starting = false
            }
            Player.STATE_ENDED -> AppLog.info("Player", "The stream ended")
        }
    }

    override fun onVideoInputFormatChanged(
        eventTime: EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) = AppLog.info("Player", "Video ${format.summary()}")

    override fun onAudioInputFormatChanged(
        eventTime: EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) = AppLog.info("Player", "Audio ${format.summary()}")

    override fun onDroppedVideoFrames(eventTime: EventTime, droppedFrames: Int, elapsedMs: Long) =
        AppLog.info("Player", "Dropped $droppedFrames frames in ${elapsedMs}ms")

    override fun onLoadError(
        eventTime: EventTime,
        loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData,
        error: IOException,
        wasCanceled: Boolean,
    ) = AppLog.warn("Player", "${mediaLoadData.kind()} did not load from ${loadEventInfo.uri}", error)

    override fun onPlayerError(eventTime: EventTime, error: PlaybackException) =
        AppLog.error("Player", "Playback failed with ${error.errorCodeName}", error)

    private fun MediaLoadData.kind() = when (dataType) {
        C.DATA_TYPE_MANIFEST -> "The manifest"
        C.DATA_TYPE_DRM -> "The key"
        else -> "Media"
    }

    private companion object {
        val NOTABLE_STALL = 1.seconds
    }
}

@UnstableApi
internal fun sessionLogger() = PlaybackStatsListener(false) { eventTime, stats -> logSession(eventTime, stats) }

@UnstableApi
private fun logSession(eventTime: EventTime, stats: PlaybackStats) {
    val timeline = eventTime.timeline
    val channel = if (timeline.isEmpty) {
        null
    } else {
        timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem.channel
    }
    val details = listOfNotNull(
        "watched for ${stats.totalPlayTimeMs.milliseconds.toString(DurationUnit.SECONDS)}",
        stats.meanJoinTimeMs.takeIf { it != C.TIME_UNSET }?.let {
            "started in ${it.milliseconds.toString(DurationUnit.SECONDS, 1)}"
        },
        stats.meanVideoFormatHeight.takeIf { it > 0 }?.let { "mostly ${it}p" },
        "${stats.totalRebufferCount} stalls",
        "${stats.totalDroppedFrames} dropped frames",
        "${stats.fatalErrorCount} failures",
    )
    AppLog.info("Player", "Closed ${channel?.name ?: "the channel"}: ${details.joinToString()}")
}

@UnstableApi
internal fun Format.summary(): String = listOfNotNull(
    if (width > 0 && height > 0) "${width}x$height" else null,
    (codecs ?: sampleMimeType)?.substringAfterLast('/'),
    frameRate.takeIf { it > 0 }?.let { "${Math.round(it)} fps" },
    bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" },
    sampleRate.takeIf { it > 0 }?.let { "$it Hz" },
    channelCount.takeIf { it > 0 }?.let { "$it ch" },
    language?.takeUnless { it == C.LANGUAGE_UNDETERMINED },
).joinToString(", ")
