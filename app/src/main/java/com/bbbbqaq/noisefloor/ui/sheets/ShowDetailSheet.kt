package com.bbbbqaq.noisefloor.ui.sheets

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import com.bbbbqaq.noisefloor.data.download.DownloadState
import com.bbbbqaq.noisefloor.data.formatTime
import com.bbbbqaq.noisefloor.ui.components.ArtworkImage
import com.bbbbqaq.noisefloor.ui.components.softClick
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import kotlinx.coroutines.flow.StateFlow
import java.net.URI

/**
 * 播客详情：大弹窗（左菜单的子面板统一使用弹窗），把节目信息（封面、主播、分类、集数）、简介与完整单集列表放在同一处。
 * 打开弹窗时由调用方静默同步订阅源（补全封面、简介与新单集）；点任一单集先淡出弹窗再切到调频播放。
 */
@Composable
fun ShowDetailSheet(
    show: PodcastShow,
    activeEpisodeId: String?,
    downloadStatesFlow: StateFlow<Map<String, DownloadState>>,
    onDownloadEpisode: (PodcastEpisode) -> Unit,
    onCancelDownload: (PodcastEpisode) -> Unit,
    onRetryDownload: (PodcastEpisode) -> Unit,
    onPlayEpisode: (PodcastEpisode) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val downloadStates by downloadStatesFlow.collectAsState()
    val sourceHost = show.feedUrl?.let { url ->
        // Apple 播客目录来源的订阅存的是 lookup 地址，展示成更易懂的来源名
        com.bbbbqaq.noisefloor.data.rss.ApplePodcastCatalog.collectionIdFromLookupUrl(url)?.let { "Apple Podcasts" }
            ?: runCatching { URI(url).host }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: url
    }.orEmpty()

    PocketDialog(onDismissRequest = onDismiss) { animateClose ->
        // 弹窗卡片按内容自适应高度，最多占屏高 86%；单集多时由内部列表滚动
        val maxCardHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp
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
                SheetHeader("播客详情") { animateClose {} }
                Spacer(modifier = Modifier.height(16.dp))

            val metaLine = buildString {
                append(show.category)
                if (sourceHost.isNotBlank()) append(" · ").append(sourceHost)
                append(" · ${show.episodes.size} 集")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArtworkImage(
                    url = show.artworkUrl,
                    modifier = Modifier.size(68.dp),
                    cornerRadius = 13.dp,
                    contentDescription = show.showName,
                    fallback = {
                        PodcastMark(modifier = Modifier.fillMaxSize())
                    }
                )
                Spacer(modifier = Modifier.width(13.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = show.showName,
                        color = palette.inkPrimary,
                        fontSize = 17.sp,
                        lineHeight = 23.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = show.host,
                        color = palette.inkSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = metaLine,
                        color = palette.inkMuted,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HairlineDivider()

            LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                item(key = "show_summary") {
                    SectionLabel("节目简介")
                    // 长简介默认折叠 4 行，溢出时给「展开全文 / 收起」；切换节目时重置折叠状态
                    val summaryText = show.summary.ifBlank { "暂无简介" }
                    val collapsedLines = 4
                    var summaryExpanded by remember(show.id) { mutableStateOf(false) }
                    var summaryOverflows by remember(show.id) { mutableStateOf(false) }
                    Text(
                        text = summaryText,
                        color = if (show.summary.isBlank()) palette.inkMuted else palette.inkSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        maxLines = if (summaryExpanded) Int.MAX_VALUE else collapsedLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.animateContentSize(
                            animationSpec = tween(PocketMotion.Slow, easing = PocketMotion.EmphasizedDecel)
                        ),
                        onTextLayout = { layout ->
                            if (!summaryExpanded) summaryOverflows = layout.hasVisualOverflow
                        }
                    )
                    if (summaryOverflows || summaryExpanded) {
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = if (summaryExpanded) "收起" else "展开全文",
                            color = palette.accentInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .clickable { summaryExpanded = !summaryExpanded }
                                .padding(horizontal = 2.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                }
                item(key = "episodes_header") {
                    SectionLabel("单集 · ${show.episodes.size}")
                }
                if (show.episodes.isEmpty()) {
                    item(key = "episodes_empty") {
                        Text(
                            text = "暂无单集",
                            color = palette.inkMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 18.dp)
                        )
                    }
                }
                items(show.episodes, key = { it.id }) { ep ->
                    val isCurrent = ep.id == activeEpisodeId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isCurrent) palette.trackBg else palette.sheetBg)
                            .softClick(cornerRadius = 10.dp) {
                                animateClose {
                                    // 先淡出弹窗，再交给宿主切集并收起资料库全屏菜单
                                    onPlayEpisode(ep)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.5.dp)
                                .clip(CircleShape)
                                .background(if (ep.isUnplayed) palette.coral else palette.scaleDotRead)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ep.title,
                                color = when {
                                    isCurrent -> palette.accentInk
                                    ep.isUnplayed -> palette.inkPrimary
                                    else -> palette.inkSecondary
                                },
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${ep.episodeLabel} · ${ep.publishedLabel} · ${formatTime(ep.durationSec)}",
                                color = palette.inkMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        DownloadAction(
                            state = downloadStates[ep.id],
                            onDownload = { onDownloadEpisode(ep) },
                            onCancel = { onCancelDownload(ep) },
                            onRetry = { onRetryDownload(ep) }
                        )
                    }
                    HairlineDivider()
                }
            }
            }
        }
    }
}

/** 无封面或加载失败时的播客标识：中性底色上的一枚播客声波标（中心点 + 两道弧形声波） */
@Composable
internal fun PodcastMark(modifier: Modifier = Modifier) {
    val palette = LocalPocketPalette.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(palette.accentSoft.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize(0.56f)) {
            val w = size.width
            val h = size.height
            val stroke = (w * 0.085f).coerceAtLeast(1.5.dp.toPx())
            val center = Offset(w * 0.5f, h * 0.68f)
            drawCircle(color = palette.accentInk, radius = w * 0.095f, center = center)
            listOf(0.27f, 0.44f).forEach { ratio ->
                val r = w * ratio
                drawArc(
                    color = palette.accentInk,
                    startAngle = 192f,
                    sweepAngle = 156f,
                    useCenter = false,
                    topLeft = Offset(center.x - r, center.y - r),
                    size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
    }
}
