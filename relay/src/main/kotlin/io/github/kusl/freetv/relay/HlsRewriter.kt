package io.github.kusl.freetv.relay

import okhttp3.HttpUrl

internal object HlsRewriter {
    private val uriAttribute = Regex("""(?<=[:,])([A-Z0-9-]*URI)="([^"]*)"""")

    fun matches(head: String): Boolean = head.removePrefix("\uFEFF").trimStart().startsWith("#EXTM3U")

    fun rewrite(playlist: String, base: HttpUrl, relay: (HttpUrl) -> String): String =
        playlist.removePrefix("\uFEFF").lineSequence().joinToString("\n") { raw ->
            val line = raw.trim()
            when {
                line.isEmpty() -> line
                line.startsWith("#EXT") -> uriAttribute.replace(line) { match ->
                    val (name, value) = match.destructured
                    "$name=\"${base.resolve(value)?.let(relay) ?: value}\""
                }
                line.startsWith('#') -> line
                else -> base.resolve(line)?.let(relay) ?: line
            }
        }
}
