package io.github.kusl.freetv.ui

import android.app.PictureInPictureParams
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kusl.freetv.FreeTvApplication
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as FreeTvApplication).container }
    private val showPlayer = MutableStateFlow(false)
    private val inPictureInPicture = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        addOnPictureInPictureModeChangedListener { inPictureInPicture.value = it.isInPictureInPictureMode }
        setContent {
            val settings by container.settings.collectAsStateWithLifecycle()
            val openPlayer by showPlayer.collectAsStateWithLifecycle()
            val pictureInPicture by inPictureInPicture.collectAsStateWithLifecycle()
            FreeTvTheme(settings.theme) {
                FreeTvApp(
                    container = container,
                    pictureInPicture = pictureInPicture,
                    openPlayer = openPlayer,
                    onPlayerOpened = { showPlayer.value = false },
                    onEnterPictureInPicture = { enterPictureInPictureMode(pictureInPictureParams(null)) },
                    onPictureInPictureSource = { setPictureInPictureParams(pictureInPictureParams(it)) },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        container.playback.connect()
    }

    override fun onStop() {
        container.playback.disconnect(
            keepPlaying = isChangingConfigurations || container.settings.value.backgroundPlayback,
        )
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        if (intent.action == SHOW_PLAYER) showPlayer.value = true
    }

    private fun pictureInPictureParams(source: Rect?) = PictureInPictureParams.Builder()
        .setAspectRatio(Rational(16, 9))
        .setAutoEnterEnabled(source != null)
        .setSourceRectHint(source)
        .build()

    companion object {
        const val SHOW_PLAYER = "io.github.kusl.freetv.SHOW_PLAYER"
    }
}
