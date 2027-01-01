package io.github.kusl.freetv.playback

import androidx.annotation.StringRes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import io.github.kusl.freetv.R
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

enum class PlaybackProblem(@param:StringRes val text: Int) {
    Gone(R.string.problem_gone),
    Refused(R.string.problem_refused),
    ServerError(R.string.problem_server),
    Offline(R.string.problem_offline),
    Unreachable(R.string.problem_unreachable),
    TimedOut(R.string.problem_timeout),
    Insecure(R.string.problem_insecure),
    Unsupported(R.string.problem_unsupported),
    Protected(R.string.problem_protected),
    Unknown(R.string.NotStream),
}

@UnstableApi
internal fun problemOf(error: PlaybackException, online: Boolean): PlaybackProblem {
    val network = error.errorCode / 1000 == NETWORK_ERRORS
    if (network && !online) return PlaybackProblem.Offline
    return generateSequence<Throwable>(error) { it.cause }.take(MAX_CAUSES).firstNotNullOfOrNull { cause ->
        when (cause) {
            is InvalidResponseCodeException -> statusProblem(cause.responseCode)
            is SSLException -> PlaybackProblem.Insecure
            is SocketTimeoutException -> PlaybackProblem.TimedOut
            is UnknownHostException, is ConnectException, is NoRouteToHostException -> PlaybackProblem.Unreachable
            else -> null
        }
    } ?: when (error.errorCode / 1000) {
        NETWORK_ERRORS -> PlaybackProblem.Unreachable
        PARSING_ERRORS, DECODING_ERRORS -> PlaybackProblem.Unsupported
        DRM_ERRORS -> PlaybackProblem.Protected
        else -> PlaybackProblem.Unknown
    }
}

private fun statusProblem(status: Int) = when (status) {
    404, 410 -> PlaybackProblem.Gone
    408 -> PlaybackProblem.TimedOut
    429, in 500..599 -> PlaybackProblem.ServerError
    else -> PlaybackProblem.Refused
}

private const val NETWORK_ERRORS = 2
private const val PARSING_ERRORS = 3
private const val DECODING_ERRORS = 4
private const val DRM_ERRORS = 6
private const val MAX_CAUSES = 10
