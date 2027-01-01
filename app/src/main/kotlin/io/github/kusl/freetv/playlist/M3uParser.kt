package io.github.kusl.freetv.playlist

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLDecoder

object M3uParser {
    private val attributePattern = Regex("""([\w-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|(\S+))""")
    private val mimeKeys = setOf(
        "http-content-type",
        "content-type",
        "mime-type",
        "mimetype",
        "inputstream.adaptive.manifest_type",
        "inputstream.adaptive.mime_type",
    )

    fun parse(text: String, provider: String = "", playlist: String = ""): List<Channel> {
        val channels = mutableListOf<Channel>()
        var pending = Entry()
        text.lineSequence().forEach { raw ->
            val line = raw.trim().removePrefix("\uFEFF").trim()
            when {
                line.startsWith("#EXTINF:", ignoreCase = true) -> pending = readInfo(line.substringAfter(':'))
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) || line.startsWith("#KODIPROP:", ignoreCase = true) -> {
                    val option = line.substringAfter(':')
                    if ('=' in option) pending.set(option.substringBefore('='), option.substringAfter('='))
                }
                line.isEmpty() || line.startsWith('#') -> Unit
                else -> {
                    pending.toChannel(line, provider, playlist)?.let(channels::add)
                    pending = Entry()
                }
            }
        }
        return channels
    }

    private fun readInfo(info: String): Entry {
        var quote: Char? = null
        val separator = info.indexOfFirst { char ->
            if (char == '"' || char == '\'') {
                if (quote == null) quote = char else if (quote == char) quote = null
            }
            char == ',' && quote == null
        }.let { if (it < 0) info.lastIndexOf(',') else it }
        val metadata = if (separator >= 0) info.substring(0, separator) else info
        val entry = Entry(if (separator >= 0) info.substring(separator + 1).trim() else "")
        attributePattern.findAll(metadata).forEach { match ->
            entry.set(match.groupValues[1], match.groupValues.drop(2).firstOrNull(String::isNotEmpty).orEmpty())
        }
        return entry
    }

    private class Entry(private val name: String = "") {
        private val values = linkedMapOf<String, String>()

        fun set(key: String, value: String) {
            values[key.trim().lowercase()] = value.trim()
        }

        fun toChannel(line: String, provider: String, playlist: String): Channel? {
            val address = line.substringBefore('|').trim()
            val url = if (address.toHttpUrlOrNull() != null) address else webPlaybackUrl(address) ?: return null
            line.substringAfter('|', "").split('&').filter { '=' in it }.forEach { option ->
                set("http-" + option.substringBefore('='), decode(option.substringAfter('=')))
            }
            return Channel(
                name = name.ifBlank { values["tvg-name"].orEmpty().ifBlank { url } },
                url = url,
                logo = values["tvg-logo"].orEmpty(),
                headers = headers(),
                mimeType = values.filterKeys(mimeKeys::contains).values.lastOrNull()?.let(::manifestMimeType),
                provider = provider,
                playlist = playlist,
                categories = values["group-title"].orEmpty().split(';').map(String::trim).filter(String::isNotEmpty),
                id = values["tvg-id"].orEmpty().takeIf(channelIdPattern::matches).orEmpty(),
            )
        }

        private fun headers(): Map<String, String> = buildMap {
            for ((key, value) in this@Entry.values) {
                val header = when (key) {
                    "http-user-agent" -> "User-Agent"
                    "http-referrer", "http-referer" -> "Referer"
                    "http-origin" -> "Origin"
                    else -> continue
                }
                if (isHeaderValue(value)) put(header, value)
            }
        }

        private fun decode(value: String) = try {
            URLDecoder.decode(value, Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            value
        }
    }
}

internal fun isHeaderValue(value: String): Boolean =
    value.isNotBlank() && value.all { it == '\t' || it in ' '..'~' }

internal fun manifestMimeType(value: String): String? = when (value.trim().lowercase()) {
    "hls", "m3u8", "application/x-mpegurl", "application/vnd.apple.mpegurl" -> "application/x-mpegURL"
    "mpd", "dash", "application/dash+xml" -> "application/dash+xml"
    else -> null
}
