package io.github.kusl.freetv.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import io.github.kusl.freetv.R
import kotlin.math.roundToInt
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun SpeedDialog(player: Player, onDismiss: () -> Unit) {
    var speed by remember { mutableFloatStateOf(player.playbackParameters.speed) }
    fun apply(value: Float) {
        speed = (value * 10).roundToInt() / 10f
        player.setPlaybackSpeed(speed)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.select_playback_speed)) },
        text = {
            Column {
                Text(NumberFormat.getNumberInstance().apply { minimumFractionDigits = 1 }.format(speed) + "×")
                ValueSlider(speed, 0.2f..4f, ::apply)
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.okay)) } },
        dismissButton = { TextButton({ apply(1f) }) { Text(stringResource(R.string.reset_speed)) } },
    )
}

@Composable
internal fun TrackDialog(player: Player, state: PlayerState, type: Int, onDismiss: () -> Unit) {
    val audio = type == C.TRACK_TYPE_AUDIO
    val groups = remember(player, type, state.revision) {
        player.currentTracks.groups.filter { it.type == type && it.isSupported }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (audio) R.string.select_audio_track else R.string.select_subtitle_track)) },
        text = {
            if (groups.isEmpty()) {
                Text(stringResource(if (audio) R.string.no_audio_tracks_found else R.string.no_subtitle_tracks_found))
                return@AlertDialog
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                groups.forEachIndexed { index, group ->
                    val format = group.getTrackFormat(0)
                    val number = if (audio) R.string.audio_track_number else R.string.subtitle_track_number
                    val name = format.label?.takeIf(String::isNotBlank) ?: stringResource(number, index + 1)
                    val language = format.language?.takeUnless { it.isBlank() || it == "und" }
                        ?.let { Locale.forLanguageTag(it).displayLanguage }
                    TrackRow(listOfNotNull(name, language).distinct().joinToString(" - "), group.isSelected) {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(type, false)
                            .setOverrideForType(
                                TrackSelectionOverride(
                                    group.mediaTrackGroup,
                                    (0 until group.length).filter(group::isTrackSupported),
                                ),
                            )
                            .build()
                        onDismiss()
                    }
                }
                TrackRow(R.string.disable, groups.none { it.isSelected }) {
                    player.trackSelectionParameters =
                        player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, true).build()
                    onDismiss()
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.okay)) } },
    )
}

@Composable
private fun TrackRow(@StringRes name: Int, selected: Boolean, onClick: () -> Unit) =
    TrackRow(stringResource(name), selected, onClick)

@Composable
private fun TrackRow(name: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        selected = selected,
        onClick = onClick,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { RadioButton(selected, onClick = null) },
        content = { Text(name) },
    )
}
