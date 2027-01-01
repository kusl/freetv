package io.github.kusl.freetv.playlist

data class PlaylistSource(val provider: String, val url: String) {
    val label: String get() = "$provider ${url.substringAfterLast('/')}"
}
