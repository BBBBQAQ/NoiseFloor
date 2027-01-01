package com.bbbbqaq.noisefloor.ui.sheets

// 从 LibrarySheet.kt 拆出的电台详情弹窗（与播客发现页详情弹窗同一套语气）。

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.AppMode
import com.bbbbqaq.noisefloor.data.BookmarkItem
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import com.bbbbqaq.noisefloor.data.formatChannel
import com.bbbbqaq.noisefloor.data.formatFreq
import com.bbbbqaq.noisefloor.data.formatTime
import com.bbbbqaq.noisefloor.data.rss.ApplePodcastDirectory
import com.bbbbqaq.noisefloor.data.rss.DiscoverPodcast
import com.bbbbqaq.noisefloor.data.rss.RssAddResult
import com.bbbbqaq.noisefloor.data.radio.RadioBrowserClient
import com.bbbbqaq.noisefloor.data.radio.RadioStation
import com.bbbbqaq.noisefloor.ui.components.ArtworkImage
import com.bbbbqaq.noisefloor.ui.components.MatteGrainSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import java.text.SimpleDateFormat
import java.util.Locale
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import com.bbbbqaq.noisefloor.ui.theme.horizontalPanelTransform
import com.bbbbqaq.noisefloor.ui.theme.inlineSwapTransform

/** 电台详情弹窗：与播客发现页详情弹窗同一套布局与语气；已订阅时可作为「播放」入口（与播客详情页一致） */
@Composable
fun RadioDetailDialog(
    initial: RadioStation,
    alreadySubscribed: Boolean,
    onSubscribe: (suspend (RadioStation) -> String?)? = null,
    onSubscribed: () -> Unit = {},
    onPlay: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val scope = rememberCoroutineScope()
    var subscribing by remember { mutableStateOf(false) }
    var justSubscribed by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val isSubscribed = alreadySubscribed || justSubscribed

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
                    url = initial.favicon,
                    modifier = Modifier.size(76.dp),
                    cornerRadius = 14.dp,
                    contentDescription = initial.name,
                    fallback = {
                        DiscoverMonogram(
                            name = initial.name,
                            genre = initial.tags,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                )
                Spacer(modifier = Modifier.width(13.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = initial.name,
                        color = palette.inkPrimary,
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = initial.localRegion().ifBlank { "在线广播" },
                        color = palette.inkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = listOf(initial.tags, if (initial.bitrate > 0) "${initial.bitrate} kbps" else "")
                            .filter { it.isNotBlank() }
                            .joinToString(" · ").ifBlank { "实时直播流" },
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
                text = "电台信息",
                color = palette.inkMuted,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = buildString {
                    if (isSubscribed && onPlay != null) {
                        append("已在订阅列表，点击播放立即收听。")
                    } else {
                        append("订阅后自动分配表盘频点并开始播放。")
                    }
                    if (initial.tags.isNotBlank()) append("标签：${initial.tags}。")
                    if (initial.bitrate > 0) append("码率：${initial.bitrate} kbps。")
                },
                color = palette.inkSecondary,
                fontSize = 12.5.sp,
                lineHeight = 19.sp
            )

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
                                isSubscribed && onPlay != null -> palette.accentSoft
                                isSubscribed -> palette.badgeBg
                                subscribing -> palette.accentSoft.copy(alpha = 0.55f)
                                else -> palette.accentSoft
                            }
                        )
                        .clickable(enabled = if (isSubscribed) onPlay != null else !subscribing) {
                            if (isSubscribed) {
                                // 播放：弹窗先退场，再开始播放/关闭面板，避免两个面板同时硬切
                                animateClose { onPlay?.invoke() }
                                return@clickable
                            }
                            val subscribeAction = onSubscribe ?: return@clickable
                            error = null
                            subscribing = true
                            scope.launch {
                                val err = subscribeAction(initial)
                                subscribing = false
                                when {
                                    err == null -> {
                                        justSubscribed = true
                                        animateClose { onSubscribed() }
                                    }
                                    err.startsWith("已订阅") -> {
                                        justSubscribed = true
                                        animateClose { onSubscribed() }
                                    }
                                    else -> error = "订阅失败：$err"
                                }
                            }
                        }
                        .padding(horizontal = 18.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = when {
                            isSubscribed && onPlay != null -> "播放"
                            isSubscribed -> "已订阅"
                            subscribing -> "订阅中…"
                            else -> "订阅"
                        },
                        color = when {
                            isSubscribed && onPlay != null -> Color(0xFFFDFAF7)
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

