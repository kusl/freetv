package io.github.kusl.freetv.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import okhttp3.OkHttpClient

@UnstableApi
internal class ChannelMediaSourceFactory(
    private val context: Context,
    private val client: OkHttpClient,
) : MediaSource.Factory {
    private var drm: DrmSessionManagerProvider? = null
    private var errors: LoadErrorHandlingPolicy = StreamErrorPolicy()

    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider) = apply { drm = provider }

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy) = apply { errors = policy }

    override fun getSupportedTypes(): IntArray = DefaultMediaSourceFactory(context).supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val http = OkHttpDataSource.Factory(client)
            .setDefaultRequestProperties(mediaItem.channel?.headers.orEmpty())
        val factory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http))
        drm?.let(factory::setDrmSessionManagerProvider)
        factory.setLoadErrorHandlingPolicy(errors)
        return factory.createMediaSource(mediaItem)
    }
}
