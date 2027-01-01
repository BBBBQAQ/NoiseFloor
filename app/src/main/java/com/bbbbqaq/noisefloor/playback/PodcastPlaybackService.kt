@file:OptIn(UnstableApi::class)

package com.bbbbqaq.noisefloor.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.Equalizer
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.bbbbqaq.noisefloor.MainActivity

/**
 * 任务 2：AndroidX Media3 真实后台播放服务。
 *
 * - 锁屏控制 / 通知栏播控 / 蓝牙耳机键：由 MediaSessionService + MediaSession 默认提供
 * - 音频焦点、耳机拔出自动暂停：ExoPlayer 的 AudioAttributes 与 handleAudioBecomingNoisy
 * - 倍速不变调（0.8×–2.0×）：MediaController.setPlaybackParameters(PlaybackParameters(speed, 1f))
 * - -15s / +30s：Player 的 seekBackIncrementMs / seekForwardIncrementMs，由通知栏与锁屏跳转按钮复用
 * - 跳过静音片段：通过自定义命令 SET_SKIP_SILENCE 写入 ExoPlayer.skipSilenceEnabled
 */
@UnstableApi
class PodcastPlaybackService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var voiceBoostEnabled: Boolean = false
    private var voiceEq: Equalizer? = null
    private val levelProcessor = LevelMeterAudioProcessor()

    override fun onCreate() {
        super.onCreate()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()

        // 按 scheme 分流：pocketfm-demo:// 走本地合成音源；http/https 点播音频（RSS <enclosure>）
        // 经磁盘缓存播放（听过的内容断网也可复播）；电台直播流用 customCacheKey 标记后走无缓存通道。
        val cachedSources = DefaultMediaSourceFactory(
            RoutingDataSourceFactory(AudioCache.cachedHttpFactory(this))
        )
        val uncachedSources = DefaultMediaSourceFactory(RoutingDataSourceFactory())
        val sourceFactory = CacheAwareMediaSourceFactory(cachedSources, uncachedSources)

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(sourceFactory)
            // 音频处理链最前端挂上旁路电平采样器，供 UI 的背光随人声微颤使用（不改音）
            .setRenderersFactory(object : DefaultRenderersFactory(this) {
                override fun buildAudioSink(
                    context: android.content.Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean
                ): AudioSink =
                    DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(enableFloatOutput)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessorChain(
                            DefaultAudioSink.DefaultAudioProcessorChain(levelProcessor)
                        )
                        .build()
            })
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(15_000L)
            .setSeekForwardIncrementMs(30_000L)
            .build()
        player = exo

        // 音频会话建立/重建时重新挂载人声增强（EQ），避免切歌后效果丢失
        exo.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioSessionIdChanged(eventTime: AnalyticsListener.EventTime, audioSessionId: Int) {
                applyVoiceBoost()
            }
        })

        val sessionCallback = object : MediaSession.Callback {
            // 自定义命令（跳过静音 / 人声增强）必须在这里显式放行，否则控制器调用会被 MediaSession 拒绝
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val available = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(PlaybackCommands.SET_SKIP_SILENCE)
                    .add(PlaybackCommands.SET_VOICE_BOOST)
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(available)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                return when (customCommand.customAction) {
                    PlaybackCommands.ACTION_SET_SKIP_SILENCE -> {
                        exo.skipSilenceEnabled = args.getBoolean(PlaybackCommands.ARG_ENABLED, false)
                        Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    PlaybackCommands.ACTION_SET_VOICE_BOOST -> {
                        voiceBoostEnabled = args.getBoolean(PlaybackCommands.ARG_ENABLED, false)
                        applyVoiceBoost()
                        Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    else -> super.onCustomCommand(session, controller, customCommand, args)
                }
            }
        }

        val session = MediaSession.Builder(this, exo)
            .setCallback(sessionCallback)
            .setSessionActivity(buildSessionActivity())
            .build()
        mediaSession = session
    }

    /**
     * 人声清晰增强：在 1.2–3 kHz 语音频段轻度提亮（约 +35% 设备可用增益，约 3–4 dB），
     * 300 Hz 以下略收减少闷响，其余频段保持不动。设备不支持音频效果时静默忽略。
     */
    private fun applyVoiceBoost() {
        val exo = player ?: return
        runCatching {
            voiceEq?.release()
            voiceEq = null
            if (!voiceBoostEnabled) return
            val sessionId = exo.audioSessionId
            if (sessionId == 0) return
            val eq = Equalizer(0, sessionId)
            val range = eq.bandLevelRange
            val boost = (range[1] * 0.35f).toInt().coerceAtLeast(0).toShort()
            val cut = (range[0] * 0.12f).toInt().toShort()
            for (i in 0 until eq.numberOfBands) {
                val band = i.toShort()
                val centerHz = eq.getCenterFreq(band) / 1000
                val level: Short = when {
                    centerHz in 1200..3200 -> boost
                    centerHz < 300 -> cut
                    else -> 0
                }
                eq.setBandLevel(band, level)
            }
            eq.enabled = true
            voiceEq = eq
        }.onFailure { voiceEq = null }
    }

    private fun buildSessionActivity(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        runCatching { voiceEq?.release() }
        voiceEq = null
        PlaybackLevelMeter.reset()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        super.onDestroy()
    }
}
