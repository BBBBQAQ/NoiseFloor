package com.bbbbqaq.noisefloor.ui.sheets

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.BookmarkItem
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import com.bbbbqaq.noisefloor.data.download.DownloadState
import com.bbbbqaq.noisefloor.data.formatTime
import com.bbbbqaq.noisefloor.data.rss.RssSubscriptionMapper
import com.bbbbqaq.noisefloor.ui.components.ArtworkImage
import com.bbbbqaq.noisefloor.ui.components.softClick
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import com.bbbbqaq.noisefloor.ui.theme.horizontalPanelTransform
import kotlinx.coroutines.flow.StateFlow

/**
 * 节目详情：左菜单子面板统一使用弹窗，与播客详情（ShowDetailSheet）同一套卡片语气——
 * 22dp 圆角、细描边、磨砂底色，高度按内容自适应、最高占屏 86%，超出由内部列表滚动。
 * 点章节/书签/往期先淡出弹窗，再交给宿主执行跳转或切集。
 */
@Composable
fun ShowNotesSheet(
    show: PodcastShow,
    episode: PodcastEpisode,
    episodeBookmarks: List<BookmarkItem>,
    downloadStatesFlow: StateFlow<Map<String, DownloadState>>,
    onDownloadEpisode: () -> Unit,
    onCancelDownload: () -> Unit,
    onRetryDownload: () -> Unit,
    onJumpToSec: (Int) -> Unit,
    onSelectEpisode: (PodcastEpisode) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val downloadStates by downloadStatesFlow.collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    val tabs = listOf("章节", "简介文稿", "往期 (${show.episodes.size})")
    val maxCardHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp

    PocketDialog(onDismissRequest = onDismiss) { animateClose ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxCardHeight)
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.sheetBg)
                    .border(
                        width = 0.7.dp,
                        color = palette.bezelOuterStroke.copy(alpha = if (palette.isDark) 0.32f else 0.22f),
                        shape = RoundedCornerShape(22.dp)
                    )
                    .padding(horizontal = 22.dp)
                    .padding(top = 14.dp, bottom = 18.dp)
            ) {
                SheetHeader("节目详情") { animateClose {} }
                Spacer(modifier = Modifier.height(16.dp))

                // 单集封面（无单集专属封面时用节目封面），与标题信息并排，保持头部紧凑
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ArtworkImage(
                        url = episode.artworkUrl ?: show.artworkUrl,
                        modifier = Modifier.size(68.dp),
                        cornerRadius = 13.dp,
                        contentDescription = episode.title,
                        fallback = { PodcastMark(modifier = Modifier.fillMaxSize()) }
                    )
                    Spacer(modifier = Modifier.width(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${show.showName} · ${episode.episodeLabel} · ${episode.publishedLabel}",
                            color = palette.inkMuted,
                            fontSize = 11.5.sp,
                            letterSpacing = 0.3.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = episode.title,
                            color = palette.inkPrimary,
                            fontSize = 17.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.2.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    DownloadAction(
                        state = downloadStates[episode.id],
                        onDownload = onDownloadEpisode,
                        onCancel = onCancelDownload,
                        onRetry = onRetryDownload
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))

                SegmentedChoices(
                    options = tabs.indices.toList(),
                    selected = tab,
                    selectedBg = palette.coral,
                    selectedText = Color(0xFFFDFAF7),
                    label = { tabs[it] },
                    onSelect = { tab = it }
                )

                Spacer(modifier = Modifier.height(12.dp))

                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        horizontalPanelTransform(dir)
                    },
                    label = "showNotesTabPanel",
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) { selectedTab ->
                    Column(modifier = Modifier.fillMaxSize()) {
                        when (selectedTab) {
                            0 -> {
                                // 旧订阅数据入库时章节为空：展示前按简介时间轴即时提取一份兜底
                                val chapterList = remember(episode.id, episode.chapters) {
                                    episode.chapters.ifEmpty {
                                        RssSubscriptionMapper.extractChapters(episode.showNotes)
                                    }
                                }
                                LazyColumn(modifier = Modifier.weight(1f)) {
                                    if (chapterList.isEmpty()) {
                                        item {
                                            Text(
                                                text = "这期节目没有提供章节信息",
                                                color = palette.inkMuted,
                                                fontSize = 13.sp,
                                                modifier = Modifier.padding(vertical = 18.dp, horizontal = 4.dp)
                                            )
                                        }
                                    }
                                    items(chapterList, key = { it.startSec }) { chapter ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .softClick(cornerRadius = 10.dp) {
                                                    onJumpToSec(chapter.startSec)
                                                    animateClose {}
                                                }
                                                .padding(vertical = 13.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = formatTime(chapter.startSec),
                                                color = palette.accentInk,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.widthIn(min = 52.dp)
                                            )
                                            Text(
                                                text = chapter.title,
                                                color = palette.inkPrimary,
                                                fontSize = 14.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        HairlineDivider()
                                    }

                                    if (episodeBookmarks.isNotEmpty()) {
                                        item {
                                            Spacer(modifier = Modifier.height(14.dp))
                                            SectionLabel("本期书签 (${episodeBookmarks.size})")
                                        }
                                        items(episodeBookmarks, key = { it.id }) { bm ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .softClick(cornerRadius = 10.dp) {
                                                        onJumpToSec(bm.positionSec)
                                                        animateClose {}
                                                    }
                                                    .padding(vertical = 12.dp, horizontal = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = formatTime(bm.positionSec),
                                                    color = palette.accentInk,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    modifier = Modifier.widthIn(min = 52.dp)
                                                )
                                                Text(
                                                    text = bm.note,
                                                    color = palette.inkSecondary,
                                                    fontSize = 13.sp
                                                )
                                            }
                                            HairlineDivider()
                                        }
                                    }
                                }
                            }

                            1 -> {
                                LazyColumn(modifier = Modifier.weight(1f)) {
                                    item {
                                        Text(
                                            text = episode.summary,
                                            color = palette.inkPrimary,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            lineHeight = 22.sp
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        Text(
                                            text = episode.showNotes,
                                            color = palette.inkSecondary,
                                            fontSize = 13.5.sp,
                                            lineHeight = 22.sp
                                        )
                                        Spacer(modifier = Modifier.height(18.dp))
                                        Text(
                                            text = "主播：${show.host}  ·  分类：${show.category}",
                                            color = palette.inkMuted,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }

                            else -> {
                                LazyColumn(modifier = Modifier.weight(1f)) {
                                    items(show.episodes, key = { it.id }) { ep ->
                                        val isCurrent = ep.id == episode.id
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (isCurrent) palette.trackBg else palette.sheetBg)
                                                .softClick(cornerRadius = 10.dp) { animateClose { onSelectEpisode(ep) } }
                                                .padding(horizontal = 10.dp, vertical = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${ep.episodeLabel} · ${ep.title}",
                                                    color = if (isCurrent) palette.accentInk else palette.inkPrimary,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = "${ep.publishedLabel} · ${formatTime(ep.durationSec)}",
                                                    color = palette.inkMuted,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                        HairlineDivider()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
