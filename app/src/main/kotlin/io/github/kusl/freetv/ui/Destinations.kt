package io.github.kusl.freetv.ui

import androidx.navigation3.runtime.NavKey
import io.github.kusl.freetv.catalog.CatalogKind
import kotlinx.serialization.Serializable

@Serializable
data object HomeKey : NavKey

@Serializable
data class ChannelsKey(val kind: CatalogKind, val code: String) : NavKey

@Serializable
data object PlayerKey : NavKey

@Serializable
data class WebKey(val title: String, val url: String) : NavKey

@Serializable
data object SettingsKey : NavKey

@Serializable
data object LogsKey : NavKey
