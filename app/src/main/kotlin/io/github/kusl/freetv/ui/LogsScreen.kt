package io.github.kusl.freetv.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.core.content.FileProvider
import io.github.kusl.freetv.R
import io.github.kusl.freetv.log.AppLog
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
    var revision by remember { mutableIntStateOf(0) }
    val lines by produceState<List<String>?>(null, revision) {
        value = withContext(Dispatchers.IO) { AppLog.read().lines().filter(String::isNotEmpty).asReversed() }
    }
    val saver = rememberLauncherForActivityResult(CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    context.writeText(uri, withContext(Dispatchers.IO) { AppLog.read() })
                } catch (error: IOException) {
                    AppLog.warn("Log", "Cannot save the log", error)
                }
            }
        }
    }
    fun share() {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                File(context.cacheDir, "shared").run {
                    mkdirs()
                    File(this, "freetv-log.txt").apply { writeText(AppLog.read()) }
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
                    IconAction(R.drawable.ic_share, R.string.share, ::share)
                    IconAction(R.drawable.ic_export, R.string.btExport, { saver.launch("freetv-log.txt") })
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
    ) { padding ->
        val entries = lines ?: return@Scaffold
        if (entries.isEmpty()) {
            Message(R.drawable.ic_info, stringResource(R.string.logs_empty), Modifier.padding(padding))
            return@Scaffold
        }
        SelectionContainer(Modifier.padding(padding)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(PagePadding)) {
                items(entries) { line ->
                    Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}
