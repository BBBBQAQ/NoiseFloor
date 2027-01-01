package com.bbbbqaq.noisefloor.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.PodcastShow
import com.bbbbqaq.noisefloor.data.download.DownloadState
import com.bbbbqaq.noisefloor.data.download.downloadPercent
import com.bbbbqaq.noisefloor.data.download.formatBytes
import com.bbbbqaq.noisefloor.data.formatTime
import com.bbbbqaq.noisefloor.ui.components.softClick
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette

/**
 * 单集下载动作胶囊：按当前状态显示「下载 / 排队中 / 45% / 已下载 / 重试」。
 * 点按语义：未下载 → 开始下载；下载/排队中 → 取消；失败 → 重试；已下载不可点。
 */
@Composable
internal fun DownloadAction(
    state: DownloadState?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    verbose: Boolean = false
) {
    val palette = LocalPocketPalette.current
    val pct = (state as? DownloadState.Downloading)?.let {
        downloadPercent(it.downloadedBytes, it.totalBytes)
    }
    val label = when (state) {
        null -> if (verbose) "下载本集" else "下载"
        DownloadState.Queued -> if (verbose) "排队中 · 取消" else "排队中"
        is DownloadState.Downloading -> when {
            verbose && pct != null -> "下载中 $pct% · 取消"
            verbose -> "下载中 · 取消"
            pct != null -> "$pct%"
            else -> "下载中"
        }
        is DownloadState.Completed -> if (verbose) "已下载到本地" else "已下载"
        is DownloadState.Failed -> if (verbose) "重试下载" else "重试"
    }
    val fg: Color = when (state) {
        is DownloadState.Completed -> palette.inkMuted
        is DownloadState.Failed -> palette.coral
        else -> palette.accentInk
    }
    val bg: Color = when (state) {
        is DownloadState.Completed -> palette.badgeBg
        is DownloadState.Failed -> palette.coral.copy(alpha = if (palette.isDark) 0.18f else 0.12f)
        else -> palette.accentInk.copy(alpha = 0.10f)
    }
    val action: (() -> Unit)? = when (state) {
        null -> onDownload
        DownloadState.Queued, is DownloadState.Downloading -> onCancel
        is DownloadState.Failed -> onRetry
        is DownloadState.Completed -> null
    }
    Box(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(99.dp))
            .background(bg)
            .then(
                if (action != null) {
                    Modifier.softClick(cornerRadius = 99.dp, onClick = action)
                } else Modifier
            )
            .clearAndSetSemantics {
                contentDescription = label
                if (action != null) {
                    role = Role.Button
                    onClick(label = label) {
                        action()
                        true
                    }
                }
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** 下载页条目：已下载 / 下载中 / 排队 / 失败的统一行；点按播放已下载（失败重试），右侧为取消/删除/重试 */
@Composable
internal fun DownloadListRow(
    show: PodcastShow,
    episode: PodcastEpisode,
    state: DownloadState,
    isActive: Boolean,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit
) {
    val palette = LocalPocketPalette.current
    val pct = (state as? DownloadState.Downloading)?.let {
        downloadPercent(it.downloadedBytes, it.totalBytes)
    }
    val meta = when (state) {
        DownloadState.Queued -> "${show.showName} · 排队中"
        is DownloadState.Downloading -> buildString {
            append(show.showName).append(" · 下载中")
            if (pct != null) append(" ").append(pct).append("%")
            append(" · ").append(formatBytes(state.downloadedBytes))
            if (state.totalBytes > 0L) append(" / ").append(formatBytes(state.totalBytes))
        }
        is DownloadState.Completed ->
            "${show.showName} · ${formatTime(episode.durationSec)} · ${formatBytes(state.sizeBytes)}"
        is DownloadState.Failed -> "${show.showName} · ${state.message}"
    }
    val actionLabel = when (state) {
        is DownloadState.Completed -> "删除"
        is DownloadState.Failed -> "重试"
        else -> "取消"
    }
    val actionColor = if (state is DownloadState.Failed) palette.coral else palette.inkMuted
    val rowAction: (() -> Unit)? = when (state) {
        is DownloadState.Completed -> onPlay
        is DownloadState.Failed -> onRetry
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (rowAction != null) {
                    Modifier.softClick(cornerRadius = 10.dp, onClick = rowAction)
                } else Modifier
            )
            .padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = episode.title,
                color = when {
                    isActive -> palette.accentInk
                    state is DownloadState.Failed -> palette.inkSecondary
                    else -> palette.inkPrimary
                },
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = meta,
                color = palette.inkMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(8.dp))
                .softClick(cornerRadius = 8.dp) {
                    when (state) {
                        is DownloadState.Completed -> onDelete()
                        is DownloadState.Failed -> onRetry()
                        else -> onCancel()
                    }
                }
                .clearAndSetSemantics {
                    contentDescription = "$actionLabel ${episode.title}"
                    role = Role.Button
                    onClick(label = actionLabel) {
                        when (state) {
                            is DownloadState.Completed -> onDelete()
                            is DownloadState.Failed -> onRetry()
                            else -> onCancel()
                        }
                        true
                    }
                }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = actionLabel,
                color = actionColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
