package io.github.kusl.freetv.ui

import android.content.res.Resources
import android.icu.text.RelativeDateTimeFormatter
import android.text.format.DateUtils
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.kusl.freetv.AppContainer
import io.github.kusl.freetv.R
import io.github.kusl.freetv.catalog.Catalog
import io.github.kusl.freetv.catalog.CatalogKind
import io.github.kusl.freetv.data.WatchedChannel
import io.github.kusl.freetv.playback.PlaybackProblem
import io.github.kusl.freetv.playback.summary
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.ChannelInfo
import io.github.kusl.freetv.playlist.channelLabel
import io.github.kusl.freetv.playlist.countryCode
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import java.util.Locale

internal data class Fact(@param:StringRes val label: Int, val value: String)

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelDetailsSheet(
    container: AppContainer,
    channel: Channel,
    onDismiss: () -> Unit,
    onPlay: (() -> Unit)? = null,
    player: Player? = null,
) {
    val resources = LocalResources.current
    val openLink = rememberLinkOpener()
    val scope = rememberCoroutineScope()
    var loading by remember(channel) { mutableStateOf(true) }
    val info by produceState<ChannelInfo?>(null, channel) {
        value = container.channelInfo.find(channel)
        loading = false
    }
    val favorites by container.library.favorites.collectAsStateWithLifecycle(emptyList())
    val recent by container.library.recent.collectAsStateWithLifecycle(emptyList())
    val watched = recent.firstOrNull { it.channel.url == channel.url }
    val favorite = favorites.any { it.url == channel.url }
    val stream = remember(channel, player) { player?.streamSummary().orEmpty() }
    val facts = remember(channel, info, resources, stream, watched) {
        channelFacts(channel, info, container.catalog, resources) + streamFacts(channel, stream, watched)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(channel.logo, 64.dp)
                Text(
                    channelLabel(channel.name).title,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                FavoriteAction(favorite) {
                    scope.launch {
                        if (favorite) container.library.removeFavorite(channel) else container.library.addFavorite(channel)
                    }
                }
            }
            watched?.problem?.let { name ->
                PlaybackProblem.entries.firstOrNull { it.name == name }?.let {
                    Text(stringResource(it.text), color = MaterialTheme.colorScheme.error)
                }
            }
            val website = info?.website?.takeIf { it.toHttpUrlOrNull() != null }
            if (onPlay != null || website != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    onPlay?.let { Button(it) { Text(stringResource(R.string.play)) } }
                    website?.let { OutlinedButton({ openLink(it) }) { Text(stringResource(R.string.details_website)) } }
                }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    facts.forEach { fact ->
                        Column {
                            Text(
                                stringResource(fact.label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(fact.value, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
            if (!loading && info == null) {
                Text(
                    stringResource(R.string.details_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

internal fun channelFacts(channel: Channel, info: ChannelInfo?, catalog: Catalog, resources: Resources): List<Fact> {
    val locale = resources.configuration.locales[0]
    val title = channelLabel(channel.name).title
    val categories = info?.categories.orEmpty()
        .ifEmpty { channel.categories.takeIf { catalog.hasCategories(channel.provider) }.orEmpty() }
    return listOf(
        Fact(R.string.details_closed, info?.closed.orEmpty().asDate(locale)),
        Fact(R.string.details_replaced, info?.replacedBy.orEmpty()),
        Fact(
            R.string.details_aliases,
            (listOfNotNull(info?.name) + info?.aliases.orEmpty()).filter { it != title }.distinct().joinToString(),
        ),
        Fact(
            R.string.details_country,
            channel.countryCode?.let { catalog.find(CatalogKind.Country, it, resources)?.title }.orEmpty(),
        ),
        Fact(
            R.string.languages,
            info?.languages.orEmpty().joinToString { catalog.title(CatalogKind.Language, it, resources) },
        ),
        Fact(
            R.string.categories,
            categories.joinToString { catalog.title(CatalogKind.Category, it, resources) },
        ),
        Fact(R.string.details_network, info?.network.orEmpty()),
        Fact(R.string.details_owners, info?.owners.orEmpty().joinToString()),
        Fact(R.string.details_launched, info?.launched.orEmpty().asDate(locale)),
    ).filter { it.value.isNotBlank() }
}

private fun streamFacts(channel: Channel, stream: String, watched: WatchedChannel?): List<Fact> = listOf(
    Fact(R.string.details_stream, stream.ifEmpty { channelLabel(channel.name).resolution.orEmpty() }),
    Fact(R.string.details_source, channel.provider),
    Fact(R.string.details_server, channel.url.toHttpUrlOrNull()?.host.orEmpty()),
    Fact(R.string.details_last_watched, watched?.let { relativeTime(it.playedAt) }.orEmpty()),
).filter { it.value.isNotBlank() }

internal fun relativeTime(time: Long): String {
    val now = System.currentTimeMillis()
    if (now - time < DateUtils.MINUTE_IN_MILLIS) {
        return RelativeDateTimeFormatter.getInstance()
            .format(RelativeDateTimeFormatter.Direction.PLAIN, RelativeDateTimeFormatter.AbsoluteUnit.NOW)
    }
    return DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
}

private fun String.asDate(locale: Locale): String = try {
    val date = LocalDate.parse(this)
    if (date.dayOfYear == 1) {
        date.year.toString()
    } else {
        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
    }
} catch (_: DateTimeParseException) {
    this
}

@OptIn(UnstableApi::class)
private fun Player.streamSummary(): String = listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO).mapNotNull { type ->
    val group = currentTracks.groups.firstOrNull { it.type == type && it.isSelected } ?: return@mapNotNull null
    val playing = (0 until group.length).filter(group::isTrackSelected).map(group::getTrackFormat)
    playing.maxByOrNull { it.height }?.summary()?.ifEmpty { null }
}.joinToString("\n")
