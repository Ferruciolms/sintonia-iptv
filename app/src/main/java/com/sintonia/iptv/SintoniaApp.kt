package com.sintonia.iptv

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import okhttp3.OkHttpClient
import javax.inject.Inject

/**
 * Downsampled image request builders to prevent OOM and GPU upload stalls on Android TV sticks.
 * Decoding 4K posters at full ARGB_8888 consumes ~25 MB per bitmap; downsampling + RGB_565 cuts this by >90%.
 */
object SintoniaImages {
    @Volatile
    var lowPerfMode: Boolean = false

    fun logo(context: Context, url: String): ImageRequest =
        if (lowPerfMode) build(context, url, 96, 96, allowRgb565 = false)
        else build(context, url, 112, 112, allowRgb565 = false)

    /** A logo shown large, decoded at the size it takes on screen so it stays sharp. */
    fun logoCard(context: Context, url: String, widthPx: Int, heightPx: Int): ImageRequest =
        build(
            context, url,
            widthPx.coerceAtMost(if (lowPerfMode) 384 else 512),
            heightPx.coerceAtMost(if (lowPerfMode) 216 else 288),
            allowRgb565 = false
        )

    fun poster(context: Context, url: String): ImageRequest =
        if (lowPerfMode) build(context, url, 210, 315, allowRgb565 = true)
        else build(context, url, 280, 420, allowRgb565 = true)

    fun landscape(context: Context, url: String): ImageRequest =
        if (lowPerfMode) build(context, url, 352, 198, allowRgb565 = true)
        else build(context, url, 448, 252, allowRgb565 = true)

    fun hero(context: Context, url: String): ImageRequest =
        if (lowPerfMode) build(context, url, 720, 405, allowRgb565 = true)
        else build(context, url, 960, 540, allowRgb565 = true)

    private fun build(
        context: Context,
        url: String,
        widthPx: Int,
        heightPx: Int,
        allowRgb565: Boolean
    ): ImageRequest = ImageRequest.Builder(context)
        .data(url)
        .size(widthPx, heightPx)
        .precision(Precision.INEXACT)
        .allowRgb565(allowRgb565)
        .allowHardware(true)
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.ENABLED)
        .build()
}

@HiltAndroidApp
class SintoniaApp : Application(), Configuration.Provider, ImageLoaderFactory {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var okHttpClient: OkHttpClient

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun newImageLoader(): ImageLoader {
        val lowPerf = DeviceProfileDetector.isLowPerfDevice(this)
        SintoniaImages.lowPerfMode = lowPerf
        val builder = ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .bitmapConfig(if (lowPerf) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .allowRgb565(true)
            .crossfade(!lowPerf)
            .respectCacheHeaders(false)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(if (lowPerf) 0.14 else 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_images"))
                    .maxSizeBytes(if (lowPerf) 64L * 1024 * 1024 else 128L * 1024 * 1024)
                    .build()
            }
        // Bound image fetch & bitmap decode parallelism on quad-core TV sticks so UI/RenderThread never starves
        if (lowPerf) {
            builder
                .fetcherDispatcher(Dispatchers.IO.limitedParallelism(3))
                .decoderDispatcher(Dispatchers.IO.limitedParallelism(2))
        }
        return builder.build()
    }

    override fun onCreate() {
        super.onCreate()
        SintoniaImages.lowPerfMode = DeviceProfileDetector.isLowPerfDevice(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val syncChannel = NotificationChannel(
                CHANNEL_SYNC,
                getString(R.string.notif_channel_sync),
                NotificationManager.IMPORTANCE_LOW
            )
            val reminderChannel = NotificationChannel(
                CHANNEL_REMINDERS,
                getString(R.string.notif_channel_reminders),
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(syncChannel)
            nm.createNotificationChannel(reminderChannel)
        }
    }

    companion object {
        const val CHANNEL_SYNC = "sintonia_sync"
        const val CHANNEL_REMINDERS = "sintonia_reminders"
    }
}
