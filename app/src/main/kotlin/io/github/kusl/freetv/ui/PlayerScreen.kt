package io.github.kusl.freetv.ui

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.media.AudioManager
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAndroidRect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import io.github.kusl.freetv.AppContainer
import io.github.kusl.freetv.R
import io.github.kusl.freetv.log.AppLog
import io.github.kusl.freetv.playback.CastProblem
import io.github.kusl.freetv.playback.CastRoute
import io.github.kusl.freetv.playback.CastStatus
import io.github.kusl.freetv.playback.LocalNetwork
import io.github.kusl.freetv.playback.QueueState
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.channelLabel
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.util.Locale

@OptIn(UnstableApi::class)
private enum class VideoZoom(@DrawableRes val icon: Int, val resizeMode: Int) {
    Fit(R.drawable.ic_fit_screen, AspectRatioFrameLayout.RESIZE_MODE_FIT),
    Stretch(R.drawable.ic_aspect_ratio, AspectRatioFrameLayout.RESIZE_MODE_FILL),
    Crop(R.drawable.ic_crop_landscape, AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
}

private enum class PlayerDialog { Speed, Audio, Subtitles, Details }

private class Level(@param:DrawableRes val icon: Int, val value: Float)

@Composable
fun PlayerScreen(
    container: AppContainer,
    controller: Player?,
    state: PlayerState,
    queue: QueueState,
    castStatus: CastStatus,
    pictureInPicture: Boolean,
    onBack: () -> Unit,
    onEnterPictureInPicture: () -> Unit,
    onPictureInPictureSource: (Rect?) -> Unit,
) {
    val channel = queue.current
    LaunchedEffect(channel) { if (channel == null) onBack() }
    if (channel == null) return

    val view = LocalView.current
    val keepScreenOn = state.playing && !state.remote
    DisposableEffect(view, keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    val requestAccess = rememberLocalNetworkAccess(channel.url, castStatus, retry = container.playback::reload)
    val playbackProblem by container.problem.collectAsStateWithLifecycle()
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val pictureInPictureSource = bounds.takeIf { keepScreenOn && it?.isEmpty == false }
    DisposableEffect(pictureInPictureSource) {
        onPictureInPictureSource(pictureInPictureSource)
        onDispose { onPictureInPictureSource(null) }
    }
    if (!state.remote) ImmersiveScreen()
    RestoreWindow()

    var controls by remember { mutableStateOf(true) }
    var locked by rememberSaveable { mutableStateOf(false) }
    var zoom by rememberSaveable { mutableStateOf(VideoZoom.Fit) }
    var dialog by rememberSaveable { mutableStateOf<PlayerDialog?>(null) }
    var interaction by remember { mutableIntStateOf(0) }
    val reconnecting = state.failed && !state.remote && playbackProblem == null
    val problemText = when {
        state.remote && castStatus.problem != null -> castText(castStatus)
        !state.failed || reconnecting -> null
        else -> stringResource(playbackProblem?.text ?: R.string.NotStream)
    }
    val problem = problemText != null
    val waiting = (state.buffering || reconnecting) && !problem
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(channel, waiting) {
        slow = false
        if (waiting) {
            delay(8.seconds)
            slow = true
        }
    }
    LaunchedEffect(problem) { if (problem) locked = false }
    val alternative by produceState<Channel?>(null, channel, problem) {
        value = if (problem) container.alternatives.find(channel, queue.channels) else null
    }
    val pinned = state.remote || problem || dialog != null || !state.playing

    LaunchedEffect(controls, interaction, pinned) {
        if (controls && !pinned) {
            delay(4.seconds)
            controls = false
        }
    }

    val focus = remember { FocusRequester() }
    val visible = controls || (pinned && !locked)
    LaunchedEffect(visible) { if (!visible) focus.requestFocus() }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .focusRequester(focus)
                .playerKeys(controller, state, locked, visible) {
                    controls = true
                    interaction++
                }
                .focusable(),
        ) {
            if (!state.remote) {
                VideoSurface(controller, zoom, onBounds = { bounds = it })
                if (!pictureInPicture) {
                    PlayerGestures(controller, state, locked, onToggle = {
                        controls = !controls
                        interaction++
                    })
                }
            }
            if (pictureInPicture) return@Box
            if (state.remote) CastPanel(controller, state, queue, castStatus)
            if (waiting) {
                val note = if (reconnecting) R.string.reconnecting else R.string.slow_start.takeIf { slow }
                WaitingPanel(note?.let { stringResource(it) })
            }
            if (locked) {
                if (controls) {
                    IconAction(
                        R.drawable.ic_lock,
                        R.string.unlock_controls,
                        {
                            locked = false
                            interaction++
                        },
                        Modifier.safeDrawingPadding().padding(8.dp),
                    )
                }
                return@Box
            }
            if (controls || pinned) {
                TopControls(
                    title = channelLabel(channel.name).title,
                    castAvailable = container.castAvailable,
                    live = state.live,
                    onBack = onBack,
                    onDialog = { dialog = it },
                )
                if (!problem) CenterControls(controller, state, waiting)
                if (!state.remote) {
                    BottomControls(
                        controller = controller,
                        state = state,
                        zoom = zoom,
                        onZoom = { zoom = VideoZoom.entries[(zoom.ordinal + 1) % VideoZoom.entries.size] },
                        onLock = {
                            locked = true
                            interaction++
                        },
                        onPictureInPicture = onEnterPictureInPicture,
                        onInteraction = { interaction++ },
                    )
                }
            }
            if (problemText != null) {
                ProblemPanel(
                    text = problemText,
                    onRetry = container.playback::reload,
                    onNext = { controller?.seekToNext() },
                    onAlternative = alternative?.let { other ->
                        {
                            container.alternatives.record(channel, playable = false)
                            container.playback.switchTo(other)
                        }
                    },
                    onAllowAccess = requestAccess,
                )
            }
        }
    }
    controller?.let { player ->
        when (dialog) {
            PlayerDialog.Speed -> SpeedDialog(player) { dialog = null }
            PlayerDialog.Audio -> TrackDialog(player, state, C.TRACK_TYPE_AUDIO) { dialog = null }
            PlayerDialog.Subtitles -> TrackDialog(player, state, C.TRACK_TYPE_TEXT) { dialog = null }
            PlayerDialog.Details -> ChannelDetailsSheet(container, channel, { dialog = null }, player = player)
            null -> Unit
        }
    }
}

@Composable
private fun rememberLocalNetworkAccess(url: String, status: CastStatus, retry: () -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val permission = LocalNetwork.permission ?: return null
    var refused by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        AppLog.info("Cast", if (granted) "Local network access was granted" else "Local network access was refused")
        refused = !granted && activity?.shouldShowRequestPermissionRationale(permission) != true
        if (granted) retry()
    }
    val needed = status.problem == CastProblem.PermissionNeeded || LocalNetwork.isLocal(url)
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(needed) {
        if (needed && !asked && !LocalNetwork.isAllowed(context)) {
            asked = true
            launcher.launch(permission)
        }
    }
    if (!needed || LocalNetwork.isAllowed(context)) return null
    return {
        if (refused) {
            val settings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
            context.startActivity(settings)
        } else {
            launcher.launch(permission)
        }
    }
}

@Composable
private fun RestoreWindow() {
    val activity = LocalActivity.current
    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { window ->
                window.attributes = window.attributes.apply {
                    screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(player: Player?, zoom: VideoZoom, onBounds: (Rect) -> Unit) {
    AndroidView(
        factory = { context ->
            PlayerView(context).apply {
                useController = false
                setKeepContentOnPlayerReset(true)
            }
        },
        modifier = Modifier.fillMaxSize().onGloballyPositioned { onBounds(it.boundsInWindow().roundToIntRect().toAndroidRect()) },
        onRelease = { it.player = null },
        update = {
            it.player = player
            it.resizeMode = zoom.resizeMode
        },
    )
}

@Composable
private fun PlayerGestures(player: Player?, state: PlayerState, locked: Boolean, onToggle: () -> Unit) {
    val activity = LocalActivity.current
    val audio = LocalContext.current.getSystemService(AudioManager::class.java)
    val toggle by rememberUpdatedState(onToggle)
    val current by rememberUpdatedState(state)
    var level by remember { mutableStateOf<Level?>(null) }
    LaunchedEffect(level) {
        delay(1.seconds)
        level = null
    }
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(player, locked) {
                detectTapGestures(
                    onTap = { toggle() },
                    onDoubleTap = {
                        if (!locked) player?.let { if (current.playWhenReady) it.pause() else it.play() }
                    },
                )
            }
            .pointerInput(activity, locked) {
                if (locked) return@pointerInput
                var brightness = false
                var value = 0f
                detectVerticalDragGestures(
                    onDragStart = { start ->
                        brightness = start.x < size.width / 2
                        value = if (brightness) {
                            activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0 } ?: 0.5f
                        } else {
                            audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() /
                                audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                        }
                    },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        value = (value - amount * 1.5f / size.height).coerceIn(0f, 1f)
                        if (brightness) {
                            activity?.window?.let { window ->
                                window.attributes = window.attributes.apply { screenBrightness = value.coerceAtLeast(0.01f) }
                            }
                            level = Level(R.drawable.ic_brightness, value)
                        } else {
                            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * max).roundToInt(), 0)
                            level = Level(R.drawable.ic_volume, value)
                        }
                    },
                )
            },
    ) {
        level?.let {
            Surface(
                Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 64.dp),
                shape = RoundedCornerShape(24.dp),
                color = Color.Black.copy(alpha = 0.6f),
                contentColor = Color.White,
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterVertically,
                ) {
                    Icon(painterResource(it.icon), null, Modifier.size(24.dp))
                    Text(NumberFormat.getPercentInstance().format(it.value))
                }
            }
        }
    }
}

private val revealKeys = setOf(
    Key.DirectionCenter,
    Key.DirectionUp,
    Key.DirectionDown,
    Key.DirectionLeft,
    Key.DirectionRight,
    Key.Enter,
    Key.Tab,
)

private fun Modifier.playerKeys(
    player: Player?,
    state: PlayerState,
    locked: Boolean,
    visible: Boolean,
    onInteraction: () -> Unit,
): Modifier = onKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown || player == null) return@onKeyEvent false
    if (!visible && event.key in revealKeys) {
        onInteraction()
        return@onKeyEvent true
    }
    if (locked) return@onKeyEvent false
    when (event.key) {
        Key.Spacebar, Key.K -> if (state.playWhenReady) player.pause() else player.play()
        Key.PageUp, Key.ChannelUp -> player.seekToNext()
        Key.PageDown, Key.ChannelDown -> player.seekToPrevious()
        else -> return@onKeyEvent false
    }
    onInteraction()
    true
}

@Composable
private fun BoxScope.TopControls(
    title: String,
    castAvailable: Boolean,
    live: Boolean,
    onBack: () -> Unit,
    onDialog: (PlayerDialog) -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.5f))
            .safeDrawingPadding()
            .focusRequester(focus)
            .focusable(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(R.drawable.ic_arrow_left, R.string.navigate_up, onBack)
        Text(
            title,
            Modifier.weight(1f).padding(horizontal = 8.dp),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        IconAction(R.drawable.ic_info, R.string.details, { onDialog(PlayerDialog.Details) })
        if (!live) IconAction(R.drawable.ic_speed, R.string.select_playback_speed, { onDialog(PlayerDialog.Speed) })
        IconAction(R.drawable.ic_audio_track, R.string.select_audio_track, { onDialog(PlayerDialog.Audio) })
        IconAction(R.drawable.ic_subtitle_track, R.string.select_subtitle_track, { onDialog(PlayerDialog.Subtitles) })
        CastButton(castAvailable)
    }
}

@Composable
private fun BoxScope.CenterControls(player: Player?, state: PlayerState, waiting: Boolean) {
    if (player == null) return
    Row(
        Modifier.align(Alignment.Center),
        horizontalArrangement = Arrangement.spacedBy(if (state.remote) 32.dp else 72.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(R.drawable.ic_skip_previous, R.string.previous_channel, player::seekToPrevious)
        if (waiting) Spacer(Modifier.size(48.dp)) else PlayPauseAction(player, state)
        IconAction(R.drawable.ic_skip_next, R.string.next_channel, player::seekToNext)
    }
}

@Composable
private fun BoxScope.BottomControls(
    controller: Player?,
    state: PlayerState,
    zoom: VideoZoom,
    onZoom: () -> Unit,
    onLock: () -> Unit,
    onPictureInPicture: () -> Unit,
    onInteraction: () -> Unit,
) {
    val activity = LocalActivity.current
    val configuration = LocalConfiguration.current
    val packageManager = LocalContext.current.packageManager
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.5f))
            .safeDrawingPadding()
            .padding(horizontal = 8.dp),
    ) {
        if (controller != null && state.seekable) SeekBar(controller, onInteraction)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(R.drawable.ic_lock_open, R.string.lock_controls, onLock)
            IconAction(
                zoom.icon,
                R.string.video_zoom,
                {
                    onZoom()
                    onInteraction()
                },
            )
            if (packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                IconAction(R.drawable.ic_pip, R.string.pip_description, onPictureInPicture)
            }
            Spacer(Modifier.weight(1f))
            if (state.live) Text(stringResource(R.string.live), style = MaterialTheme.typography.labelLarge)
            if (configuration.smallestScreenWidthDp < 600) {
                IconAction(
                    R.drawable.ic_screen_rotation,
                    R.string.screen_rotation,
                    {
                        activity?.requestedOrientation =
                            if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            }
                    },
                )
            }
        }
    }
}

@Composable
private fun SeekBar(player: Player, onInteraction: () -> Unit) {
    var position by remember(player) { mutableLongStateOf(player.currentPosition) }
    var dragged by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            delay(500.milliseconds)
        }
    }
    val duration = player.duration.coerceAtLeast(1)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(formatTime(dragged?.toLong() ?: position), style = MaterialTheme.typography.labelMedium)
        ValueSlider(
            value = dragged ?: position.toFloat().coerceIn(0f, duration.toFloat()),
            onValueChange = {
                dragged = it
                onInteraction()
            },
            onValueChangeFinished = {
                dragged?.let { target ->
                    position = target.toLong()
                    player.seekTo(target.toLong())
                }
                dragged = null
            },
            range = 0f..duration.toFloat(),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(formatTime(duration), style = MaterialTheme.typography.labelMedium)
    }
}

private fun formatTime(millis: Long): String {
    val seconds = millis / 1000
    return String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
}

@Composable
private fun BoxScope.CastPanel(player: Player?, state: PlayerState, queue: QueueState, status: CastStatus) {
    val channel = queue.current ?: return
    Column(
        Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 80.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ChannelLogo(channel.logo, 96.dp)
        if (status.problem == null) Text(castText(status), textAlign = TextAlign.Center)
    }
    if (player != null && state.maxVolume > 0 && player.isCommandAvailable(Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS)) {
        var dragged by remember { mutableFloatStateOf(-1f) }
        Row(
            Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(24.dp).widthIn(max = 480.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_volume), stringResource(R.string.volume), Modifier.size(24.dp))
            ValueSlider(
                value = if (dragged >= 0) dragged else state.volume.toFloat(),
                onValueChange = { dragged = it },
                onValueChangeFinished = {
                    player.setDeviceVolume(dragged.roundToInt(), 0)
                    dragged = -1f
                },
                range = 0f..state.maxVolume.toFloat(),
                modifier = Modifier.weight(1f).padding(start = 16.dp),
            )
        }
    }
}

@Composable
private fun BoxScope.WaitingPanel(text: String?) {
    CircularProgressIndicator(Modifier.align(Alignment.Center), Color.White)
    text?.let {
        Text(
            it,
            Modifier.align(Alignment.Center).padding(start = 32.dp, top = 112.dp, end = 32.dp),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BoxScope.ProblemPanel(
    text: String,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    onAlternative: (() -> Unit)?,
    onAllowAccess: (() -> Unit)?,
) {
    Column(
        Modifier.align(Alignment.Center).padding(32.dp).widthIn(max = 480.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        when {
            onAllowAccess != null -> Button(onAllowAccess) { Text(stringResource(R.string.allow_access)) }
            onAlternative != null -> Button(onAlternative) { Text(stringResource(R.string.another_stream)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedButton(onRetry) { Text(stringResource(R.string.retry), color = Color.White) }
            OutlinedButton(onNext) { Text(stringResource(R.string.next_channel), color = Color.White) }
        }
    }
}

@Composable
internal fun castText(status: CastStatus): String {
    @StringRes val text = when (status.problem) {
        CastProblem.PermissionNeeded -> R.string.cast_permission
        CastProblem.NoLocalNetwork -> R.string.cast_no_network
        CastProblem.PhoneUnreachable -> R.string.cast_unreachable
        CastProblem.Unplayable -> R.string.cast_unplayable
        null -> if (status.route == CastRoute.Relay) R.string.cast_relay else R.string.cast_direct
    }
    return stringResource(text)
}
