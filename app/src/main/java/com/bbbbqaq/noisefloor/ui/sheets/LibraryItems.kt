package com.bbbbqaq.noisefloor.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.PodcastShow
import com.bbbbqaq.noisefloor.data.formatFreq
import com.bbbbqaq.noisefloor.data.formatTime
import com.bbbbqaq.noisefloor.data.radio.RadioStation
import com.bbbbqaq.noisefloor.ui.components.ArtworkImage
import com.bbbbqaq.noisefloor.ui.components.softCombinedClick
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import kotlinx.coroutines.launch

// 从 LibrarySheet.kt 拆出的列表条目与确认弹窗：
// 在听 / 更新 / 电台订阅三行为同一套无框分割线列表（长按弹出上下文菜单），
// 订阅页为封面宫格（长按菜单内退订）；所有条目统一用柔和按压底色（softCombinedClick）。

/**
 * 在听条目：点按续播；长按弹出「查看单集 / 查看播客 / 移除列表」菜单（行内不再常驻移除按钮，避免误触）。
 * 行不设圆角底色框，只靠行间细分割线区分；正在播放的一集以强调色标题标识。
 */
@Composable
internal fun ListeningListRow(
    entry: ListeningEntry,
    isActive: Boolean,
    onPlay: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenShow: () -> Unit,
    onRemove: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    val unplayed = entry.episode.isUnplayed
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .softCombinedClick(
                    cornerRadius = 10.dp,
                    onLongClickLabel = "更多操作",
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    }
                ) { onPlay() }
                .padding(horizontal = 10.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.episode.title,
                    color = when {
                        isActive -> palette.accentInk
                        unplayed -> palette.inkPrimary
                        else -> palette.inkSecondary
                    },
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${entry.show.showName} · 已听 ${formatTime(entry.positionSec)} / ${formatTime(entry.episode.durationSec)}",
                    color = palette.inkMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        PocketActionMenu(
            expanded = menuOpen,
            items = listOf(
                PocketActionItem("查看单集") { onOpenNotes() },
                PocketActionItem("查看播客") { onOpenShow() },
                PocketActionItem("移除列表", danger = true) { onRemove() }
            ),
            onDismissRequest = { menuOpen = false }
        )
    }
}

/** 更新条目：点按播放最新一集；长按弹出「查看单集 / 查看播客」菜单；无框列表行，与在听页一致 */
@Composable
internal fun UpdateListRow(
    entry: UpdateEntry,
    isActive: Boolean,
    onPlay: () -> Unit,
    onOpenNotes: () -> Unit,
    onOpenShow: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    val unplayed = entry.episode.isUnplayed
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .softCombinedClick(
                    cornerRadius = 10.dp,
                    onLongClickLabel = "更多操作",
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    }
                ) { onPlay() }
                .padding(horizontal = 10.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.5.dp)
                    .clip(CircleShape)
                    .background(if (unplayed) palette.accentSoft else palette.scaleDotRead)
            )
            Spacer(modifier = Modifier.size(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.episode.title,
                    color = when {
                        isActive -> palette.accentInk
                        unplayed -> palette.inkPrimary
                        else -> palette.inkSecondary
                    },
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${entry.show.showName} · ${entry.episode.publishedLabel}",
                    color = palette.inkMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.size(8.dp))
            Text(
                text = formatTime(entry.episode.durationSec),
                color = palette.inkMuted,
                fontSize = 12.sp
            )
        }
        PocketActionMenu(
            expanded = menuOpen,
            items = listOf(
                PocketActionItem("查看单集") { onOpenNotes() },
                PocketActionItem("查看播客") { onOpenShow() }
            ),
            onDismissRequest = { menuOpen = false }
        )
    }
}

/**
 * 订阅页宫格单元：方形封面 + 节目名；整格点按看播客详情，长按弹出菜单，菜单首项（左上角）为「退订」。
 * 在听节目封面上加一圈强调色细边，有新单集的封面右上角亮一枚小圆点。
 * 圆角裁剪只落在封面本身（由 ArtworkImage 负责），文字区不裁切，底部文案完整可读。
 */
@Composable
internal fun SubscriptionGridCell(
    show: PodcastShow,
    isActive: Boolean,
    onClick: () -> Unit,
    onUnsubscribe: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .softCombinedClick(
                    cornerRadius = 16.dp,
                    onLongClickLabel = "更多操作",
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    }
                ) { onClick() }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            ) {
                ArtworkImage(
                    url = show.artworkUrl,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 16.dp,
                    contentDescription = null,
                    fallback = { PodcastMark(modifier = Modifier.fillMaxSize()) }
                )
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.5.dp, palette.accentSoft, RoundedCornerShape(16.dp))
                    )
                }
                if (show.hasNewUpdate) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(palette.sheetBg)
                            .padding(1.5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(palette.accentSoft)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = show.showName,
                color = palette.inkPrimary,
                fontSize = 12.5.sp,
                lineHeight = 17.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        PocketActionMenu(
            expanded = menuOpen,
            items = listOf(
                PocketActionItem("退订", danger = true) { onUnsubscribe() }
            ),
            onDismissRequest = { menuOpen = false }
        )
    }
}

/** 电台订阅条目：与在听 / 更新列表同一套无框分割线样式；点按看电台详情，长按菜单首项（左上角）为「退订」 */
@Composable
internal fun RadioSubscriptionRow(
    station: RadioStation,
    isActive: Boolean,
    onClick: () -> Unit,
    onUnsubscribe: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .softCombinedClick(
                    cornerRadius = 10.dp,
                    onLongClickLabel = "更多操作",
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuOpen = true
                    }
                ) { onClick() }
                .padding(horizontal = 10.dp, vertical = 12.dp)
        ) {
            Text(
                text = station.name,
                color = if (isActive) palette.accentInk else palette.inkPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "FM ${formatFreq(station.frequency)} · ${station.localRegion().ifBlank { "无线广播" }} · LIVE",
                color = palette.inkMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        PocketActionMenu(
            expanded = menuOpen,
            items = listOf(
                PocketActionItem("退订", danger = true) { onUnsubscribe() }
            ),
            onDismissRequest = { menuOpen = false }
        )
    }
}

/** 播客退订确认弹窗：确认前明确告知会一并清理表盘位置、书签与进度 */
@Composable
internal fun UnsubscribeShowDialog(
    show: PodcastShow,
    onConfirm: suspend () -> Boolean,
    onDismiss: () -> Unit
) = UnsubscribeConfirmDialog(
    title = "退订「${show.showName}」？",
    body = "退订后将从订阅与更新列表移除，从表盘收回，并清除书签与收听进度。",
    onConfirm = onConfirm,
    onDismiss = onDismiss
)

/** 电台退订确认弹窗：确认前明确告知会清除该电台占用的频点 */
@Composable
internal fun UnsubscribeRadioDialog(
    station: RadioStation,
    onConfirm: suspend () -> Boolean,
    onDismiss: () -> Unit
) = UnsubscribeConfirmDialog(
    title = "退订「${station.name}」？",
    body = "退订后将从电台库移除该电台，并清除它占用的频点（FM ${formatFreq(station.frequency)}）。",
    onConfirm = onConfirm,
    onDismiss = onDismiss
)

/** 退订确认弹窗：与全站 PocketDialog 同一套契约，确认前说明清除范围，退订中禁用取消与背景关闭 */
@Composable
private fun UnsubscribeConfirmDialog(
    title: String,
    body: String,
    onConfirm: suspend () -> Boolean,
    onDismiss: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    PocketDialog(
        onDismissRequest = { if (!working) onDismiss() },
        dismissEnabled = !working
    ) { animateClose ->
        Column(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(18.dp))
                .background(palette.sheetBg)
                .border(
                    0.65.dp,
                    palette.bezelOuterStroke.copy(alpha = if (palette.isDark) 0.30f else 0.20f),
                    RoundedCornerShape(18.dp)
                )
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Text(
                text = title,
                color = palette.inkPrimary,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = body,
                color = palette.inkSecondary,
                fontSize = 12.5.sp,
                lineHeight = 19.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LibraryPill(
                    label = "取消",
                    highlighted = false,
                    enabled = !working,
                    onClick = { animateClose { onDismiss() } }
                )
                Spacer(modifier = Modifier.size(8.dp))
                LibraryPill(
                    label = if (working) "退订中…" else "确认退订",
                    highlighted = false,
                    danger = true,
                    filled = true,
                    enabled = !working,
                    onClick = {
                        scope.launch {
                            working = true
                            val ok = onConfirm()
                            working = false
                            if (ok) animateClose { onDismiss() }
                        }
                    }
                )
            }
        }
    }
}
