package io.github.kusl.freetv.relay

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.ByteString.Companion.encodeUtf8

internal class RelayUrls(private val prefix: String) {
    private val directories = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>) = size > MAX_DIRECTORIES
    }

    fun toRelay(upstream: HttpUrl): String {
        val address = upstream.newBuilder().fragment(null).build().toString()
        val split = address.substringBefore('?').lastIndexOf('/') + 1
        val directory = address.substring(0, split)
        val id = directory.encodeUtf8().sha256().hex().take(ID_LENGTH)
        synchronized(directories) { directories[id] = directory }
        return "$prefix/$id/${address.substring(split)}"
    }

    fun toUpstream(id: String, rest: String): HttpUrl? {
        val directory = synchronized(directories) { directories[id] } ?: return null
        return (directory + rest).toHttpUrlOrNull()?.takeIf { url ->
            url.toString().startsWith(directory) && url.pathSegments.none { ".." in it.split('/', '\\') }
        }
    }

    private companion object {
        const val MAX_DIRECTORIES = 4096
        const val ID_LENGTH = 24
    }
}
