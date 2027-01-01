package io.github.kusl.freetv.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kusl.freetv.AppContainer
import io.github.kusl.freetv.R
import io.github.kusl.freetv.data.CustomLink
import io.github.kusl.freetv.data.LibraryRepository
import io.github.kusl.freetv.data.WatchedChannel
import io.github.kusl.freetv.log.AppLog
import io.github.kusl.freetv.log.fileTimestamp
import io.github.kusl.freetv.playlist.Channel
import io.github.kusl.freetv.playlist.webPlaybackUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException

@Composable
fun FavoritesTab(
    container: AppContainer,
    snackbar: SnackbarHostState,
    onOpen: (List<Channel>, Channel) -> Unit,
) {
    val library = container.library
    val channels by library.favorites.collectAsStateWithLifecycle(null)
    val failures by library.recentFailures.collectAsStateWithLifecycle(emptySet())
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { container.checkFavorites() }
    val loaded = channels ?: return
    Column {
        BackupBar(
            table = "Favorite",
            importQuestion = R.string.importText,
            hasEntries = loaded.isNotEmpty(),
            snackbar = snackbar,
            export = library::exportFavorites,
            import = library::importFavorites,
            clear = library::clearFavorites,
        )
        if (loaded.isEmpty()) {
            Message(R.drawable.ic_favorite, stringResource(R.string.favorites_empty))
            return@Column
        }
        LibraryGrid(container, loaded, onOpen) { channel, onDetails ->
            ChannelItem(
                channel = channel,
                favorite = true,
                onOpen = { onOpen(loaded, channel) },
                onDetails = onDetails,
                onFavorite = { scope.launch { library.removeFavorite(channel) } },
                supporting = if (channel.url in failures) {
                    { FailureBadge() }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
fun RecentTab(container: AppContainer, onOpen: (List<Channel>, Channel) -> Unit) {
    val library = container.library
    val watched by library.recent.collectAsStateWithLifecycle(null)
    val favorites by library.favorites.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val loaded = watched ?: return
    if (loaded.isEmpty()) {
        Message(R.drawable.ic_history, stringResource(R.string.recent_empty))
        return
    }
    val channels = loaded.map(WatchedChannel::channel)
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.End) {
            IconAction(R.drawable.ic_delete, R.string.btDelete, { confirmClear = true })
        }
        LibraryGrid(container, channels, onOpen) { channel, onDetails ->
            val entry = loaded.first { it.channel.url == channel.url }
            val favorite = favorites.any { it.url == channel.url }
            ChannelItem(
                channel = channel,
                favorite = favorite,
                onOpen = { onOpen(channels, channel) },
                onDetails = onDetails,
                onFavorite = {
                    scope.launch { if (favorite) library.removeFavorite(channel) else library.addFavorite(channel) }
                },
                supporting = {
                    Column {
                        Text(relativeTime(entry.playedAt))
                        if (entry.problem != null) FailureBadge()
                    }
                },
            )
        }
    }
    if (confirmClear) {
        ConfirmDialog(R.string.deleteText, { scope.launch { library.clearRecent() } }, { confirmClear = false })
    }
}

@Composable
private fun LibraryGrid(
    container: AppContainer,
    channels: List<Channel>,
    onOpen: (List<Channel>, Channel) -> Unit,
    item: @Composable (Channel, () -> Unit) -> Unit,
) {
    var details by remember { mutableStateOf<Channel?>(null) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(320.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        items(channels, key = Channel::url) { channel -> item(channel) { details = channel } }
    }
    details?.let { channel ->
        ChannelDetailsSheet(
            container = container,
            channel = channel,
            onDismiss = { details = null },
            onPlay = {
                details = null
                onOpen(channels, channel)
            },
        )
    }
}

@Composable
private fun FailureBadge() = BadgeRow { Badge(R.string.channel_did_not_play, MaterialTheme.colorScheme.errorContainer) }

@Composable
fun LinksTab(
    library: LibraryRepository,
    snackbar: SnackbarHostState,
    onOpen: (List<Channel>, Channel) -> Unit,
) {
    val links by library.customLinks.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<CustomLink?>(null) }
    val loaded = links ?: return
    Column {
        BackupBar(
            table = "Custom",
            importQuestion = R.string.import_custom_links,
            hasEntries = loaded.isNotEmpty(),
            snackbar = snackbar,
            export = library::exportCustomLinks,
            import = library::importCustomLinks,
            clear = library::clearCustomLinks,
        ) {
            IconAction(R.drawable.ic_add, R.string.add, { editing = CustomLink(name = "", logo = "", url = "") })
        }
        if (loaded.isEmpty()) {
            Message(
                icon = R.drawable.ic_link,
                title = stringResource(R.string.links_empty),
                action = stringResource(R.string.add),
                onAction = { editing = CustomLink(name = "", logo = "", url = "") },
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(320.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                items(loaded, key = CustomLink::id) { link ->
                    ListItem(
                        onClick = { onOpen(loaded.map(CustomLink::toChannel), link.toChannel()) },
                        leadingContent = { ChannelLogo(link.logo, 56.dp) },
                        content = { Text(link.name.ifBlank { link.url }, maxLines = 2) },
                        trailingContent = { IconAction(R.drawable.ic_edit, R.string.edit, { editing = link }) },
                    )
                }
            }
        }
    }
    editing?.let { link ->
        LinkDialog(
            link = link,
            onSave = { scope.launch { library.saveCustomLink(it) } },
            onDelete = { scope.launch { library.removeCustomLink(link) } },
            onDismiss = { editing = null },
        )
    }
}

private fun CustomLink.toChannel() = Channel(name = name.ifBlank { url }, url = url, logo = logo)

@Composable
private fun LinkDialog(
    link: CustomLink,
    onSave: (CustomLink) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(link.id) { mutableStateOf(link.name) }
    var logo by rememberSaveable(link.id) { mutableStateOf(link.logo) }
    var url by rememberSaveable(link.id) { mutableStateOf(link.url) }
    val address = url.trim()
    val valid = address.toHttpUrlOrNull() != null || webPlaybackUrl(address) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (link.id == 0L) R.string.add else R.string.edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.custom_name)) }, singleLine = true)
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.custom_link)) },
                    placeholder = { Text("https://example.com/tv.m3u8") },
                    singleLine = true,
                    isError = url.isNotBlank() && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    value = logo,
                    onValueChange = { logo = it },
                    label = { Text(stringResource(R.string.custom_logo)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onSave(link.copy(name = name.trim(), logo = logo.trim(), url = address))
                    onDismiss()
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            if (link.id != 0L) {
                TextButton(
                    onClick = {
                        onDelete()
                        onDismiss()
                    },
                ) { Text(stringResource(R.string.btDelete)) }
            }
        },
    )
}

@Composable
private fun BackupBar(
    table: String,
    @StringRes importQuestion: Int,
    hasEntries: Boolean,
    snackbar: SnackbarHostState,
    export: suspend () -> String,
    import: suspend (String) -> Int,
    clear: suspend () -> Unit,
    actions: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val failed = stringResource(R.string.error)
    val exported = stringResource(R.string.export_complete)
    val imported = stringResource(R.string.import_complete)
    var confirmImport by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    fun run(success: String, block: suspend () -> Unit) {
        scope.launch {
            val message = try {
                block()
                success
            } catch (error: IOException) {
                AppLog.warn("Backup", "$table backup failed", error)
                failed
            } catch (error: IllegalArgumentException) {
                AppLog.warn("Backup", "$table backup was rejected: ${error.message}")
                failed
            }
            snackbar.showSnackbar(message)
        }
    }

    val exporter = rememberLauncherForActivityResult(CreateDocument("text/csv")) { uri ->
        if (uri != null) run(exported) { context.writeText(uri, export()) }
    }
    val importer = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            run(imported) {
                val count = import(context.readText(uri))
                AppLog.info("Backup", "Imported $count rows into $table")
            }
        }
    }

    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.End) {
        actions()
        IconAction(R.drawable.ic_import, R.string.btImport, { confirmImport = true })
        IconAction(
            R.drawable.ic_export,
            R.string.btExport,
            { exporter.launch("Database_FREETV_${table}_${fileTimestamp()}.csv") },
            enabled = hasEntries,
        )
        IconAction(R.drawable.ic_delete, R.string.btDelete, { confirmClear = true }, enabled = hasEntries)
    }
    if (confirmImport) {
        ConfirmDialog(importQuestion, { importer.launch(arrayOf("*/*")) }, { confirmImport = false })
    }
    if (confirmClear) {
        ConfirmDialog(R.string.deleteText, { scope.launch { clear() } }, { confirmClear = false })
    }
}

internal suspend fun Context.writeText(uri: Uri, text: String) = withContext(Dispatchers.IO) {
    val stream = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
    stream.bufferedWriter().use { it.write(text) }
}

private suspend fun Context.readText(uri: Uri): String = withContext(Dispatchers.IO) {
    val stream = contentResolver.openInputStream(uri) ?: throw IOException("Cannot open the file")
    val bytes = stream.use { it.readNBytes(MAX_BACKUP_BYTES + 1) }
    require(bytes.size <= MAX_BACKUP_BYTES) { "The backup is too large" }
    bytes.decodeToString(throwOnInvalidSequence = true)
}

private const val MAX_BACKUP_BYTES = 16 * 1024 * 1024
