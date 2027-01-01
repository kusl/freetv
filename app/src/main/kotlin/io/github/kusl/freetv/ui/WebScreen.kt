package io.github.kusl.freetv.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.kusl.freetv.R

private class WebSession(context: Context) {
    val view = WebView(context)
    var canGoBack by mutableStateOf(false)
    var fullscreen by mutableStateOf<View?>(null)
    private var hidden: WebChromeClient.CustomViewCallback? = null

    fun leaveFullscreen() {
        fullscreen = null
        hidden?.onCustomViewHidden()
        hidden = null
    }

    fun close() {
        leaveFullscreen()
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun start(url: String, saved: Bundle) {
        view.settings.javaScriptEnabled = true
        view.settings.domStorageEnabled = true
        view.settings.allowFileAccess = false
        view.settings.allowContentAccess = false
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                request.url.scheme?.lowercase() !in setOf("http", "https")

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                canGoBack = view.canGoBack()
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                leaveFullscreen()
                fullscreen = view
                hidden = callback
            }

            override fun onHideCustomView() = leaveFullscreen()
        }
        if (saved.isEmpty || view.restoreState(saved) == null) view.loadUrl(url)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebScreen(key: WebKey, onBack: () -> Unit) {
    val context = LocalContext.current
    val saved = rememberSaveable { Bundle() }
    val session = remember(key) { WebSession(context).apply { start(key.url, saved) } }
    val fullscreen = session.fullscreen

    DisposableEffect(session) {
        onDispose { session.close() }
    }
    LifecycleResumeEffect(session) {
        session.view.onResume()
        onPauseOrDispose {
            session.view.saveState(saved)
            session.view.onPause()
        }
    }
    BackHandler(fullscreen != null || session.canGoBack) {
        if (session.fullscreen != null) session.leaveFullscreen() else session.view.goBack()
    }
    if (fullscreen != null) {
        ImmersiveScreen()
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView({ fullscreen }, Modifier.fillMaxSize())
        }
        return
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(key.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconAction(R.drawable.ic_arrow_left, R.string.navigate_up, onBack) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            Text(
                stringResource(R.string.web_only),
                Modifier.padding(horizontal = PagePadding, vertical = PagePadding / 4),
                style = MaterialTheme.typography.bodySmall,
            )
            AndroidView(
                factory = { session.view.apply { (parent as? ViewGroup)?.removeView(this) } },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
