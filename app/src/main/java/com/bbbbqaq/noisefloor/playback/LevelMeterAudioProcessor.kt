@file:OptIn(UnstableApi::class)

package com.bbbbqaq.noisefloor.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * 播放电平的进程内共享状态：由音频线程写入（LevelMeterAudioProcessor），
 * UI 线程按需要读取，用来驱动刻度窗背光随人声轻微起伏。
 */
object PlaybackLevelMeter {
    @Volatile
    private var level: Float = 0f

    @Volatile
    private var rawLevel: Float = 0f

    @Volatile
    private var stampMs: Long = 0L

    fun publish(value: Float, raw: Float = value) {
        level = value.coerceIn(0f, 1f)
        rawLevel = raw.coerceIn(0f, 1f)
        stampMs = SystemClock.elapsedRealtime()
    }

    /** 最近一次的电平（0..1 线性 RMS，已做快攻慢放包络）。超过 350ms 没有新数据（暂停/停止/断流）视为静音。 */
    fun current(): Float {
        if (stampMs == 0L) return 0f
        if (SystemClock.elapsedRealtime() - stampMs > 350L) return 0f
        return level
    }

    /** 未做包络平滑的瞬时 RMS：用于需要逐音节跟手的指示灯。静音判定同 [current]。 */
    fun currentRaw(): Float {
        if (stampMs == 0L) return 0f
        if (SystemClock.elapsedRealtime() - stampMs > 350L) return 0f
        return rawLevel
    }

    fun reset() {
        level = 0f
        rawLevel = 0f
        stampMs = 0L
    }
}

/**
 * 旁路音量采样器：挂在 ExoPlayer 音频处理链最前端（位于跳静音与 Sonic 之前），
 * 只读数、不改音——把 PCM 原样透传到输出缓冲。
 */
@UnstableApi
class LevelMeterAudioProcessor : BaseAudioProcessor() {

    private var smoothed = 0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        // 不改格式，直接透传；不支持的格式（极少见的直通编码）也原样放行，只是不采样
        return inputAudioFormat
    }

    override fun onFlush() {
        smoothed = 0f
    }

    override fun onReset() {
        smoothed = 0f
        PlaybackLevelMeter.reset()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val encoding = inputAudioFormat.encoding
        if (encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT) {
            val isFloat = encoding == C.ENCODING_PCM_FLOAT
            val sampleBytes = if (isFloat) 4 else 2
            val view = inputBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            var sum = 0.0
            var count = 0
            while (view.remaining() >= sampleBytes) {
                val s = if (isFloat) view.float else view.short.toInt() / 32768f
                sum += s.toDouble() * s.toDouble()
                count++
            }
            if (count > 0) {
                val rms = sqrt(sum / count).toFloat()
                // 快攻慢放：人声起音跟得上，尾音自然回落，灯光不会乱闪
                smoothed = if (rms > smoothed) {
                    smoothed + (rms - smoothed) * 0.65f
                } else {
                    smoothed + (rms - smoothed) * 0.22f
                }
                PlaybackLevelMeter.publish(smoothed, rms)
            }
        }

        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }
}
