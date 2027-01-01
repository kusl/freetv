package io.github.kusl.freetv

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.cast.Cast
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import io.github.kusl.freetv.log.AppLog
import io.github.kusl.freetv.log.logCrashes
import io.github.kusl.freetv.log.logStartup
import java.io.File

class FreeTvApplication : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        AppLog.start(File(noBackupFilesDir, "logs"))
        logCrashes()
        logStartup(this)
        container = AppContainer(this, startCast())
    }

    @OptIn(UnstableApi::class)
    private fun startCast(): Boolean {
        val playServices = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this)
        if (playServices != ConnectionResult.SUCCESS) {
            AppLog.warn("Cast", "Google Play services are unavailable ($playServices), casting is off")
            return false
        }
        Cast.getSingletonInstance(this).initialize()
        AppLog.info("Cast", "Casting is available")
        return true
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { container.streamClient }))
            add(SvgDecoder.Factory())
        }
        .crossfade(true)
        .build()
}
