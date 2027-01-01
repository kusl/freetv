package io.github.kusl.freetv.playlist

import kotlinx.serialization.Serializable

@Serializable
data class Channel(
    val name: String,
    val url: String,
    val logo: String = "",
    val headers: Map<String, String> = emptyMap(),
    val mimeType: String? = null,
    val provider: String = "",
    val playlist: String = "",
    val categories: List<String> = emptyList(),
)
