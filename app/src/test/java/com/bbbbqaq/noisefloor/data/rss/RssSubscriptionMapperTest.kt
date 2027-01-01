package com.bbbbqaq.noisefloor.data.rss

import com.bbbbqaq.noisefloor.data.EpisodeChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** RSS 订阅映射：章节提取、语境标签、单集字段映射与稳定 ID、HTML 剥除 */
class RssSubscriptionMapperTest {

    private val hour = 3_600_000L

    private fun feed(
        url: String = "https://example.com/feed.xml",
        title: String = "测试节目",
        description: String = "节目简介",
        items: List<RssItem>
    ) = RssFeed(
        feedUrl = url,
        title = title,
        author = "主播甲",
        description = description,
        artworkUrl = "https://example.com/cover.jpg",
        items = items
    )

    private fun item(
        guid: String = "g1",
        title: String = "单集标题",
        description: String = "单集简介",
        audioUrl: String? = "https://example.com/ep1.mp3",
        durationSec: Int? = 600,
        pubDateMillis: Long? = null,
        artworkUrl: String? = null,
        chapters: List<EpisodeChapter> = emptyList()
    ) = RssItem(
        guid = guid,
        title = title,
        description = description,
        audioUrl = audioUrl,
        durationSec = durationSec,
        pubDateMillis = pubDateMillis,
        artworkUrl = artworkUrl,
        chapters = chapters
    )

    // —— extractChapters ——

    @Test
    fun `extractChapters parses minute and second timestamps`() {
        val chapters = RssSubscriptionMapper.extractChapters("00:00 开场白\n12:30 正题\n25:00 收尾")
        assertEquals(
            listOf(EpisodeChapter("开场白", 0), EpisodeChapter("正题", 750), EpisodeChapter("收尾", 1500)),
            chapters
        )
    }

    @Test
    fun `extractChapters parses hour timestamps`() {
        val chapters = RssSubscriptionMapper.extractChapters("00:00:00 开场\n01:02:03 第二章")
        assertEquals(listOf(EpisodeChapter("开场", 0), EpisodeChapter("第二章", 3723)), chapters)
    }

    @Test
    fun `extractChapters strips bullet and dash prefixes`() {
        val chapters = RssSubscriptionMapper.extractChapters("• 03:15 话题\n- 04:00 第二段")
        assertEquals(listOf(EpisodeChapter("话题", 195), EpisodeChapter("第二段", 240)), chapters)
    }

    @Test
    fun `extractChapters sorts by start time and dedupes same start`() {
        val chapters = RssSubscriptionMapper.extractChapters("00:00 甲\n00:00 乙\n02:00 丙")
        assertEquals(listOf(EpisodeChapter("甲", 0), EpisodeChapter("丙", 120)), chapters)
        val unsorted = RssSubscriptionMapper.extractChapters("02:00 后\n00:00 前")
        assertEquals(listOf(EpisodeChapter("前", 0), EpisodeChapter("后", 120)), unsorted)
    }

    @Test
    fun `extractChapters rejects single or late-starting timestamps`() {
        assertTrue(RssSubscriptionMapper.extractChapters("00:00 只有一章").isEmpty())
        assertTrue(RssSubscriptionMapper.extractChapters("11:00 太晚\n12:00 更晚").isEmpty())
        assertTrue(RssSubscriptionMapper.extractChapters("").isEmpty())
        assertTrue(RssSubscriptionMapper.extractChapters("没有时间戳的正文").isEmpty())
    }

    @Test
    fun `extractChapters trims separator chars and caps title length`() {
        val longTitle = "很长的标题".repeat(20)
        val chapters = RssSubscriptionMapper.extractChapters("00:10 - 标题\n01:00 $longTitle")
        assertEquals("标题", chapters[0].title)
        assertEquals(48, chapters[1].title.length)
    }

    // —— inferCategoryTag ——

    @Test
    fun `inferCategoryTag routes by keywords with fallback talk`() {
        assertEquals("morning", RssSubscriptionMapper.inferCategoryTag("晨间新闻早报"))
        assertEquals("night", RssSubscriptionMapper.inferCategoryTag("助眠白噪音"))
        assertEquals("story", RssSubscriptionMapper.inferCategoryTag("历史故事"))
        assertEquals("tech", RssSubscriptionMapper.inferCategoryTag("科技访谈"))
        assertEquals("talk", RssSubscriptionMapper.inferCategoryTag("随便聊聊"))
    }

    // —— toShow ——

    @Test
    fun `toShow keeps only http or https audio items`() {
        val show = RssSubscriptionMapper.toShow(
            feed(
                items = listOf(
                    item(guid = "a", audioUrl = "https://example.com/a.mp3"),
                    item(guid = "b", audioUrl = "ftp://example.com/b.mp3"),
                    item(guid = "c", audioUrl = null)
                )
            )
        )
        assertEquals(1, show.episodes.size)
        assertEquals("https://example.com/a.mp3", show.episodes[0].audioUrl)
    }

    @Test
    fun `toShow caps episodes at 40`() {
        val show = RssSubscriptionMapper.toShow(
            feed(items = (1..45).map { item(guid = "g$it", audioUrl = "https://example.com/$it.mp3") })
        )
        assertEquals(40, show.episodes.size)
    }

    @Test
    fun `toShow generates stable ids per feed and guid`() {
        val f = feed(items = listOf(item(guid = "episode-7")))
        val first = RssSubscriptionMapper.toShow(f, nowMillis = 1_000L)
        val second = RssSubscriptionMapper.toShow(f, nowMillis = 9_000L)
        assertEquals(first.id, second.id)
        assertEquals(first.episodes[0].id, second.episodes[0].id)
        assertTrue(first.id.startsWith("show_"))
        assertTrue(first.episodes[0].id.startsWith("ep_"))
        val otherFeed = RssSubscriptionMapper.toShow(f.copy(feedUrl = "https://other.example.com/feed.xml"))
        assertNotEquals(first.id, otherFeed.id)
        assertNotEquals(first.episodes[0].id, otherFeed.episodes[0].id)
    }

    @Test
    fun `toShow labels episodes newest first reverse numbering`() {
        val show = RssSubscriptionMapper.toShow(
            feed(
                items = listOf(
                    item(guid = "new", audioUrl = "https://example.com/new.mp3"),
                    item(guid = "old", audioUrl = "https://example.com/old.mp3")
                )
            )
        )
        assertEquals("第2期", show.episodes[0].episodeLabel)
        assertEquals("第1期", show.episodes[1].episodeLabel)
    }

    @Test
    fun `toShow estimates duration when missing and clamps extreme values`() {
        val show = RssSubscriptionMapper.toShow(
            feed(
                items = listOf(
                    item(guid = "missing", durationSec = null),
                    item(guid = "huge", durationSec = 99_999),
                    item(guid = "zero", durationSec = 0)
                )
            )
        )
        assertEquals(RssSubscriptionMapper.ESTIMATED_DURATION_SEC, show.episodes[0].durationSec)
        assertEquals(6 * 3600, show.episodes[1].durationSec)
        assertEquals(1, show.episodes[2].durationSec)
    }

    @Test
    fun `toShow propagates item artwork and falls back to feed artwork`() {
        val show = RssSubscriptionMapper.toShow(
            feed(
                items = listOf(
                    item(guid = "with", artworkUrl = "https://example.com/ep.jpg"),
                    item(guid = "without", artworkUrl = null)
                )
            )
        )
        assertEquals("https://example.com/cover.jpg", show.artworkUrl)
        assertEquals("https://example.com/ep.jpg", show.episodes[0].artworkUrl)
        assertEquals(null, show.episodes[1].artworkUrl)
    }

    @Test
    fun `toShow prefers explicit chapters and otherwise extracts from description`() {
        val explicit = listOf(EpisodeChapter("显式章", 30), EpisodeChapter("显式二", 90))
        val show = RssSubscriptionMapper.toShow(
            feed(
                items = listOf(
                    item(guid = "explicit", description = "00:00 简介章\n01:00 简介二", chapters = explicit),
                    item(guid = "derived", description = "00:00 简介章\n01:00 简介二")
                )
            )
        )
        assertEquals(explicit, show.episodes[0].chapters)
        assertEquals(listOf(EpisodeChapter("简介章", 0), EpisodeChapter("简介二", 60)), show.episodes[1].chapters)
    }

    @Test
    fun `toShow maps relative publish labels`() {
        val now = 10 * 24 * hour
        val show = RssSubscriptionMapper.toShow(
            feed(
                items = listOf(
                    item(guid = "m", pubDateMillis = now - 30 * 60_000L),
                    item(guid = "h", pubDateMillis = now - 3 * hour),
                    item(guid = "d", pubDateMillis = now - 2 * 24 * hour),
                    item(guid = "w", pubDateMillis = now - 14 * 24 * hour),
                    item(guid = "y", pubDateMillis = now - 60 * 24 * hour),
                    item(guid = "n", pubDateMillis = null),
                    item(guid = "future", pubDateMillis = now + hour)
                )
            ),
            nowMillis = now
        )
        val labels = show.episodes.map { it.publishedLabel }
        assertEquals("30 分钟前", labels[0])
        assertEquals("3 小时前", labels[1])
        assertEquals("2 天前", labels[2])
        assertEquals("2 周前", labels[3])
        assertTrue(Regex("\\d{4}-\\d{2}-\\d{2}").matches(labels[4]))
        assertEquals("RSS 新更", labels[5])
        assertEquals("1 分钟前", labels[6])
    }

    @Test
    fun `toShow strips html and falls back for blank fields`() {
        val show = RssSubscriptionMapper.toShow(
            feed(
                title = "",
                description = "",
                items = listOf(item(guid = "x", title = "<b>标题</b> &amp; 副题", description = ""))
            )
        )
        assertEquals("RSS 订阅", show.showName)
        assertEquals("主播甲", show.host)
        assertEquals("标题 & 副题", show.episodes[0].title)
        assertEquals("来自 RSS 订阅的音频单集", show.episodes[0].summary)
        // 简介为空时文稿保持为空，由节目详情页用 summary 兜底展示
        assertEquals("", show.episodes[0].showNotes)
        assertTrue(show.episodes[0].isUnplayed)
    }

    // —— stripHtml ——

    @Test
    fun `stripHtml removes tags converts block ends and decodes entities`() {
        val raw = "<p>你好&nbsp;世界</p>&lt;Tag&gt; &amp; &quot;引号&quot; &#39;单引号&#39;"
        assertEquals("你好 世界\n<Tag> & \"引号\" '单引号'", stripHtml(raw))
    }

    @Test
    fun `stripHtml drops script and style bodies`() {
        assertEquals("正文 结束", stripHtml("正文<script>alert(1)</script><style>.a{}</style>结束"))
    }

    @Test
    fun `stripHtml returns empty for blank input`() {
        assertEquals("", stripHtml("   "))
    }
}
