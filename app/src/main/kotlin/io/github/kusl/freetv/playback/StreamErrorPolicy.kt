package io.github.kusl.freetv.playback

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo

@UnstableApi
internal class StreamErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorInfo): Long {
        val status = (loadErrorInfo.exception as? InvalidResponseCodeException)?.responseCode
        val permanent = status in 400..499 && status != 408 && status != 429
        return if (permanent && loadErrorInfo.errorCount > 1) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
    }
}
