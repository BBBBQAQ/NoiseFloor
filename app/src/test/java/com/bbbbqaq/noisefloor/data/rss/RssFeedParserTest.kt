package com.bbbbqaq.noisefloor.data.rss

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader
import java.nio.charset.Charset

class RssFeedParserTest {

    private val feedUrl = "https://feeds.example.com/show.xml"

    @Test
    fun parsesStandardRssWithItunesFieldsAndChapters() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"
                 xmlns:podcast="https://podcastindex.org/namespace/1.0">
              <channel>
                <title><![CDATA[夜航电台]]></title>
                <description>一档深夜闲聊节目</description>
                <itunes:author>阿远</itunes:author>
                <itunes:image href="https://img.example.com/cover.jpg"/>
                <item>
                  <title>第 12 期 &amp; 番外</title>
                  <guid isPermaLink="false">ep-12</guid>
                  <pubDate>Wed, 02 Jan 2027 12:30:00 +0800</pubDate>
                  <description><![CDATA[<p>本期聊了聊 <b>声音</b> 的质感。</p>]]></description>
                  <enclosure url="https://cdn.example.com/ep12.mp3" length="12345" type="audio/mpeg"/>
                  <itunes:duration>01:02:03</itunes:duration>
                  <itunes:image href="https://img.example.com/ep12.jpg"/>
                  <podcast:chapters url="/chapters/ep12.json" type="application/json+chapters"/>
                </item>
              </channel>
            </rss>
        """.trimIndent()
        val feed = RssFeedParser.parse(StringReader(xml), feedUrl)
        assertEquals("夜航电台", feed.title)
        assertEquals("阿远", feed.author)
        assertEquals("https://img.example.com/cover.jpg", feed.artworkUrl)
        assertEquals(1, feed.items.size)
        val item = feed.items[0]
        assertEquals("第 12 期 & 番外", item.title)
        assertEquals("ep-12", item.guid)
        assertEquals("https://cdn.example.com/ep12.mp3", item.audioUrl)
        assertEquals(3723, item.durationSec)
        assertEquals("https://img.example.com/ep12.jpg", item.artworkUrl)
        assertEquals("https://feeds.example.com/chapters/ep12.json", item.chaptersUrl)
        assertEquals("本期聊了聊 声音 的质感。", stripHtml(item.description))
        assertNotNull(item.pubDateMillis)
    }

    @Test
    fun parsesAtomFeedWithEnclosureLink() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>城市漫游指南</title>
              <subtitle>走路的时候听什么</subtitle>
              <author><name>小周</name></author>
              <entry>
                <id>tag:example.com,2027:ep-1</id>
                <title>第一期：出发</title>
                <published>2027-01-01T08:00:00Z</published>
                <summary>开场白</summary>
                <link rel="alternate" type="text/html" href="https://example.com/ep1"/>
                <link rel="enclosure" type="audio/mpeg" href="https://cdn.example.com/ep1.mp3"/>
              </entry>
            </feed>
        """.trimIndent()
        val feed = RssFeedParser.parse(StringReader(xml), feedUrl)
        assertEquals("城市漫游指南", feed.title)
        assertEquals("小周", feed.author)
        assertEquals(1, feed.items.size)
        assertEquals("https://cdn.example.com/ep1.mp3", feed.items[0].audioUrl)
        assertEquals("https://example.com/ep1", feed.items[0].link)
        assertEquals("tag:example.com,2027:ep-1", feed.items[0].guid)
    }

    @Test
    fun resolvesRelativeAndProtocolRelativeAudioUrls() {
        val xml = """
            <rss version="2.0"><channel><title>相对地址</title>
              <item><title>相对路径</title><enclosure url="/media/a.mp3" type="audio/mpeg"/></item>
              <item><title>协议相对</title><enclosure url="//cdn.example.com/b.m4a" type="audio/x-m4a"/></item>
            </channel></rss>
        """.trimIndent()
        val feed = RssFeedParser.parse(StringReader(xml), "https://feeds.example.com/show.xml")
        assertEquals("https://feeds.example.com/media/a.mp3", feed.items[0].audioUrl)
        assertEquals("https://cdn.example.com/b.m4a", feed.items[1].audioUrl)
    }

    @Test
    fun fallsBackToMediaContentAndAudioLink() {
        val xml = """
            <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/"><channel><title>只有 media:content</title>
              <item>
                <title>media 单集</title>
                <media:content url="https://cdn.example.com/media.m4a" type="audio/x-m4a"/>
              </item>
              <item>
                <title>只有音频链接</title>
                <link>https://cdn.example.com/link-audio.mp3?token=abc</link>
              </item>
            </channel></rss>
        """.trimIndent()
        val feed = RssFeedParser.parse(StringReader(xml), feedUrl)
        assertEquals("https://cdn.example.com/media.m4a", feed.items[0].audioUrl)
        assertEquals("https://cdn.example.com/link-audio.mp3?token=abc", feed.items[1].audioUrl)
    }

    @Test
    fun extractsPodloveChapters() {
        val xml = """
            <rss version="2.0" xmlns:psc="http://podlove.org/simple-chapters"><channel><title>章节</title>
              <item>
                <title>带章节</title>
                <enclosure url="https://cdn.example.com/c.mp3" type="audio/mpeg"/>
                <psc:chapters>
                  <psc:chapter start="00:00:00.000" title="开场"/>
                  <psc:chapter start="00:05:30.000" title="正题"/>
                </psc:chapters>
              </item>
            </channel></rss>
        """.trimIndent()
        val feed = RssFeedParser.parse(StringReader(xml), feedUrl)
        assertEquals(listOf("开场" to 0, "正题" to 330), feed.items[0].chapters.map { it.title to it.startSec })
    }

    @Test
    fun toleratesHtmlEntitiesBareAmpersandsControlCharsAndLeadingWhitespace() {
        val xml = "\uFEFF  \n" + """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0"><channel>
              <title>噪音 &amp; 底噪</title>
              <description>第一行&nbsp;第二段&mdash;结束 &#8212; ok</description>
              <item>
                <title>Tom & Jerry&hellip;</title>
                <description>Rock & Roll &#39;90s&#8212;${'\u0001'}控制字符</description>
                <enclosure url="https://cdn.example.com/x.mp3" type="audio/mpeg"/>
              </item>
            </channel></rss>
        """.trimIndent()
        val feed = RssFeedParser.parse(StringReader(xml), feedUrl)
        assertEquals("噪音 & 底噪", feed.title)
        assertEquals("第一行 第二段—结束 — ok", feed.description)
        assertEquals("Tom & Jerry…", stripHtml(feed.items[0].title))
        assertEquals("Rock & Roll '90s— 控制字符", stripHtml(feed.items[0].description))
        assertEquals("笑脸 😀", stripHtml("笑脸 &#x1F600;"))
    }

    @Test
    fun repairsUnterminatedCdataBeforeItemClose() {
        val xml = """
            <rss version="2.0"><channel><title>坏 CDATA</title>
              <item>
                <title>漏了结束标记</title>
                <description><![CDATA[这一段描述忘了写 CDATA 结束标记
              </item>
              <item>
                <title>正常单集</title>
                <enclosure url="https://cdn.example.com/ok.mp3" type="audio/mpeg"/>
              </item>
            </channel></rss>
        """.trimIndent()
        val feed = RssFeedParser.parse(StringReader(xml), feedUrl)
        assertEquals(2, feed.items.size)
        assertTrue(feed.items[0].description.contains("忘了写 CDATA 结束标记"))
        assertEquals("https://cdn.example.com/ok.mp3", feed.items[1].audioUrl)
    }

    @Test
    fun decodesGbkFeedUsingDetectedCharset() {
        val xml = """
            <?xml version="1.0" encoding="GBK"?>
            <rss version="2.0"><channel>
              <title>中文播客标题</title>
              <item>
                <title>第一期节目</title>
                <enclosure url="https://cdn.example.com/gbk.mp3" type="audio/mpeg"/>
              </item>
            </channel></rss>
        """.trimIndent()
        val bytes = xml.toByteArray(Charset.forName("GBK"))
        val charset = FeedFetchSupport.detectCharset("application/xml", bytes.copyOf(256))
        assertEquals("GBK", charset.name())
        val feed = RssFeedParser.parse(StringReader(String(bytes, charset)), feedUrl)
        assertEquals("中文播客标题", feed.title)
        assertEquals("第一期节目", feed.items[0].title)
    }

    @Test
    fun readsAuthorFromItunesOwnerWhenAuthorMissing() {
        val xml = """
            <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"><channel>
              <title>所有者</title>
              <itunes:owner><itunes:name>主播甲</itunes:name><itunes:email>a@example.com</itunes:email></itunes:owner>
              <item><title>一集</title><enclosure url="https://cdn.example.com/o.mp3" type="audio/mpeg"/></item>
            </channel></rss>
        """.trimIndent()
        val feed = RssFeedParser.parse(StringReader(xml), feedUrl)
        assertEquals("主播甲", feed.author)
    }

    @Test
    fun rejectsNonFeedDocument() {
        val result = runCatching { RssFeedParser.parse(StringReader("<html><body>hello</body></html>"), feedUrl) }
        assertTrue(result.isFailure)
        assertNull(result.getOrNull())
    }
}
