package io.github.kusl.freetv.playback

import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import io.github.kusl.freetv.log.AppLog
import java.io.IOException

@UnstableApi
internal class PlaybackLogger : AnalyticsListener {
    override fun onMediaItemTransition(eventTime: EventTime, mediaItem: MediaItem?, reason: Int) {
        mediaItem?.channel?.let { AppLog.info("Player", "Opening ${it.name} from ${it.provider.ifEmpty { "custom link" }}") }
    }

    override fun onPlaybackStateChanged(eventTime: EventTime, state: Int) {
        val name = when (state) {
            Player.STATE_BUFFERING -> "buffering"
            Player.STATE_READY -> "ready"
            Player.STATE_ENDED -> "ended"
            else -> "idle"
        }
        AppLog.info("Player", "State $name")
    }

    override fun onVideoInputFormatChanged(
        eventTime: EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) = AppLog.info("Player", "Video ${Format.toLogString(format)}")

    override fun onAudioInputFormatChanged(
        eventTime: EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
    ) = AppLog.info("Player", "Audio ${Format.toLogString(format)}")

    override fun onDroppedVideoFrames(eventTime: EventTime, droppedFrames: Int, elapsedMs: Long) =
        AppLog.info("Player", "Dropped $droppedFrames frames in ${elapsedMs}ms")

    override fun onLoadError(
        eventTime: EventTime,
        loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData,
        error: IOException,
        wasCanceled: Boolean,
    ) = AppLog.warn("Player", "Load failed for ${loadEventInfo.uri}: ${error.javaClass.simpleName} ${error.message.orEmpty()}")

    override fun onPlayerError(eventTime: EventTime, error: PlaybackException) =
        AppLog.error("Player", "Playback failed with ${error.errorCodeName}", error)
}
