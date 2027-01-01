package io.github.kusl.freetv.ui

import android.graphics.Rect
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import io.github.kusl.freetv.AppContainer
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.channelLabel
import io.github.kusl.freetv.playlist.webPlaybackUrl

@Composable
fun FreeTvApp(
    container: AppContainer,
    pictureInPicture: Boolean,
    openPlayer: Boolean,
    onPlayerOpened: () -> Unit,
    onEnterPictureInPicture: () -> Unit,
    onPictureInPictureSource: (Rect?) -> Unit,
) {
    val backStack = rememberNavBackStack(HomeKey)
    val controller by container.playback.controller.collectAsStateWithLifecycle()
    val player = rememberPlayerState(controller)
    val queue by container.queue.state.collectAsStateWithLifecycle()
    val castStatus by container.castStatus.collectAsStateWithLifecycle()
    val onPlayerScreen = backStack.lastOrNull() == PlayerKey

    fun back() {
        if (backStack.lastOrNull() == PlayerKey && !player.remote) container.playback.stop()
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    fun open(channels: List<Channel>, channel: Channel) {
        val web = webPlaybackUrl(channel.url)
        if (web != null) {
            container.recordRecent(channel)
            backStack.add(WebKey(channelLabel(channel.name).title, web))
        } else {
            container.playback.play(channels, channel)
            backStack.add(PlayerKey)
        }
    }

    LaunchedEffect(openPlayer) {
        if (openPlayer) {
            if (container.queue.state.value.current != null && backStack.lastOrNull() != PlayerKey) {
                backStack.add(PlayerKey)
            }
            onPlayerOpened()
        }
    }

    Surface {
        Column {
            val showMini = !onPlayerScreen && player.remote && player.hasMedia && queue.current != null
            val insets = if (showMini) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier
            Box(Modifier.weight(1f).then(insets)) {
                NavDisplay(
                    backStack = backStack,
                    onBack = ::back,
                    entryDecorators = listOf(
                        rememberSaveableStateHolderNavEntryDecorator(),
                        rememberViewModelStoreNavEntryDecorator(),
                    ),
                    entryProvider = entryProvider {
                        entry<HomeKey> {
                            HomeScreen(
                                container = container,
                                onOpenCatalog = { backStack.add(ChannelsKey(it.kind, it.code)) },
                                onOpenChannel = ::open,
                                onOpenSettings = { backStack.add(SettingsKey) },
                            )
                        }
                        entry<ChannelsKey> { key ->
                            ChannelsScreen(container, key, onBack = ::back, onOpenChannel = ::open)
                        }
                        entry<PlayerKey> {
                            PlayerScreen(
                                container = container,
                                controller = controller,
                                state = player,
                                queue = queue,
                                castStatus = castStatus,
                                pictureInPicture = pictureInPicture,
                                onBack = { if (backStack.lastOrNull() == PlayerKey) back() },
                                onEnterPictureInPicture = onEnterPictureInPicture,
                                onPictureInPictureSource = onPictureInPictureSource,
                            )
                        }
                        entry<WebKey> { key -> WebScreen(key, onBack = ::back) }
                        entry<SettingsKey> {
                            SettingsScreen(container, onBack = ::back, onOpenLogs = { backStack.add(LogsKey) })
                        }
                        entry<LogsKey> { LogsScreen(onBack = ::back) }
                    },
                )
            }
            if (showMini) {
                controller?.let {
                    MiniPlayer(it, player, queue, castStatus, onOpen = { backStack.add(PlayerKey) })
                }
            }
        }
    }
}
