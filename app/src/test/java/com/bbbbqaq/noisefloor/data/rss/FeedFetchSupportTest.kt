package com.bbbbqaq.noisefloor.data.rss

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FeedFetchSupportTest {

    @Test
    fun normalizesPodcastClientSchemeAndWhitespace() {
        assertEquals("https://feeds.example.com/a.xml", FeedFetchSupport.normalizeFeedInput("  https://feeds.example.com/a.xml \n"))
        assertEquals("http://feeds.example.com/a.xml", FeedFetchSupport.normalizeFeedInput("feed://feeds.example.com/a.xml"))
        assertEquals("https://feeds.example.com/a.xml", FeedFetchSupport.normalizeFeedInput("feed:https://feeds.example.com/a.xml"))
        assertEquals("http://feeds.example.com/a.xml", FeedFetchSupport.normalizeFeedInput("itpc://feeds.example.com/a.xml"))
        assertEquals("http://feeds.example.com/a.xml", FeedFetchSupport.normalizeFeedInput("podcast://feeds.example.com/a.xml"))
        assertEquals("http://feeds.example.com/a.xml", FeedFetchSupport.normalizeFeedInput("pcast://feeds.example.com/a.xml"))
        assertEquals("https://feeds.example.com/a.xml", FeedFetchSupport.normalizeFeedInput("\uFEFFhttps://feeds.example.com/a.xml\u200B"))
    }

    @Test
    fun parseHttpUrlRejectsNonHttpAndMalformedInput() {
        assertEquals("http://feeds.example.com/a.xml", FeedFetchSupport.parseHttpUrl("feed://feeds.example.com/a.xml").toString())
        val ftp = runCatching { FeedFetchSupport.parseHttpUrl("ftp://example.com/a.xml") }.exceptionOrNull()
        assertTrue(ftp is IOException)
        assertTrue(ftp!!.message!!.contains("http"))
        val bad = runCatching { FeedFetchSupport.parseHttpUrl("not a url") }.exceptionOrNull()
        assertTrue(bad is IOException)
        assertTrue(bad!!.message!!.contains("地址格式不正确"))
    }

    @Test
    fun resolvesRedirectLocations() {
        val base = "http://feeds.libsyn.com/184811"
        assertEquals("https://feeds.libsyn.com/184811", FeedFetchSupport.resolveLocation(base, "https://feeds.libsyn.com/184811"))
        assertEquals("http://feeds.libsyn.com/184811", FeedFetchSupport.resolveLocation(base, "//feeds.libsyn.com/184811"))
        assertEquals("https://feeds.libsyn.com/184811", FeedFetchSupport.resolveLocation("https://feeds.libsyn.com/184811", "//feeds.libsyn.com/184811"))
        assertEquals("http://feeds.libsyn.com/other.xml", FeedFetchSupport.resolveLocation(base, "/other.xml"))
        assertEquals("http://feeds.libsyn.com/dir/other.xml", FeedFetchSupport.resolveLocation("http://feeds.libsyn.com/dir/feed.xml", "other.xml"))
        assertEquals("https://cdn.example.com/x", FeedFetchSupport.resolveLocation("https://a.example.com/x", "https://cdn.example.com/x"))
        assertNull(FeedFetchSupport.resolveLocation(base, "javascript:alert(1)"))
        assertNull(FeedFetchSupport.resolveLocation(base, ""))
    }

    @Test
    fun detectsCharsetFromBomHeaderAndXmlDeclaration() {
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "<?xml version=\"1.0\"?>".toByteArray()
        assertEquals("UTF-8", FeedFetchSupport.detectCharset("text/xml", utf8Bom).name())
        val utf16le = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x3C, 0x00)
        assertEquals("UTF-16LE", FeedFetchSupport.detectCharset("text/xml", utf16le).name())
        val utf16be = byteArrayOf(0xFE.toByte(), 0xFF.toByte(), 0x00, 0x3C)
        assertEquals("UTF-16BE", FeedFetchSupport.detectCharset("text/xml", utf16be).name())

        val gbkDecl = "<?xml version=\"1.0\" encoding=\"GBK\"?>".toByteArray(Charsets.ISO_8859_1)
        assertEquals("GBK", FeedFetchSupport.detectCharset("application/xml", gbkDecl).name())
        assertEquals("GBK", FeedFetchSupport.detectCharset("application/xml; charset=gb2312", gbkDecl).name())
        assertEquals("GBK", FeedFetchSupport.detectCharset(null, "<?xml version='1.0' encoding='gb2312'?>".toByteArray(Charsets.ISO_8859_1)).name())

        val headerWins = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>".toByteArray(Charsets.ISO_8859_1)
        assertEquals("UTF-8", FeedFetchSupport.detectCharset("application/rss+xml; charset=utf-8", headerWins).name())
        assertEquals("UTF-8", FeedFetchSupport.detectCharset(null, "<rss version=\"2.0\">".toByteArray()).name())
    }

    @Test
    fun distinguishesHtmlPagesFromFeeds() {
        assertTrue(FeedFetchSupport.looksLikeHtml("text/html; charset=utf-8", "<!DOCTYPE html><html><head>"))
        assertTrue(FeedFetchSupport.looksLikeHtml("text/html", "  <html lang=\"zh\">"))
        assertTrue(FeedFetchSupport.looksLikeHtml("text/html", "please enable javascript"))
        assertFalse(FeedFetchSupport.looksLikeHtml("text/html", "<?xml version=\"1.0\"?><rss version=\"2.0\">"))
        assertFalse(FeedFetchSupport.looksLikeHtml("application/xml", "<rss version=\"2.0\"><channel>"))
        assertFalse(FeedFetchSupport.looksLikeHtml("application/atom+xml", "<feed xmlns=\"http://www.w3.org/2005/Atom\">"))
        assertFalse(FeedFetchSupport.looksLikeHtml("application/xml", "<rdf:RDF></rdf:RDF>"))
    }

    @Test
    fun extractsFeedLinksFromHtml() {
        val html = """
            <html><head>
              <title>我的播客</title>
              <link rel="stylesheet" href="/style.css">
              <link href="https://feeds.example.com/main.xml" type="application/rss+xml" rel="alternate" title="RSS">
              <link rel='alternate' type='application/atom+xml' href='/atom.xml'>
              <link rel="alternate" type="text/html" href="/index.html">
            </head><body><a href="/feed.xml">RSS</a></body></html>
        """.trimIndent()
        val links = FeedFetchSupport.extractFeedLinks(html, "https://example.com/blog/")
        assertEquals(
            listOf("https://feeds.example.com/main.xml", "https://example.com/atom.xml"),
            links
        )
    }

    @Test
    fun fallsBackToAnchorLinksWhenNoAlternateLinkTag() {
        val html = """
            <html><body>
              <a href="/about.html">关于</a>
              <a href="/rss.xml">订阅</a>
              <a href="https://example.com/feed">Feed</a>
            </body></html>
        """.trimIndent()
        val links = FeedFetchSupport.extractFeedLinks(html, "https://example.com/")
        assertEquals(listOf("https://example.com/rss.xml", "https://example.com/feed"), links)
        assertTrue(FeedFetchSupport.extractFeedLinks("<html><body>nothing</body></html>", "https://example.com/").isEmpty())
    }

    @Test
    fun detectsXiaoyuzhouHostedFeeds() {
        assertTrue(FeedFetchSupport.isXiaoyuzhouFeed("https://feed.xyzfm.space/wmnkvmrpwuww"))
        assertTrue(FeedFetchSupport.isXiaoyuzhouFeed("http://feed.xyzfm.space/abc123"))
        assertTrue(FeedFetchSupport.isXiaoyuzhouFeed("feed://rss.xyzfm.space/abc"))
        assertFalse(FeedFetchSupport.isXiaoyuzhouFeed("https://feeds.example.com/a.xml"))
        assertFalse(FeedFetchSupport.isXiaoyuzhouFeed("https://notxyzfm.space.example.com/a"))
        assertFalse(FeedFetchSupport.isXiaoyuzhouFeed(""))
    }

    @Test
    fun extractsApplePodcastIdFromPageLinks() {
        assertEquals("1573189055", FeedFetchSupport.applePodcastIdFromLink("https://podcasts.apple.com/cn/podcast/声动早咖啡/id1573189055"))
        assertEquals("1455784513", FeedFetchSupport.applePodcastIdFromLink("https://podcasts.apple.com/cn/podcast/id1455784513?l=en"))
        assertEquals("1455784513", FeedFetchSupport.applePodcastIdFromLink("https://itunes.apple.com/podcast/id1455784513"))
        assertNull(FeedFetchSupport.applePodcastIdFromLink("https://feeds.example.com/id12345.xml"))
        assertNull(FeedFetchSupport.applePodcastIdFromLink("https://podcasts.apple.com/cn/browse"))
    }
}
