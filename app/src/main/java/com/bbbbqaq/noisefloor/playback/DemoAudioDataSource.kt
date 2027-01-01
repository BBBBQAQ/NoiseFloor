@file:OptIn(UnstableApi::class)

package com.bbbbqaq.noisefloor.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException
import kotlin.math.PI
import kotlin.math.sin

/**
 * 任务 2 阶段的演示音源：按 `pocketfm-demo://episode/<id>?dur=<秒>&tone=<音高种子>` 现场合成
 * 16-bit PCM 的虚拟 WAV 流，文件头声明的长度等于单集真实时长。
 *
 * 这样无需打包任何音频资源，ExoPlayer 也能走完整的 WAV 解析 / 进度 / seek / 倍速 / 暂停恢复链路；
 * 首次打开时保留约 0.5s 的首包延迟，用于观察 `STATE_BUFFERING` 驱动的珠宝灯呼吸。
 * 任务 3 接入 RSS 后，只需把 MediaItem 的 URI 换成真实音频直链，服务与 UI 状态机无需改动。
 */
class DemoAudioDataSource : DataSource {

    private var uri: Uri = Uri.EMPTY
    private var sampleRate: Int = 22050
    private var totalSamples: Long = 0L
    private var dataSizeBytes: Long = 0L
    private var totalFileBytes: Long = 0L
    private var position: Long = 0L
    private var header: ByteArray = ByteArray(HEADER_SIZE)
    private var rootFreq: Double = 220.0

    override fun addTransferListener(transferListener: TransferListener) {
        // 本地合成音源没有网络传输事件
    }

    @Throws(IOException::class)
    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        val durationSec = (uri.getQueryParameter("dur")?.toLongOrNull() ?: 60L)
            .coerceIn(1L, MAX_DURATION_SEC)
        val seed = uri.getQueryParameter("tone")?.toIntOrNull() ?: 1
        rootFreq = 174.0 + ((seed % 7 + 7) % 7) * 22.0
        totalSamples = durationSec * sampleRate
        dataSizeBytes = totalSamples * 2L
        totalFileBytes = HEADER_SIZE + dataSizeBytes
        if (dataSpec.position > totalFileBytes) return C.RESULT_END_OF_INPUT.toLong()
        if (dataSpec.position == 0L) {
            // 模拟首包缓冲延迟：让 STATE_BUFFERING 可见，出声后立即恢复稳态
            runCatching { Thread.sleep(BUFFER_LATENCY_MS) }
        }
        header = buildHeader(dataSizeBytes)
        position = dataSpec.position
        return totalFileBytes - position
    }

    @Throws(IOException::class)
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (position >= totalFileBytes) return C.RESULT_END_OF_INPUT
        val toRead = minOf(length.toLong(), totalFileBytes - position).toInt()
        var written = 0
        var filePos = position

        if (filePos < HEADER_SIZE) {
            val headerBytes = minOf((HEADER_SIZE - filePos).toInt(), toRead)
            System.arraycopy(header, filePos.toInt(), buffer, offset, headerBytes)
            written += headerBytes
            filePos += headerBytes
        }

        var cachedSampleIndex = -1L
        var cachedSample = 0
        while (written < toRead) {
            val dataPos = filePos - HEADER_SIZE
            val sampleIndex = dataPos shr 1
            if (sampleIndex != cachedSampleIndex) {
                cachedSampleIndex = sampleIndex
                cachedSample = synthSample(sampleIndex)
            }
            val byteValue = if ((dataPos and 1L) == 0L) {
                cachedSample and 0xFF
            } else {
                (cachedSample shr 8) and 0xFF
            }
            buffer[offset + written] = byteValue.toByte()
            written++
            filePos++
        }
        position += toRead
        return toRead
    }

    override fun getUri(): Uri = uri

    override fun close() {
        // 无持有资源
    }

    /** 纯函数式合成：取样只依赖绝对采样序号，任意 seek 都能无缝续上 */
    private fun synthSample(sampleIndex: Long): Int {
        val t = sampleIndex.toDouble() / sampleRate
        val swell = 0.5 + 0.5 * sin(2.0 * PI * 0.07 * t + rootFreq * 0.01)
        val tremolo = 0.86 + 0.14 * sin(2.0 * PI * 4.1 * t)
        val tone = sin(2.0 * PI * rootFreq * t) * 0.55 +
            sin(2.0 * PI * rootFreq * 1.5 * t + 0.4) * 0.26 +
            sin(2.0 * PI * rootFreq * 1.25 * t + 1.1) * 0.16
        val amp = (0.30 + 0.70 * swell) * tremolo * 0.15
        val v = (tone * amp).coerceIn(-0.95, 0.95)
        return (v * Short.MAX_VALUE).toInt()
    }

    private fun buildHeader(dataSize: Long): ByteArray {
        val out = ByteArray(HEADER_SIZE)
        fun putAscii(off: Int, s: String) {
            for (i in s.indices) out[off + i] = s[i].code.toByte()
        }
        fun putIntLe(off: Int, v: Int) {
            out[off] = (v and 0xFF).toByte()
            out[off + 1] = ((v shr 8) and 0xFF).toByte()
            out[off + 2] = ((v shr 16) and 0xFF).toByte()
            out[off + 3] = ((v shr 24) and 0xFF).toByte()
        }
        fun putShortLe(off: Int, v: Int) {
            out[off] = (v and 0xFF).toByte()
            out[off + 1] = ((v shr 8) and 0xFF).toByte()
        }
        val clampedDataSize = dataSize.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        putAscii(0, "RIFF")
        putIntLe(4, 36 + clampedDataSize)
        putAscii(8, "WAVE")
        putAscii(12, "fmt ")
        putIntLe(16, 16)
        putShortLe(20, 1)                   // PCM
        putShortLe(22, 1)                   // mono
        putIntLe(24, sampleRate)
        putIntLe(28, sampleRate * 2)        // byteRate
        putShortLe(32, 2)                   // blockAlign
        putShortLe(34, 16)                  // bitsPerSample
        putAscii(36, "data")
        putIntLe(40, clampedDataSize)
        return out
    }

    class Factory : DataSource.Factory {
        override fun createDataSource(): DataSource = DemoAudioDataSource()
    }

    companion object {
        const val SCHEME = "pocketfm-demo"
        private const val HEADER_SIZE = 44
        private const val MAX_DURATION_SEC = 6L * 3600L
        private const val BUFFER_LATENCY_MS = 480L
    }
}
