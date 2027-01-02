package com.bbbbqaq.noisefloor.data.rss

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ApplePodcastCatalogTest {

    private val sampleLookup = """
        {
          "resultCount": 4,
          "results": [
            {
              "wrapperType": "track",
              "kind": "podcast",
              "collectionId": 1834069371,
              "collectionName": "罗永浩的十字路口",
              "artistName": "罗永浩的十字路口",
              "feedUrl": "https://feed.xyzfm.space/wmnkvmrpwuww",
              "artworkUrl600": "https://is1-ssl.mzstatic.com/image/thumb/cover/600x600bb.jpg",
              "trackCount": 3
            },
            {
              "wrapperType": "podcastEpisode",
              "kind": "podcast-episode",
              "trackId": 1000804992423,
              "trackName": "第三期：张国伟×罗永浩",
              "description": "<p>用貌似最不正经的方式</p>",
              "releaseDate": "2026-12-01T05:07:05Z",
              "trackTimeMillis": 7890000,
              "episodeUrl": "https://dts-api.xiaoyuzhoufm.com/track/a/b/media.xyzcdn.net/c.m4a",
              "previewUrl": "https://dts-api.xiaoyuzhoufm.com/track/a/b/media.xyzcdn.net/c.m4a",
              "artworkUrl600": "https://is1-ssl.mzstatic.com/image/thumb/ep3/600x600bb.jpg",
              "collectionName": "罗永浩的十字路口",
              "feedUrl": "https://feed.xyzfm.space/wmnkvmrpwuww"
            },
            {
              "wrapperType": "podcastEpisode",
              "kind": "podcast-episode",
              "trackId": 1000802400745,
              "trackName": "第一期：陈晓卿×罗永浩",
              "description": "一直被命运推着",
              "releaseDate": "2026-11-17T04:00:10Z",
              "trackTimeMillis": 15554000,
              "episodeUrl": "https://dts-api.xiaoyuzhoufm.com/track/a/c/media.xyzcdn.net/d.m4a",
              "collectionName": "罗永浩的十字路口"
            },
            {
              "wrapperType": "podcastEpisode",
              "kind": "podcast-episode",
              "trackId": 1000803000000,
              "trackName": "第二期：只有预览地址",
              "shortDescription": "只有预览地址",
              "releaseDate": "2026-11-24T04:00:00Z",
              "trackTimeMillis": 600000,
              "episodeUrl": "",
              "previewUrl": "https://dts-api.xiaoyuzhoufm.com/track/a/e/media.xyzcdn.net/f.m4a"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun recognizesLookupUrlsOnlyForPersistedCatalogAddresses() {
        assertEquals("1834069371", ApplePodcastCatalog.collectionIdFromLookupUrl(ApplePodcastCatalog.lookupUrl("1834069371")))
        assertEquals(
            "1834069371",
            ApplePodcastCatalog.collectionIdFromLookupUrl("https://itunes.apple.com/lookup?id=1834069371&country=cn")
        )
        // resolveFeedUrl 用的查询（带 entity）不是持久化地址
        assertNull(ApplePodcastCatalog.collectionIdFromLookupUrl("https://itunes.apple.com/lookup?id=1834069371&entity=podcast&country=cn"))
        assertNull(ApplePodcastCatalog.collectionIdFromLookupUrl("https://feeds.example.com/lookup?id=123"))
        assertNull(ApplePodcastCatalog.collectionIdFromLookupUrl("https://itunes.apple.com/lookup?id=abc"))
        assertNull(ApplePodcastCatalog.collectionIdFromLookupUrl(null))
        assertNull(ApplePodcastCatalog.collectionIdFromLookupUrl(""))
    }

    @Test
    fun parsesCatalogEpisodesIntoFeed() {
        val feed = ApplePodcastCatalog.parseFeed(sampleLookup, "1834069371")
        assertEquals("https://itunes.apple.com/lookup?id=1834069371", feed.feedUrl)
        assertEquals("罗永浩的十字路口", feed.title)
        assertEquals("罗永浩的十字路口", feed.author)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/cover/600x600bb.jpg", feed.artworkUrl)
        assertEquals(3, feed.items.size)

        // 按发布时间倒序
        val titles = feed.items.map { it.title }
        assertEquals(listOf("第三期：张国伟×罗永浩", "第二期：只有预览地址", "第一期：陈晓卿×罗永浩"), titles)

        val newest = feed.items[0]
        assertEquals("1000804992423", newest.guid)
        assertEquals(7890, newest.durationSec)
        assertEquals(1796101625000L, newest.pubDateMillis)
        assertEquals("https://dts-api.xiaoyuzhoufm.com/track/a/b/media.xyzcdn.net/c.m4a", newest.audioUrl)
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/ep3/600x600bb.jpg", newest.artworkUrl)
        assertTrue(newest.description.contains("不正经"))

        // episodeUrl 为空时退回 previewUrl
        assertEquals("https://dts-api.xiaoyuzhoufm.com/track/a/e/media.xyzcdn.net/f.m4a", feed.items[1].audioUrl)
        assertEquals("只有预览地址", feed.items[1].description)

        // 可映射成可订阅节目
        val mapped = RssSubscriptionMapper.toShow(feed, nowMillis = 1796101625000L)
        assertEquals(3, mapped.episodes.size)
        assertEquals("https://itunes.apple.com/lookup?id=1834069371", mapped.feedUrl)
    }

    @Test
    fun picksBestNameMatchFromDirectorySearch() {
        val candidates = listOf(
            DiscoverPodcast(collectionId = "1", name = "岩中花述·番外", artist = "A", genre = "文化"),
            DiscoverPodcast(collectionId = "2", name = "岩中花述", artist = "B", genre = "文化"),
            DiscoverPodcast(collectionId = "3", name = "岩中花述 精选", artist = "C", genre = "文化")
        )
        assertEquals("2", ApplePodcastCatalog.pickBestMatch(candidates, "岩中花述")?.collectionId)
        assertEquals("2", ApplePodcastCatalog.pickBestMatch(candidates, " 岩中花述 ")?.collectionId)
        assertEquals("1", ApplePodcastCatalog.pickBestMatch(candidates, "岩中花述·番外")?.collectionId)
        // 无精确匹配时接受包含关系
        assertEquals("3", ApplePodcastCatalog.pickBestMatch(candidates, "岩中花述 精选")?.collectionId)
        assertNull(ApplePodcastCatalog.pickBestMatch(candidates, "完全无关的节目"))
        assertNull(ApplePodcastCatalog.pickBestMatch(emptyList(), "岩中花述"))
    }

    @Test
    fun rejectsMalformedOrEmptyCatalogPayload() {
        val bad = runCatching { ApplePodcastCatalog.parseFeed("{\"resultCount\":0}", "1") }.exceptionOrNull()
        assertTrue(bad is IOException)
        val empty = ApplePodcastCatalog.parseFeed("{\"resultCount\":0,\"results\":[]}", "1")
        assertTrue(empty.items.isEmpty())
        assertEquals("https://itunes.apple.com/lookup?id=1", empty.feedUrl)
        assertNotNull(empty.title)
    }
}
