package io.github.kusl.freetv.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.kusl.freetv.R
import io.github.kusl.freetv.log.AppLog
import io.github.kusl.freetv.log.LogEntry
import io.github.kusl.freetv.log.LogLevel
import io.github.kusl.freetv.log.exportedLog
import io.github.kusl.freetv.log.logEntries
import io.github.kusl.freetv.log.logFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val saved = stringResource(R.string.logs_saved)
    val failed = stringResource(R.string.error)
    var revision by remember { mutableIntStateOf(0) }
    var onlyProblems by rememberSaveable { mutableStateOf(false) }
    val entries by produceState<List<LogEntry>?>(null, revision) {
        value = withContext(Dispatchers.IO) { logEntries(AppLog.read()).asReversed() }
    }
    val saver = rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            scope.launch {
                val message = try {
                    context.writeText(uri, withContext(Dispatchers.IO) { exportedLog() })
                    saved
                } catch (error: IOException) {
                    AppLog.warn("Log", "Cannot save the log", error)
                    failed
                }
                snackbar.showSnackbar(message)
            }
        }
    }
    fun share() {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                File(context.cacheDir, "shared").run {
                    mkdirs()
                    val oldest = System.currentTimeMillis() - SHARED_FILE_MS
                    listFiles().orEmpty().filter { it.lastModified() < oldest }.forEach(File::delete)
                    File(this, logFileName()).apply { writeText(exportedLog()) }
                }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val intent = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, null))
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.logs)) },
                navigationIcon = { IconAction(R.drawable.ic_arrow_left, R.string.navigate_up, onBack) },
                actions = {
                    IconAction(R.drawable.ic_refresh, R.string.refresh, { revision++ })
                    IconAction(R.drawable.ic_share, R.string.share, ::share)
                    IconAction(R.drawable.ic_export, R.string.btExport, { saver.launch(logFileName()) })
                    IconAction(
                        R.drawable.ic_delete,
                        R.string.btDelete,
                        {
                            scope.launch {
                                withContext(Dispatchers.IO) { AppLog.clear() }
                                revision++
                            }
                        },
                    )
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val loaded = entries ?: return@Scaffold
        val visible = if (onlyProblems) loaded.filter { it.level != LogLevel.Info } else loaded
        Column(Modifier.padding(padding)) {
            Row(Modifier.padding(horizontal = PagePadding), Arrangement.spacedBy(8.dp)) {
                FilterChip(!onlyProblems, { onlyProblems = false }, { Text(stringResource(R.string.logs_all)) })
                FilterChip(onlyProblems, { onlyProblems = true }, { Text(stringResource(R.string.logs_problems)) })
            }
            if (visible.isEmpty()) {
                Message(
                    R.drawable.ic_info,
                    stringResource(if (onlyProblems) R.string.logs_no_problems else R.string.logs_empty),
                )
            } else {
                LogList(visible)
            }
        }
    }
}

private const val SHARED_FILE_MS = 24 * 60 * 60 * 1000L

@Composable
private fun LogList(entries: List<LogEntry>) {
    val colors = MaterialTheme.colorScheme
    SelectionContainer {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(PagePadding),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(entries) { entry ->
                Text(
                    entry.text,
                    color = when (entry.level) {
                        LogLevel.Info -> colors.onSurface
                        LogLevel.Warning -> colors.tertiary
                        LogLevel.Error -> colors.error
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}
