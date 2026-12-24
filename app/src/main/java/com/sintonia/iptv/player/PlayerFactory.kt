package com.sintonia.iptv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.sintonia.iptv.DeviceProfileDetector
import com.sintonia.iptv.data.prefs.BufferProfile
import com.sintonia.iptv.data.prefs.UserSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlayerFactory @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient
) {
    private val isLowPerf: Boolean by lazy { DeviceProfileDetector.isLowPerfDevice(context) }

    @OptIn(UnstableApi::class)
    fun createPlayer(
        isLive: Boolean = false,
        userAgent: String? = null,
        referrer: String? = null,
        bufferProfile: BufferProfile = BufferProfile.BALANCED
    ): ExoPlayer {
        val headers = buildMap {
            put("User-Agent", userAgent?.takeIf { it.isNotBlank() } ?: UserSettings.DEFAULT_USER_AGENT)
            if (!referrer.isNullOrBlank()) {
                put("Referer", referrer)
            }
        }
        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
            .setDefaultRequestProperties(headers)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)

        val loadControlBuilder = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                if (isLive) bufferProfile.liveMinMs else bufferProfile.vodMinMs,
                if (isLive) {
                    if (isLowPerf) bufferProfile.liveMaxMs.coerceAtMost(30_000) else bufferProfile.liveMaxMs
                } else {
                    if (isLowPerf) bufferProfile.vodMaxMs.coerceAtMost(60_000) else bufferProfile.vodMaxMs
                },
                if (isLive) bufferProfile.livePlaybackMs else bufferProfile.vodPlaybackMs,
                if (isLive) bufferProfile.liveRebufferMs else bufferProfile.vodRebufferMs
            )

        // Cap ExoPlayer RAM buffer on 1-2GB Android TV sticks while leaving headroom for 4K / high-bitrate HEVC
        if (isLowPerf) {
            loadControlBuilder
                .setTargetBufferBytes(if (isLive) 32 * 1024 * 1024 else 48 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
        }

        val loadControl = loadControlBuilder.build()

        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(C.USAGE_MEDIA)
            .build()

        return ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
            .build()
    }

    fun buildMediaItem(url: String, title: String): MediaItem =
        MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder()
                    .setTitle(title)
                    .build()
            )
            .build()
}
