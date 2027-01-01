@file:OptIn(UnstableApi::class)

package com.bbbbqaq.noisefloor.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * 按 URI scheme 分流的数据源工厂：
 *  - pocketfm-demo:// → 本地合成演示音源（内置节目，离线可播）
 *  - file://          → 已下载到本地的单集文件
 *  - http / https     → 调用方注入的工厂（默认 DefaultHttpDataSource；
 *                       PodcastPlaybackService 传入带磁盘缓存的 CacheDataSource）
 */
class RoutingDataSourceFactory(
    httpFactory: DataSource.Factory = defaultHttpFactory()
) : DataSource.Factory {

    private val demoFactory = DemoAudioDataSource.Factory()
    private val fileFactory = FileDataSource.Factory()
    private val httpFactory = httpFactory

    override fun createDataSource(): DataSource =
        RoutingDataSource(
            demoFactory.createDataSource(),
            fileFactory.createDataSource(),
            this.httpFactory.createDataSource()
        )

    companion object {
        fun defaultHttpFactory(): DefaultHttpDataSource.Factory = DefaultHttpDataSource.Factory()
            .setUserAgent("NoiseFloor/0.3")
            .setAllowCrossProtocolRedirects(true)
    }
}

private class RoutingDataSource(
    private val demo: DataSource,
    private val file: DataSource,
    private val http: DataSource
) : DataSource {

    private var active: DataSource? = null
    private var lastUri: Uri? = null

    override fun addTransferListener(transferListener: TransferListener) {
        demo.addTransferListener(transferListener)
        file.addTransferListener(transferListener)
        http.addTransferListener(transferListener)
    }

    @Throws(IOException::class)
    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase()
        val delegate = when (scheme) {
            DemoAudioDataSource.SCHEME -> demo
            "file" -> file
            else -> http
        }
        active = delegate
        lastUri = dataSpec.uri
        return delegate.open(dataSpec)
    }

    @Throws(IOException::class)
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        return active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
    }

    override fun getUri(): Uri? = active?.uri ?: lastUri

    @Throws(IOException::class)
    override fun close() {
        active?.close()
        active = null
    }
}
