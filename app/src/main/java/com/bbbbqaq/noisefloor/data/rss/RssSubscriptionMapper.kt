package com.bbbbqaq.noisefloor.data.rss

import com.bbbbqaq.noisefloor.data.EpisodeChapter
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * RSS 订阅源 → 应用内 [PodcastShow] 的映射：
 *  - 节目 / 单集 ID 用 feedUrl + guid 哈希生成，重复订阅同一源时 ID 稳定
 *  - 依据标题与简介推断语境标签，供 FrequencyAllocator 自动落位到对应频段区间
 *  - 无 itunes:duration 时给 20 分钟估算值，实际时长由 Media3 解析后回写
 */
object RssSubscriptionMapper {

    private const val MAX_EPISODES = 40
    /** 无 itunes:duration 时的 20 分钟估算值；Media3 解析出真实时长后会回写，刷新合并时不应被它覆盖 */
    const val ESTIMATED_DURATION_SEC = 1200
    private const val MAX_DURATION_SEC = 6 * 3600
    private const val SUMMARY_MAX = 140
    private const val NOTES_MAX = 800

    fun toShow(feed: RssFeed, nowMillis: Long = System.currentTimeMillis()): PodcastShow {
        val playable = feed.items
            .filter { item -> item.audioUrl?.let { it.startsWith("http://") || it.startsWith("https://") } == true }
            .take(MAX_EPISODES)

        val showTitle = feed.title.ifBlank { "RSS 订阅" }
        val showSummary = feed.description.ifBlank { playable.firstOrNull()?.description?.let(::stripHtml).orEmpty() }.take(1200)
        val tag = inferCategoryTag(
            buildString {
                append(showTitle).append(' ').append(feed.description)
                playable.take(5).forEach { append(' ').append(it.title).append(' ').append(it.description.take(60)) }
            }
        )
        val total = playable.size
        val episodes = playable.mapIndexed { idx, item ->
            val stableKey = item.guid.ifBlank { item.audioUrl.orEmpty() }
            val hash = sha1("${feed.feedUrl}|$stableKey").take(12)
            val description = stripHtml(item.description).ifBlank { stripHtml(item.summary) }
            val label = "第${(total - idx).coerceAtLeast(1)}期"
            PodcastEpisode(
                id = "ep_$hash",
                episodeLabel = label,
                title = stripHtml(item.title).ifBlank { label },
                durationSec = (item.durationSec ?: ESTIMATED_DURATION_SEC).coerceIn(1, MAX_DURATION_SEC),
                initialPositionSec = 0,
                publishedLabel = relativeLabel(item.pubDateMillis, nowMillis),
                summary = description.take(SUMMARY_MAX).ifBlank { "来自 RSS 订阅的音频单集" },
                showNotes = description.take(NOTES_MAX),
                chapters = item.chapters.ifEmpty { extractChapters(description) },
                isUnplayed = true,
                audioUrl = item.audioUrl,
                artworkUrl = item.artworkUrl,
                publishedAt = item.pubDateMillis,
                firstSeenAt = nowMillis
            )
        }.distinctBy { it.id } // 同一源里 guid 重复的条目只保留一条，避免单集列表与在听出现重复

        return PodcastShow(
            id = "show_" + sha1(feed.feedUrl).take(12),
            showName = showTitle.take(28),
            host = feed.author.ifBlank { "RSS 订阅" },
            category = "RSS 订阅",
            categoryTag = tag,
            isQueued = false,
            hasNewUpdate = true,
            episodes = episodes,
            feedUrl = feed.feedUrl,
            artworkUrl = feed.artworkUrl,
            summary = showSummary
        )
    }

    /**
     * 从节目简介/时间轴里提取章节：识别行首或行首括号里的 00:00 / 00:00:00 时间戳，
     * 其后同一行的文字作为章节标题。至少 2 个递增章节且起点在 10 分钟内才认为有效，
     * 避免把正文里偶然出现的时间数字误判成章节。
     */
    fun extractChapters(notes: String): List<EpisodeChapter> {
        if (notes.isBlank()) return emptyList()
        val time = Regex("^(\\d{1,2}):(\\d{2})(?::(\\d{2}))?")
        val junk = Regex("^[\\s•·\\-–—*|>]+")
        val out = mutableListOf<EpisodeChapter>()
        for (rawLine in notes.lines()) {
            val line = rawLine.trim().replace(junk, "")
            if (line.isEmpty()) continue
            val m = time.find(line) ?: continue
            val g1 = m.groupValues[1].toIntOrNull() ?: continue
            val g2 = m.groupValues[2].toIntOrNull() ?: continue
            val g3 = m.groupValues[3].toIntOrNull()
            val sec = if (g3 != null) g1 * 3600 + g2 * 60 + g3 else g1 * 60 + g2
            var title = line.substring(m.range.last + 1)
                .trim { it.isWhitespace() || it in "-–—:：、.．|·*[]()（）【】" }
            if (title.isBlank()) continue
            title = title.replace(Regex("\\s+"), " ").take(48)
            out.add(EpisodeChapter(title = title, startSec = sec))
        }
        val sorted = out.sortedBy { it.startSec }.distinctBy { it.startSec }
        return if (sorted.size >= 2 && sorted.first().startSec <= 600) sorted.take(50) else emptyList()
    }

    /** 语境标签推断：只依赖标题/简介关键词，最终落位仍由 FrequencyAllocator 决定 */
    fun inferCategoryTag(text: String): String {
        val lower = text.lowercase()
        val rules: List<Pair<String, List<String>>> = listOf(
            "morning" to listOf("早报", "早间", "晨间", "快讯", "新闻", "资讯", "daily", "morning", "brief"),
            "night" to listOf("夜", "眠", "助睡", "音乐", "唱片", "环境声", "白噪", "安睡", "sleep", "night", "ambient"),
            "story" to listOf("故事", "文化", "历史", "读书", "书", "电影", "长谈", "说书", "口述", "story", "history", "culture"),
            "tech" to listOf("科技", "极客", "硬件", "商业", "创业", "访谈", "对话", "设计", "tech", "design", "business", "startup")
        )
        for ((tag, keywords) in rules) {
            if (keywords.any { lower.contains(it) }) return tag
        }
        return "talk"
    }

    private fun relativeLabel(pubMillis: Long?, nowMillis: Long): String {
        if (pubMillis == null) return "RSS 新更"
        val diff = (nowMillis - pubMillis).coerceAtLeast(0L)
        val hour = 3_600_000L
        val day = 24 * hour
        return when {
            diff < hour -> "${(diff / 60_000L).coerceAtLeast(1L)} 分钟前"
            diff < day -> "${diff / hour} 小时前"
            diff < 7 * day -> "${diff / day} 天前"
            diff < 30 * day -> "${diff / (7 * day)} 周前"
            else -> SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(pubMillis))
        }
    }

    private fun sha1(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
