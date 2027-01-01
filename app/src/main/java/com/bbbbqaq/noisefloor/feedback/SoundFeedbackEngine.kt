package com.bbbbqaq.noisefloor.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * 按键 / 调频的机械反馈音效。
 *
 * 音效 PCM 直接在内存里合成，用 MODE_STATIC 的 AudioTrack 播放：不依赖
 * SoundPool 的异步解码与 cache 文件（部分机型上 SoundPool 加载合成的 PCM WAV
 * 会失败或延迟很久，导致点了按钮没声音）。走 USAGE_MEDIA 通道，与播客共用
 * 媒体音量，避免部分设备把「系统音效」独立静音后完全听不到。
 */
class SoundFeedbackEngine(context: Context) {

    @Volatile
    var clicksEnabled: Boolean = true

    @Volatile
    var staticEnabled: Boolean = false
        set(value) {
            field = value
            if (!value) updateStaticVolume(0f)
        }

    private val tickTrack: AudioTrack?
    private val lockTrack: AudioTrack?
    private val buttonTrack: AudioTrack?
    private val bandSwitchTrack: AudioTrack?
    private var staticTrack: AudioTrack? = null
    private var lastTickPlayedMs: Long = 0L
    private val playLock = Any()

    init {
        tickTrack = createStaticTrack(synthesizeTickPcm())
        lockTrack = createStaticTrack(synthesizeLockPcm())
        buttonTrack = createStaticTrack(synthesizeButtonPcm())
        bandSwitchTrack = createStaticTrack(synthesizeBandSwitchPcm())
    }

    fun playRatchetTick() {
        if (!clicksEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastTickPlayedMs < 24L) return
        lastTickPlayedMs = now
        playStatic(tickTrack, 0.42f)
    }

    fun playStationLock() {
        if (!clicksEnabled) return
        playStatic(lockTrack, 0.60f)
    }

    fun playButtonTap() {
        if (!clicksEnabled) return
        playStatic(buttonTrack, 0.56f)
    }

    fun playBandSwitch() {
        if (!clicksEnabled) return
        playStatic(bandSwitchTrack, 0.60f)
    }

    fun updateStaticVolume(level: Float) {
        // level 为归一化混音增益（0f..0.14f 为调频底噪工作区）；锁频时上层传入严格 0f
        val clamped = if (staticEnabled) level.coerceIn(0f, 1f) else 0f
        if (clamped <= 0.006f) {
            runCatching {
                staticTrack?.setVolume(0f)
                if (staticTrack?.playState == AudioTrack.PLAYSTATE_PLAYING) staticTrack?.pause()
            }
            return
        }
        ensureStaticTrack()
        runCatching {
            val track = staticTrack ?: return
            track.setVolume(clamped)
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
        }
    }

    private fun createStaticTrack(pcm: ShortArray): AudioTrack? = runCatching {
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        track.write(pcm, 0, pcm.size)
        track.setVolume(0f)
        track
    }.getOrNull()

    private fun playStatic(track: AudioTrack?, gain: Float) {
        if (track == null) return
        synchronized(playLock) {
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
                // MODE_STATIC 播完后播放头停在末尾，重新播放前必须复位到缓冲开头
                track.reloadStaticData()
                track.setVolume(gain)
                track.play()
            }
        }
    }

    private fun ensureStaticTrack() {
        if (staticTrack != null) return
        runCatching {
            val sampleRate = 22050
            val pcm = ShortArray(sampleRate)
            var lp = 0.0
            val rng = Random(42)
            for (i in pcm.indices) {
                val white = rng.nextDouble(-1.0, 1.0)
                lp = lp * 0.74 + white * 0.26
                pcm[i] = (lp * 0.62 * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort()
            }
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            track.write(pcm, 0, pcm.size)
            track.setLoopPoints(0, pcm.size, -1)
            track.setVolume(0f)
            staticTrack = track
        }
    }

    fun release() {
        runCatching {
            staticTrack?.stop()
            staticTrack?.release()
        }
        staticTrack = null
        listOf(tickTrack, lockTrack, buttonTrack, bandSwitchTrack).forEach { track ->
            runCatching {
                track?.stop()
                track?.release()
            }
        }
    }

    private fun synthesizeTickPcm(): ShortArray {
        val count = (SAMPLE_RATE * 0.016).toInt()
        val rng = Random(17)
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 320.0)
            val body = sin(2.0 * PI * 2200.0 * t) * 0.60
            val tr = rng.nextDouble(-1.0, 1.0) * exp(-t * 1450.0) * 0.52
            ((body + tr) * env * 0.52 * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private fun synthesizeLockPcm(): ShortArray {
        val count = (SAMPLE_RATE * 0.045).toInt()
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 150.0)
            val low = sin(2.0 * PI * 365.0 * t) * 0.56
            val mid = sin(2.0 * PI * 1160.0 * t) * exp(-t * 280.0) * 0.44
            ((low + mid) * env * 0.60 * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private fun synthesizeButtonPcm(): ShortArray {
        val count = (SAMPLE_RATE * 0.028).toInt()
        val rng = Random(9)
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 230.0)
            val tone = sin(2.0 * PI * 690.0 * t) * 0.50
            val tap = rng.nextDouble(-1.0, 1.0) * exp(-t * 760.0) * 0.34
            ((tone + tap) * env * 0.56 * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private fun synthesizeBandSwitchPcm(): ShortArray {
        val count = (SAMPLE_RATE * 0.060).toInt()
        val rng = Random(29)
        return ShortArray(count) { i ->
            val t = i.toDouble() / SAMPLE_RATE
            val env = exp(-t * 95.0)
            val thud = sin(2.0 * PI * 240.0 * t) * 0.50
            val snap = sin(2.0 * PI * 1450.0 * t) * exp(-t * 350.0) * 0.42
            val brush = rng.nextDouble(-1.0, 1.0) * exp(-t * 520.0) * 0.25
            ((thud + snap + brush) * env * 0.60 * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort()
        }
    }

    private companion object {
        const val SAMPLE_RATE = 44100
    }
}
