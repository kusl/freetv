package io.github.kusl.freetv.playlist

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val webDomains = listOf("youtube.com", "youtu.be", "youtube-nocookie.com", "televizeseznam.cz")

internal fun webPlaybackUrl(input: String): String? {
    val value = input.trim()
    val url = when {
        value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true) -> value
        value.startsWith("//") -> "https:$value"
        else -> "https://$value"
    }
    val host = url.toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() }?.host ?: return null
    return url.takeIf { webDomains.any { domain -> host == domain || host.endsWith(".$domain") } }
}
