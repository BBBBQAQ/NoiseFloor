package com.bbbbqaq.noisefloor.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.rss.ApplePodcastDirectory
import com.bbbbqaq.noisefloor.data.rss.DiscoverPodcast
import com.bbbbqaq.noisefloor.data.rss.RssAddResult
import com.bbbbqaq.noisefloor.ui.components.ArtworkImage
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import kotlinx.coroutines.launch

/**
 * 发现页节目简介预览：先看封面、作者、分类、集数与完整简介，确认后再订阅。
 * 榜单接口自带简介；搜索接口没有简介，进入时用 lookup 补全（顺带补全封面、集数与 RSS 地址）。
 * 视觉沿用 RssAddDialog 的弹窗语气：18dp 圆角、细描边、墨色主文本 + 弱化副文本。
 */
@Composable
internal fun DiscoverDetailDialog(
    initial: DiscoverPodcast,
    alreadySubscribed: Boolean,
    onSubscribe: suspend (DiscoverPodcast) -> RssAddResult,
    onSubscribed: (RssAddResult.Success) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val scope = rememberCoroutineScope()
    var podcast by remember(initial.collectionId) { mutableStateOf(initial) }
    var loadingDetail by remember(initial.collectionId) { mutableStateOf(initial.summary.isBlank()) }
    var subscribing by remember { mutableStateOf(false) }
    var justSubscribed by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val isSubscribed = alreadySubscribed || justSubscribed

    LaunchedEffect(initial.collectionId) {
        if (initial.summary.isNotBlank() && initial.artworkUrl.isNotBlank()) return@LaunchedEffect
        val remote = ApplePodcastDirectory.details(initial.collectionId).getOrNull()
        if (remote != null) {
            podcast = initial.copy(
                artist = initial.artist.ifBlank { remote.artist },
                genre = initial.genre.ifBlank { remote.genre },
                summary = initial.summary.ifBlank { remote.summary },
                artworkUrl = initial.artworkUrl.ifBlank { remote.artworkUrl },
                feedUrl = initial.feedUrl ?: remote.feedUrl,
                episodeCount = initial.episodeCount ?: remote.episodeCount
            )
        }
        loadingDetail = false
    }

    PocketDialog(
        onDismissRequest = onDismiss,
        dismissEnabled = !subscribing
    ) { animateClose ->
        Column(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.sheetBg)
                .border(
                    0.65.dp,
                    palette.bezelOuterStroke.copy(alpha = if (palette.isDark) 0.30f else 0.20f),
                    RoundedCornerShape(18.dp)
                )
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                ArtworkImage(
                    url = podcast.artworkUrl,
                    modifier = Modifier.size(76.dp),
                    cornerRadius = 14.dp,
                    contentDescription = podcast.name,
                    fallback = {
                        DiscoverMonogram(
                            name = podcast.name,
                            genre = podcast.genre,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                )
                Spacer(modifier = Modifier.width(13.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = podcast.name,
                        color = palette.inkPrimary,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = podcast.artist,
                        color = palette.inkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = buildString {
                            append(podcast.genre)
                            podcast.episodeCount?.let { append(" · 共 ").append(it).append(" 集") }
                        },
                        color = palette.inkMuted,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HairlineDivider()
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "节目简介",
                color = palette.inkMuted,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 198.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = when {
                        loadingDetail -> "正在读取节目简介…"
                        podcast.summary.isNotBlank() -> podcast.summary
                        else -> "暂无简介"
                    },
                    color = if (podcast.summary.isNotBlank() || loadingDetail) palette.inkSecondary else palette.inkMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp
                )
            }

            AnimatedVisibility(
                visible = error != null,
                enter = fadeIn(tween(160, easing = PocketMotion.Standard)) +
                    expandVertically(tween(200, easing = PocketMotion.EmphasizedDecel)),
                exit = fadeOut(tween(100, easing = PocketMotion.Standard)) +
                    shrinkVertically(tween(160, easing = PocketMotion.Standard))
            ) {
                Column {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = error.orEmpty(),
                        color = palette.coral,
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(palette.badgeBg)
                        .clickable(enabled = !subscribing) { animateClose {} }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "关闭",
                        color = palette.inkSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            when {
                                isSubscribed -> palette.badgeBg
                                subscribing -> palette.accentSoft.copy(alpha = 0.55f)
                                else -> palette.accentSoft
                            }
                        )
                        .clickable(enabled = !isSubscribed && !subscribing) {
                            error = null
                            subscribing = true
                            scope.launch {
                                when (val result = onSubscribe(podcast)) {
                                    is RssAddResult.Success -> {
                                        subscribing = false
                                        justSubscribed = true
                                        animateClose { onSubscribed(result) }
                                    }
                                    is RssAddResult.Failure -> {
                                        subscribing = false
                                        error = "订阅失败：${result.message}"
                                    }
                                }
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = when {
                            isSubscribed -> "已订阅"
                            subscribing -> "解析中…"
                            else -> "订阅"
                        },
                        color = when {
                            isSubscribed -> palette.inkSecondary
                            subscribing -> Color(0xFFFDFAF7).copy(alpha = 0.78f)
                            else -> Color(0xFFFDFAF7)
                        },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
