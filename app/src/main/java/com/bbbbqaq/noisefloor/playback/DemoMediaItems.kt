@file:OptIn(UnstableApi::class)

package com.bbbbqaq.noisefloor.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import java.io.File

/**
 * 把节目 + 单集映射成一个 MediaItem。
 *  - 已下载到本地：[localFile] 指向完整落盘的音频文件，直接播本地 file://（标记 local 前缀绕过缓存）
 *  - RSS 订阅单集：使用 `<enclosure>` 真实音频直链（http/https），经 RoutingDataSourceFactory 走网络数据源
 *  - 内置节目：指向虚拟 WAV 合成演示音源，离线即可跑通整条播放链路
 */
object DemoMediaItems {

    fun forEpisode(
        show: PodcastShow,
        episode: PodcastEpisode,
        localFile: File? = null
    ): MediaItem {
        val local = localFile?.takeIf { it.isFile }
        val audioUrl = episode.audioUrl?.trim().orEmpty()
        val uri: Uri = when {
            local != null -> Uri.fromFile(local)
            audioUrl.startsWith("http://") || audioUrl.startsWith("https://") -> Uri.parse(audioUrl)
            else -> {
                val toneSeed = ((show.id.hashCode() * 31 + episode.id.hashCode()) and 0x7FFFFFFF) % 97 + 1
                Uri.Builder()
                    .scheme(DemoAudioDataSource.SCHEME)
                    .authority("episode")
                    .appendPath(episode.id)
                    .appendQueryParameter("dur", episode.durationSec.toString())
                    .appendQueryParameter("tone", toneSeed.toString())
                    .build()
            }
        }
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId(episode.id)
            .apply {
                if (local != null) {
                    setCustomCacheKey(AudioCache.LOCAL_CACHE_KEY_PREFIX + episode.id)
                }
            }
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(episode.title)
                    .setArtist("${show.showName} · ${episode.episodeLabel}")
                    .setAlbumTitle("NOISE FLOOR")
                    // 系统媒体控件（通知栏 / 锁屏）的封面：MediaSession 会按 artworkUri 自动抓取
                    .apply {
                        val art = show.artworkUrl?.trim().orEmpty()
                        if (art.startsWith("http://") || art.startsWith("https://")) {
                            setArtworkUri(Uri.parse(art))
                        }
                    }
                    .build()
            )
            .build()
    }
}
