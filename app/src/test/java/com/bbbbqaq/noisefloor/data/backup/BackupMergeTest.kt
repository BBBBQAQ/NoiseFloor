package com.bbbbqaq.noisefloor.data.backup

import com.bbbbqaq.noisefloor.data.radio.RadioStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 备份恢复的归并（合并）与清洗（替换）规则 */
class BackupMergeTest {

    private fun ep(
        id: String,
        audioUrl: String? = "https://cdn.example.com/$id.mp3",
        title: String = "单集 $id",
        publishedAt: Long? = 1_000L,
        isUnplayed: Boolean = true,
        durationSec: Int = 600,
        firstSeenAt: Long = 100L
    ) = BackupEpisode(
        id = id,
        episodeLabel = "",
        title = title,
        durationSec = durationSec,
        publishedLabel = "",
        audioUrl = audioUrl,
        publishedAt = publishedAt,
        firstSeenAt = firstSeenAt,
        isUnplayed = isUnplayed
    )

    private fun show(
        id: String,
        feedUrl: String? = "https://example.com/$id.xml",
        episodes: List<BackupEpisode> = listOf(ep("${id}_1")),
        sortOrder: Int = 1000,
        addedAt: Long = 500L,
        showName: String = "节目 $id"
    ) = BackupShow(
        id = id,
        showName = showName,
        host = "主播",
        category = "播客",
        categoryTag = "story",
        feedUrl = feedUrl,
        sortOrder = sortOrder,
        addedAt = addedAt,
        episodes = episodes
    )

    private fun bookmark(
        id: String,
        episodeId: String,
        showId: String,
        positionSec: Int = 30
    ) = BackupBookmark(
        id = id,
        showId = showId,
        episodeId = episodeId,
        showName = "书签节目",
        episodeTitle = "书签单集",
        positionSec = positionSec,
        note = "备注"
    )

    @Test
    fun `merge keeps local shows and adds remote-only show`() {
        val local = BackupSnapshot(shows = listOf(show("local")))
        val remote = BackupSnapshot(shows = listOf(show("remote")))

        val merged = BackupMerge.merge(local, remote)

        assertEquals(listOf("local", "remote"), merged.shows.map { it.id })
        assertEquals(2, merged.shows.size)
    }

    @Test
    fun `merge matches the same feed written differently and remaps episode references`() {
        val localEpisode = ep("ep_local", audioUrl = "https://cdn.example.com/a.mp3", isUnplayed = false)
        val localShow = show(
            id = "show_local",
            feedUrl = "http://www.Example.com/feed.xml/",
            episodes = listOf(localEpisode)
        )
        val remoteEpisode = ep("ep_remote", audioUrl = "https://cdn.example.com/a.mp3", isUnplayed = true)
        val remoteShow = show(
            id = "show_remote",
            feedUrl = "https://example.com/feed.xml",
            episodes = listOf(remoteEpisode)
        )
        val remote = BackupSnapshot(
            shows = listOf(remoteShow),
            progress = listOf(BackupProgress("ep_remote", 420, updatedAt = 900L)),
            bookmarks = listOf(bookmark("bm_1", episodeId = "ep_remote", showId = "show_remote", positionSec = 120)),
            bindings = listOf(BackupBinding("show_remote", 94.6f, updatedAt = 700L))
        )

        val merged = BackupMerge.merge(BackupSnapshot(shows = listOf(localShow)), remote)

        // 同一订阅源只保留本机那一档，本机 id 不变
        assertEquals(1, merged.shows.size)
        val mergedShow = merged.shows.single()
        assertEquals("show_local", mergedShow.id)
        assertEquals(1, mergedShow.episodes.size)
        val mergedEp = mergedShow.episodes.single()
        assertEquals("ep_local", mergedEp.id)
        // 已听状态取并集：本机已听，备份里未听 → 仍为已听
        assertFalse(mergedEp.isUnplayed)

        // 进度、书签、频点全部改写到本机 id 上
        val mergedProgress = merged.progress.single()
        assertEquals("ep_local", mergedProgress.episodeId)
        assertEquals(420, mergedProgress.positionSec)
        val mergedBookmark = merged.bookmarks.single()
        assertEquals("ep_local", mergedBookmark.episodeId)
        assertEquals("show_local", mergedBookmark.showId)
        assertEquals(120, mergedBookmark.positionSec)
        assertEquals("show_local", merged.bindings.single().showId)
    }

    @Test
    fun `merge progress keeps the newer updatedAt in both directions`() {
        val local = BackupSnapshot(
            shows = listOf(show("s", episodes = listOf(ep("e1"), ep("e2")))),
            progress = listOf(
                BackupProgress("e1", 100, updatedAt = 200L),
                BackupProgress("e2", 50, updatedAt = 100L)
            )
        )
        val remote = BackupSnapshot(
            shows = listOf(show("s", episodes = listOf(ep("e1"), ep("e2")))),
            progress = listOf(
                BackupProgress("e1", 10, updatedAt = 100L),
                BackupProgress("e2", 300, updatedAt = 300L)
            )
        )

        val merged = BackupMerge.merge(local, remote)
        val byEpisode = merged.progress.associateBy { it.episodeId }

        assertEquals(100, byEpisode.getValue("e1").positionSec)
        assertEquals(300, byEpisode.getValue("e2").positionSec)
    }

    @Test
    fun `merge progress tie keeps the local record`() {
        val local = BackupSnapshot(
            shows = listOf(show("s", episodes = listOf(ep("e1")))),
            progress = listOf(BackupProgress("e1", 100, updatedAt = 200L))
        )
        val remote = BackupSnapshot(
            shows = listOf(show("s", episodes = listOf(ep("e1")))),
            progress = listOf(BackupProgress("e1", 999, updatedAt = 200L))
        )

        val merged = BackupMerge.merge(local, remote)
        assertEquals(100, merged.progress.single().positionSec)
    }

    @Test
    fun `merge adds remote-only episodes ordered by published time`() {
        val local = BackupSnapshot(
            shows = listOf(show("s", episodes = listOf(ep("old", publishedAt = 100L))))
        )
        val remote = BackupSnapshot(
            shows = listOf(
                show(
                    "s",
                    episodes = listOf(
                        ep("newest", publishedAt = 500L),
                        ep("middle", publishedAt = 300L),
                        ep("old", publishedAt = 100L)
                    )
                )
            )
        )

        val merged = BackupMerge.merge(local, remote)
        val episodes = merged.shows.single().episodes

        assertEquals(listOf("newest", "middle", "old"), episodes.map { it.id })
        // sortOrder 重新按列表顺序编号
        assertEquals(listOf(0, 1, 2), episodes.map { it.sortOrder })
    }

    @Test
    fun `merge ep without publishedAt is placed after dated ones`() {
        val local = BackupSnapshot(shows = listOf(show("s", episodes = listOf(ep("dated", publishedAt = 100L)))))
        val remote = BackupSnapshot(shows = listOf(show("s", episodes = listOf(ep("undated", publishedAt = null)))))

        val merged = BackupMerge.merge(local, remote)
        assertEquals(listOf("dated", "undated"), merged.shows.single().episodes.map { it.id })
    }

    @Test
    fun `merge bookmarks dedupes by id and by episode position and drops orphans`() {
        val local = BackupSnapshot(
            shows = listOf(show("s", episodes = listOf(ep("e1")))),
            bookmarks = listOf(bookmark("bm_local", "e1", "s", positionSec = 60))
        )
        val remote = BackupSnapshot(
            shows = listOf(show("s", episodes = listOf(ep("e1")))),
            bookmarks = listOf(
                // 同 id：跳过
                bookmark("bm_local", "e1", "s", positionSec = 999),
                // 同单集同位置：跳过
                bookmark("bm_same_pos", "e1", "s", positionSec = 60),
                // 新位置：收下
                bookmark("bm_new", "e1", "s", positionSec = 120),
                // 孤立单集：丢弃
                bookmark("bm_orphan", "missing_ep", "s", positionSec = 10)
            )
        )

        val merged = BackupMerge.merge(local, remote)
        assertEquals(listOf("bm_local", "bm_new"), merged.bookmarks.map { it.id })
        assertEquals(60, merged.bookmarks.first().positionSec)
    }

    @Test
    fun `merge radio stations unions by id and stream url and reassigns conflicting frequency`() {
        val localStation = RadioStation(id = "r1", name = "本机台", streamUrl = "https://radio.example.com/a", frequency = 97.4f)
        val local = BackupSnapshot(
            shows = listOf(show("s")),
            radioStations = listOf(localStation)
        )
        val remote = BackupSnapshot(
            radioStations = listOf(
                // 同 id 同源：跳过
                RadioStation(id = "r1", name = "改名台", streamUrl = "https://radio.example.com/a", frequency = 97.4f),
                // 不同 id 同流地址（仅大小写 / 空白差异）：跳过
                RadioStation(id = "r_dup", name = "重复台", streamUrl = "  HTTPS://RADIO.EXAMPLE.COM/A ", frequency = 90.0f),
                // 频点与本机台冲突：重新分配
                RadioStation(id = "r2", name = "冲突台", streamUrl = "https://radio.example.com/b", frequency = 97.4f),
                // 频点非法：重新分配
                RadioStation(id = "r3", name = "非法频点台", streamUrl = "https://radio.example.com/c", frequency = 0f)
            )
        )

        val merged = BackupMerge.merge(local, remote)
        assertEquals(listOf("r1", "r2", "r3"), merged.radioStations.map { it.id })
        assertEquals(97.4f, merged.radioStations.first().frequency)
        val freqs = merged.radioStations.map { it.frequency }
        // 所有频点均在合法范围内，且任意两台间距大于锁频半径（不重叠）
        assertTrue(freqs.all { it in 88.0f..108.0f })
        for (i in freqs.indices) for (j in i + 1 until freqs.size) {
            assertTrue("频点冲突：$freqs", kotlin.math.abs(freqs[i] - freqs[j]) > 0.15f)
        }
        assertNotEquals(97.4f, merged.radioStations[1].frequency)
    }

    @Test
    fun `merge bindings takes newer updatedAt and drops invalid or orphan ones`() {
        val local = BackupSnapshot(
            shows = listOf(show("s1"), show("s2")),
            bindings = listOf(
                BackupBinding("s1", 90.0f, updatedAt = 500L),
                BackupBinding("s2", 95.0f, updatedAt = 500L)
            )
        )
        val remote = BackupSnapshot(
            shows = listOf(show("s1"), show("s2")),
            bindings = listOf(
                BackupBinding("s1", 91.0f, updatedAt = 400L), // 较旧 → 保留本机 90.0
                BackupBinding("s2", 96.0f, updatedAt = 600L), // 较新 → 用备份 96.0
                BackupBinding("s3", 100.0f, updatedAt = 700L), // 节目不存在 → 丢弃
                BackupBinding("s1", 200.0f, updatedAt = 900L) // 频点非法 → 丢弃
            )
        )

        val merged = BackupMerge.merge(local, remote)
        val byShow = merged.bindings.associate { it.showId to it.frequency }

        assertEquals(90.0f, byShow["s1"])
        assertEquals(96.0f, byShow["s2"])
        assertNull(byShow["s3"])
    }

    @Test
    fun `replace drops orphan records and collapses duplicates`() {
        val snapshot = BackupSnapshot(
            shows = listOf(
                show("a", feedUrl = "https://example.com/feed.xml", episodes = listOf(ep("e1"), ep("e1", title = "重复单集"))),
                show("b", feedUrl = "http://www.example.com/feed.xml/", episodes = listOf(ep("e2"))),
                show("c", episodes = listOf(ep("e3")))
            ),
            bindings = listOf(
                BackupBinding("a", 94.6f, 1L),
                BackupBinding("ghost", 100.0f, 2L),
                BackupBinding("c", 10.0f, 3L)
            ),
            progress = listOf(
                BackupProgress("e1", 30, 1L),
                BackupProgress("e1", 60, 5L),
                BackupProgress("ghost", 10, 1L)
            ),
            bookmarks = listOf(
                bookmark("bm1", "e1", "a", 30),
                bookmark("bm2", "e1", "a", 30),
                bookmark("bm3", "ghost", "a", 30)
            )
        )

        val clean = BackupMerge.replace(snapshot)

        assertEquals(listOf("a", "c"), clean.shows.map { it.id })
        assertEquals(listOf("e1"), clean.shows.first().episodes.map { it.id })
        // 同 id 的重复单集保留先出现的一条
        assertEquals("单集 e1", clean.shows.first().episodes.single().title)
        // 同一 feed 只保留先出现的 a
        assertEquals("https://example.com/feed.xml", clean.shows.first().feedUrl)
        assertEquals(listOf("a"), clean.bindings.map { it.showId })
        // 同一单集两条进度保留 updatedAt 最新的
        val progress = clean.progress.single()
        assertEquals(60, progress.positionSec)
        assertEquals(listOf("bm1"), clean.bookmarks.map { it.id })
    }

    @Test
    fun `replace with empty snapshot yields clean empty state`() {
        val clean = BackupMerge.replace(BackupSnapshot())
        assertTrue(clean.shows.isEmpty())
        assertTrue(clean.bindings.isEmpty())
        assertTrue(clean.progress.isEmpty())
        assertTrue(clean.bookmarks.isEmpty())
        assertTrue(clean.radioStations.isEmpty())
    }

    @Test
    fun `sanitize reassigns duplicate radio frequencies`() {
        val clean = BackupMerge.replace(
            BackupSnapshot(
                radioStations = listOf(
                    RadioStation(id = "r1", name = "甲", streamUrl = "https://a/1", frequency = 98.0f),
                    RadioStation(id = "r2", name = "乙", streamUrl = "https://a/2", frequency = 98.0f)
                )
            )
        )
        assertEquals(2, clean.radioStations.size)
        assertNotEquals(clean.radioStations[0].frequency, clean.radioStations[1].frequency)
    }

    @Test
    fun `summarize reports additions and totals for merge`() {
        val before = BackupSnapshot(
            shows = listOf(show("s1", episodes = listOf(ep("e1")))),
            progress = listOf(BackupProgress("e1", 10, updatedAt = 100L)),
            bookmarks = listOf(bookmark("bm1", "e1", "s1", 10))
        )
        val incoming = BackupSnapshot(
            shows = listOf(
                show("s1", episodes = listOf(ep("e1"), ep("e2"))),
                show("s2", episodes = listOf(ep("e3")))
            ),
            progress = listOf(
                BackupProgress("e1", 20, updatedAt = 200L),
                BackupProgress("e3", 5, updatedAt = 100L)
            ),
            bookmarks = listOf(
                bookmark("bm1", "e1", "s1", 10),
                bookmark("bm2", "e3", "s2", 5)
            ),
            radioStations = listOf(RadioStation(id = "r1", name = "台", streamUrl = "https://a/1", frequency = 98.0f))
        )

        val after = BackupMerge.merge(before, incoming)
        val summary = BackupMerge.summarize(before, after, ImportMode.MERGE, settingsApplied = false)

        assertEquals(ImportMode.MERGE, summary.mode)
        assertEquals(1, summary.addedShows)
        assertEquals(1, summary.keptShows)
        assertEquals(2, summary.addedEpisodes) // e2 + e3
        assertEquals(2, summary.progressChanged) // e1 位置更新 + e3 新增
        assertEquals(1, summary.addedBookmarks)
        assertEquals(1, summary.addedRadioStations)
        assertEquals(2, summary.totalShows)
        assertEquals(3, summary.totalEpisodes)
        assertEquals(2, summary.totalProgress)
        assertEquals(2, summary.totalBookmarks)
        assertFalse(summary.settingsApplied)
    }

    @Test
    fun `summarize for replace reports applied state`() {
        val before = BackupSnapshot(shows = listOf(show("s1")))
        val incoming = BackupSnapshot(shows = listOf(show("s2")))
        val after = BackupMerge.replace(incoming)
        val summary = BackupMerge.summarize(before, after, ImportMode.REPLACE, settingsApplied = true)
        assertEquals(0, summary.keptShows)
        assertEquals(1, summary.totalShows)
        assertTrue(summary.settingsApplied)
    }
}
