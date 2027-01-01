package io.github.kusl.freetv.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import io.github.kusl.freetv.R
import io.github.kusl.freetv.log.AppLog

@Composable
internal fun rememberLinkOpener(): (String) -> Unit {
    val context = LocalContext.current
    val handler = LocalUriHandler.current
    return remember(context, handler) {
        { address ->
            try {
                handler.openUri(address)
            } catch (error: IllegalArgumentException) {
                AppLog.warn("App", "No app opens $address: ${error.javaClass.simpleName}")
                Toast.makeText(context, R.string.link_failed, Toast.LENGTH_LONG).show()
            }
        }
    }
}
