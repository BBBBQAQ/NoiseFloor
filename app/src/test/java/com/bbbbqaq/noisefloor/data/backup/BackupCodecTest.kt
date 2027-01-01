package com.bbbbqaq.noisefloor.data.backup

import com.bbbbqaq.noisefloor.data.EpisodeChapter
import com.bbbbqaq.noisefloor.data.LeftKnobRole
import com.bbbbqaq.noisefloor.data.radio.RadioStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 备份文件 JSON 编解码：往返一致、字段容错、版本与格式校验 */
class BackupCodecTest {

    private fun sampleDocument() = BackupDocument(
        appVersion = "0.3.0",
        createdAt = 1_767_000_000_000L,
        snapshot = BackupSnapshot(
            shows = listOf(
                BackupShow(
                    id = "show_a",
                    showName = "夜航\"电台\" \\ 特别节目",
                    host = "主播甲",
                    category = "播客",
                    categoryTag = "night",
                    isQueued = true,
                    queueAddedAt = 123L,
                    hasNewUpdate = true,
                    feedUrl = "https://example.com/feed.xml",
                    artworkUrl = null,
                    summary = "第一行\n第二行\t制表符",
                    sortOrder = 990,
                    addedAt = 1_700_000_000_000L,
                    episodes = listOf(
                        BackupEpisode(
                            id = "ep_1",
                            episodeLabel = "第 12 期",
                            title = "长夜漫漫",
                            durationSec = 1820,
                            initialPositionSec = 30,
                            publishedLabel = "2 小时前",
                            summary = "简介",
                            showNotes = "节目笔记 🎧",
                            chapters = listOf(
                                EpisodeChapter("开场", 0),
                                EpisodeChapter("正题", 300)
                            ),
                            isUnplayed = false,
                            audioUrl = "https://example.com/ep1.mp3",
                            artworkUrl = "https://example.com/ep1.jpg",
                            publishedAt = 1_765_000_000_000L,
                            firstSeenAt = 1_765_500_000_000L,
                            sortOrder = 0
                        ),
                        BackupEpisode(
                            id = "ep_2",
                            episodeLabel = "",
                            title = "无日期单集",
                            durationSec = 600,
                            publishedLabel = "",
                            audioUrl = null,
                            publishedAt = null,
                            firstSeenAt = 0L,
                            sortOrder = 1
                        )
                    )
                ),
                BackupShow(
                    id = "show_b",
                    showName = "纯色块节目",
                    host = "",
                    category = "播客",
                    categoryTag = "story",
                    feedUrl = null,
                    episodes = listOf(
                        BackupEpisode(id = "ep_b1", episodeLabel = "", title = "第一集", durationSec = 300)
                    )
                )
            ),
            bindings = listOf(
                BackupBinding("show_a", 94.6f, 111L),
                BackupBinding("show_b", 101.2f, 222L)
            ),
            progress = listOf(
                BackupProgress("ep_1", 754, 1_766_000_000_000L),
                BackupProgress("ep_2", 0, 1_766_000_000_001L)
            ),
            bookmarks = listOf(
                BackupBookmark(
                    id = "bm_1",
                    showId = "show_a",
                    episodeId = "ep_1",
                    stationFrequency = 94.6f,
                    showName = "夜航\"电台\" \\ 特别节目",
                    episodeTitle = "长夜漫漫",
                    positionSec = 300,
                    note = "金句",
                    createdAt = 1_766_100_000_000L
                ),
                BackupBookmark(
                    id = "bm_2",
                    showId = "show_b",
                    episodeId = "ep_b1",
                    stationFrequency = null,
                    showName = "纯色块节目",
                    episodeTitle = "第一集",
                    positionSec = 10,
                    note = "",
                    createdAt = 1_766_100_000_001L
                )
            ),
            radioStations = listOf(
                RadioStation(
                    id = "rb-1",
                    name = "音乐广播",
                    streamUrl = "https://radio.example.com/stream.mp3",
                    frequency = 97.4f,
                    region = "广东 · 深圳",
                    tags = "音乐,流行",
                    codec = "MP3",
                    homepage = "https://radio.example.com",
                    favicon = "https://radio.example.com/fav.ico"
                )
            )
        ),
        settings = BackupSettings(
            hapticsEnabled = false,
            clickSoundEnabled = true,
            fmStaticEnabled = true,
            skipSilenceEnabled = false,
            voiceBoostEnabled = true,
            autoDownloadEnabled = false,
            rememberSpeedPerShow = false,
            emptyBandRoamingEnabled = false,
            darkThemeEnabled = true,
            leftKnobRole = LeftKnobRole.SCRUB,
            speedByShow = mapOf("show_a" to 3, "show_b" to 0)
        )
    )

    @Test
    fun `encode then decode keeps every field`() {
        val original = sampleDocument()
        val decoded = BackupCodec.decode(BackupCodec.encode(original))

        assertEquals(BackupCodec.SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals("0.3.0", decoded.appVersion)
        assertEquals(original.createdAt, decoded.createdAt)
        assertEquals(original.snapshot, decoded.snapshot)
        assertEquals(original.settings, decoded.settings)
    }

    @Test
    fun `encoded text is valid readable JSON with header fields`() {
        val json = BackupCodec.encode(sampleDocument())
        assertTrue(json.startsWith("{\"app\":\"pocket-fm\",\"schema\":1,"))
        assertTrue(json.contains("\"appVersion\":\"0.3.0\""))
        // 中文按 UTF-8 原样输出，不转义成 \uXXXX
        assertTrue(json.contains("夜航\\\"电台\\\""))
        // 控制字符被正确转义
        assertTrue(json.contains("第一行\\n第二行\\t制表符"))
    }

    @Test
    fun `decode ignores unknown fields and fills missing optional ones with defaults`() {
        val json = """
            {
              "app": "pocket-fm",
              "schema": 1,
              "futureField": {"x": [1, 2, 3]},
              "shows": [
                {"id": "s1", "showName": "节目", "episodes": [{"id": "e1", "title": "单集"}], "unknown": true}
              ]
            }
        """.trimIndent()
        val doc = BackupCodec.decode(json)
        assertEquals(1, doc.snapshot.shows.size)
        val show = doc.snapshot.shows.first()
        assertEquals("s1", show.id)
        assertTrue(show.episodes.first().isUnplayed)
        assertEquals(0, show.episodes.first().durationSec)
        assertTrue(doc.snapshot.bindings.isEmpty())
        assertTrue(doc.snapshot.progress.isEmpty())
        assertTrue(doc.snapshot.bookmarks.isEmpty())
        assertTrue(doc.snapshot.radioStations.isEmpty())
        assertNull(doc.settings)
        // 未提供格式版本时取默认值
        assertEquals(BackupCodec.SCHEMA_VERSION, doc.schemaVersion)
    }

    @Test
    fun `decode rejects a foreign json document`() {
        val error = assertFailsWithBackupFormat {
            BackupCodec.decode("""{"app":"other-app","schema":1,"shows":[]}""")
        }
        assertTrue(error.message.orEmpty().contains("不是底噪FM"))
    }

    @Test
    fun `decode rejects a backup from a newer schema`() {
        val error = assertFailsWithBackupFormat {
            BackupCodec.decode("""{"app":"pocket-fm","schema":99,"shows":[]}""")
        }
        assertTrue(error.message.orEmpty().contains("请先升级"))
    }

    @Test
    fun `decode rejects malformed json and missing payload`() {
        assertFailsWithBackupFormat { BackupCodec.decode("") }
        assertFailsWithBackupFormat { BackupCodec.decode("not json") }
        assertFailsWithBackupFormat { BackupCodec.decode("""{"app":"pocket-fm","schema":1}""") }
        assertFailsWithBackupFormat { BackupCodec.decode("""{"app":"pocket-fm","schema":1,"shows":{}}""") }
        assertFailsWithBackupFormat { BackupCodec.decode("""{"app":"pocket-fm","schema":1,"shows":[{"showName":"缺 id"}]}""") }
        assertFailsWithBackupFormat { BackupCodec.decode("""{"app":"pocket-fm","schema":1,"shows":[]} trailing""") }
    }

    @Test
    fun `decode accepts escaped unicode and escapes round trip`() {
        val json = """{"app":"pocket-fm","schema":1,"shows":[{"id":"s","showName":"\u5e7f\u64ad\nA","episodes":[]}]}"""
        val doc = BackupCodec.decode(json)
        assertEquals("广播\nA", doc.snapshot.shows.first().showName)
        val again = BackupCodec.decode(BackupCodec.encode(doc))
        assertEquals("广播\nA", again.snapshot.shows.first().showName)
    }

    @Test
    fun `radio with missing optional fields decodes with defaults`() {
        val json = """{"app":"pocket-fm","schema":1,"radioStations":[{"id":"r1","name":"台","streamUrl":"http://a/b"}]}"""
        val doc = BackupCodec.decode(json)
        val st = doc.snapshot.radioStations.single()
        assertEquals(0f, st.frequency)
        assertEquals("", st.region)
        assertNull(st.favicon)
    }

    @Test
    fun `settings without backup section stay null and sleep timer never encoded`() {
        val doc = sampleDocument().copy(settings = null)
        assertNull(BackupCodec.decode(BackupCodec.encode(doc)).settings)

        val settingsText = BackupCodec.encode(
            doc.copy(settings = BackupSettings.from(com.bbbbqaq.noisefloor.data.PlayerSettings(sleepTimerMinutes = 30, sleepTimerEndsAt = 999L)))
        )
        assertTrue(!settingsText.contains("sleep", ignoreCase = true))
        assertNotNull(BackupCodec.decode(settingsText).settings)
    }

    @Test
    fun `suggested file name carries date stamp and json extension`() {
        val name = BackupCodec.suggestedFileName(1_767_000_000_000L)
        assertTrue(Regex("""pocketfm-backup-\d{8}-\d{4}\.json""").matches(name))
    }

    private fun assertFailsWithBackupFormat(block: () -> Unit): BackupFormatException {
        try {
            block()
        } catch (e: BackupFormatException) {
            return e
        }
        fail("应当抛出 BackupFormatException")
        return BackupFormatException("unreachable")
    }
}
