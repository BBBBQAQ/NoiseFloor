package com.bbbbqaq.noisefloor.data.rss

import com.bbbbqaq.noisefloor.data.EpisodeChapter
import com.bbbbqaq.noisefloor.data.PodcastShow

/** 解析后的 RSS 订阅源 */
data class RssFeed(
    val feedUrl: String,
    val title: String,
    val author: String,
    val description: String,
    /** 频道封面（itunes:image href 或 channel/image/url）；无则为 null */
    val artworkUrl: String? = null,
    val items: List<RssItem>
)

/** 解析后的单条 <item> */
data class RssItem(
    val guid: String = "",
    val title: String = "",
    val description: String = "",
    val summary: String = "",
    val pubDateMillis: Long? = null,
    val audioUrl: String? = null,
    val durationSec: Int? = null,
    val link: String = "",
    /** 单集封面（item 级 itunes:image / image/url），已补全为绝对地址；无则为 null，展示时回退到节目封面 */
    val artworkUrl: String? = null,
    /** Podcasting 2.0 / Podlove 内嵌章节；JSON 章节文件抓取后会合并到这里 */
    val chapters: List<EpisodeChapter> = emptyList(),
    /** <podcast:chapters url="..."/> 指向的 JSON 章节文件地址（可能为 null） */
    val chaptersUrl: String? = null
)

/** LibrarySheet「添加 RSS 订阅」的结果回调 */
sealed interface RssAddResult {
    data class Success(val show: PodcastShow, val frequency: Float) : RssAddResult
    data class Failure(val message: String) : RssAddResult
}

/** 订阅管理里「刷新订阅源」的结果 */
sealed interface RefreshResult {
    data class Updated(val added: Int, val total: Int) : RefreshResult
    data class UpToDate(val total: Int) : RefreshResult
    data class Failure(val message: String) : RefreshResult
}
