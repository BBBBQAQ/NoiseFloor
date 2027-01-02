package com.bbbbqaq.noisefloor.data.rss

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class XiaoyuzhouWebTest {

    private val podcastJson = """
        {
          "props": {
            "pageProps": {
              "podcast": {
                "pid": "68981df29e7bcd326eb91d88",
                "title": "罗永浩的十字路口",
                "author": "罗永浩的十字路口",
                "description": "一档由罗永浩主持的深度播客节目",
                "image": {"picUrl": "https://image.xyzcdn.net/cover.png"},
                "episodes": [
                  {
                    "eid": "6b0e25198006ecbdc5ffe607",
                    "title": "第三期：张国伟×罗永浩",
                    "description": "本期嘉宾：张国伟",
                    "duration": 7890,
                    "pubDate": "2026-12-01T05:07:05.849Z",
                    "isPrivateMedia": false,
                    "payType": "FREE",
                    "status": "NORMAL",
                    "enclosure": {"url": "https://media.xyzcdn.net/a.m4a"},
                    "image": {"picUrl": "https://image.xyzcdn.net/ep3.png"}
                  },
                  {
                    "eid": "6afbb377fe62f8f52c4c4f3a",
                    "title": "付费单集",
                    "description": "需购买",
                    "duration": 600,
                    "pubDate": "2026-11-20T04:00:00.000Z",
                    "isPrivateMedia": false,
                    "payType": "PAY_EPISODE",
                    "status": "NORMAL",
                    "enclosure": {"url": "https://media.xyzcdn.net/paid.m4a"}
                  },
                  {
                    "eid": "6aea8204c96c8942ec16ee88",
                    "title": "第二期：只有 media 地址",
                    "description": "",
                    "shownotes": "文字版 shownotes",
                    "duration": 6000.5,
                    "pubDate": "2026-11-10T04:00:00.000Z",
                    "isPrivateMedia": false,
                    "payType": "FREE",
                    "status": "NORMAL",
                    "media": {"source": {"url": "https://media.xyzcdn.net/b.m4a"}}
                  },
                  {
                    "eid": "6af000000000000000000001",
                    "title": "私有单集",
                    "duration": 100,
                    "pubDate": "2026-11-05T04:00:00.000Z",
                    "isPrivateMedia": true,
                    "payType": "FREE",
                    "status": "NORMAL",
                    "enclosure": {"url": "https://media.xyzcdn.net/private.m4a"}
                  }
                ]
              }
            }
          }
        }
    """.trimIndent()

    private fun page(json: String) = "<html><body><script id=\"__NEXT_DATA__\" type=\"application/json\">$json</script></body></html>"

    @Test
    fun recognizesXiaoyuzhouLinks() {
        assertTrue(XiaoyuzhouWeb.isXiaoyuzhouLink("https://www.xiaoyuzhoufm.com/podcast/68981df29e7bcd326eb91d88"))
        assertTrue(XiaoyuzhouWeb.isXiaoyuzhouLink("https://xiaoyuzhoufm.com/episode/6b0e25198006ecbdc5ffe607?utm_source=x"))
        assertFalse(XiaoyuzhouWeb.isXiaoyuzhouLink("https://www.xiaoyuzhoufm.com/"))
        assertFalse(XiaoyuzhouWeb.isXiaoyuzhouLink("https://feed.xyzfm.space/wmnkvmrpwuww"))
        assertFalse(XiaoyuzhouWeb.isXiaoyuzhouLink("https://feeds.example.com/podcast/abc"))
        assertFalse(XiaoyuzhouWeb.isXiaoyuzhouLink(""))
    }

    @Test
    fun parsesPodcastPageIntoFeed() {
        val pageUrl = "https://www.xiaoyuzhoufm.com/podcast/68981df29e7bcd326eb91d88"
        val feed = XiaoyuzhouWeb.parseFeed(page(podcastJson), pageUrl)
        assertEquals(pageUrl, feed.feedUrl)
        assertEquals("罗永浩的十字路口", feed.title)
        assertEquals("罗永浩的十字路口", feed.author)
        assertEquals("一档由罗永浩主持的深度播客节目", feed.description)
        assertEquals("https://image.xyzcdn.net/cover.png", feed.artworkUrl)

        // 付费、私有单集被过滤；按发布时间倒序
        assertEquals(listOf("第三期：张国伟×罗永浩", "第二期：只有 media 地址"), feed.items.map { it.title })

        val newest = feed.items[0]
        assertEquals("6b0e25198006ecbdc5ffe607", newest.guid)
        assertEquals(7890, newest.durationSec)
        assertEquals("https://media.xyzcdn.net/a.m4a", newest.audioUrl)
        assertEquals("https://image.xyzcdn.net/ep3.png", newest.artworkUrl)
        assertEquals("https://www.xiaoyuzhoufm.com/episode/6b0e25198006ecbdc5ffe607", newest.link)
        assertEquals(1796101625849L, newest.pubDateMillis)
        assertTrue(newest.description.contains("张国伟"))

        // media.source.url 兜底；duration 小数取整；description 为空用 shownotes
        val second = feed.items[1]
        assertEquals("https://media.xyzcdn.net/b.m4a", second.audioUrl)
        assertEquals(6000, second.durationSec)
        assertEquals("文字版 shownotes", second.description)

        val mapped = RssSubscriptionMapper.toShow(feed, nowMillis = 1796101625849L)
        assertEquals(2, mapped.episodes.size)
        assertEquals(pageUrl, mapped.feedUrl)
    }

    @Test
    fun extractsPodcastIdFromEpisodePage() {
        val episodeJson = """
            {"props":{"pageProps":{"episode":{"eid":"6b0e25198006ecbdc5ffe607","pid":"68981df29e7bcd326eb91d88","title":"x"}}}}
        """.trimIndent()
        assertEquals("68981df29e7bcd326eb91d88", XiaoyuzhouWeb.extractEpisodePodcastId(page(episodeJson)))
        assertNull(XiaoyuzhouWeb.extractEpisodePodcastId("<html><body>nothing</body></html>"))
    }

    @Test
    fun rejectsPagesWithoutPodcastData() {
        val err = runCatching { XiaoyuzhouWeb.parseFeed("<html><body>找不到了</body></html>", "https://www.xiaoyuzhoufm.com/podcast/x") }
            .exceptionOrNull()
        assertTrue(err is IOException)
    }
}
