package com.bbbbqaq.noisefloor.data

/**
 * 播客库展示层的去重身份：
 *  - 节目按订阅源地址归一（忽略协议、www 前缀、末尾斜杠与大小写），同一源订阅两次只显示一份
 *  - 单集按音频地址归一（无地址时退回单集 id），同一段音频在在听 / 更新 / 详情里只算一集
 *
 * 这些函数只做判定与折叠，不改动数据库；写入口径的去重由 RssSubscriptionMapper 与订阅判重负责。
 */
fun normalizeFeedUrl(url: String?): String {
    val raw = url?.trim().orEmpty()
    if (raw.isEmpty()) return ""
    var text = raw.lowercase()
    text = text.removePrefix("https://").removePrefix("http://")
    text = text.removePrefix("www.")
    text = text.trimEnd('/')
    return text
}

/** 单集的展示身份：有音频地址按地址，没有则退回单集 id */
fun audioIdentity(episode: PodcastEpisode): String {
    val url = episode.audioUrl?.trim().orEmpty()
    return if (url.isNotEmpty()) "url:$url" else "id:${episode.id}"
}

/** 节目的展示身份：有订阅源按归一后的源地址，没有则退回节目 id */
fun showIdentity(show: PodcastShow): String {
    val feed = normalizeFeedUrl(show.feedUrl)
    return if (feed.isNotEmpty()) "feed:$feed" else "id:${show.id}"
}

/** 同一 RSS 源里 guid 重复的条目会被折叠，保留首次出现的那一集 */
fun dedupeEpisodes(episodes: List<PodcastEpisode>): List<PodcastEpisode> =
    episodes.distinctBy { it.id }

/** 重复订阅同一订阅源的节目只保留一份（保留列表中首次出现的那一个） */
fun dedupeShows(shows: List<PodcastShow>): List<PodcastShow> =
    shows.distinctBy { showIdentity(it) }
