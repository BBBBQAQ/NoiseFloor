package com.bbbbqaq.noisefloor.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.backup.BackupDocument
import com.bbbbqaq.noisefloor.data.backup.ImportMode
import com.bbbbqaq.noisefloor.data.backup.ImportSummary
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 导入完成后的反馈文案（设置页状态行与首页轻提示共用）：只讲结果，不堆细节 */
internal fun importSummaryText(summary: ImportSummary): String = when (summary.mode) {
    ImportMode.MERGE -> {
        val hasNews = summary.addedShows > 0 || summary.addedEpisodes > 0 ||
            summary.progressChanged > 0 || summary.addedBookmarks > 0 || summary.addedRadioStations > 0
        if (hasNews) {
            "已合并：新增 ${summary.addedShows} 档 · ${summary.addedEpisodes} 集，进度更新 ${summary.progressChanged} 条"
        } else {
            "已合并：没有新内容"
        }
    }
    ImportMode.REPLACE ->
        "已替换：${summary.totalShows} 档 · ${summary.totalEpisodes} 集" +
            if (summary.settingsApplied) "，设置已恢复" else ""
}

/** 备份时间展示：未知或缺失时给出占位 */
internal fun formatBackupTime(millis: Long): String =
    if (millis <= 0L) "时间未知" else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(millis))

/**
 * 恢复确认弹窗：先展示备份内容摘要，由用户选择「合并」或「替换」；
 * 选择替换时在同一弹窗内切到二次确认，明确说明会清空本机数据后才真正执行。
 */
@Composable
internal fun BackupImportDialog(
    document: BackupDocument,
    importing: Boolean,
    onCancel: () -> Unit,
    onApply: (ImportMode, closeAfter: () -> Unit) -> Unit
) {
    val palette = LocalPocketPalette.current
    var confirmingReplace by remember(document) { mutableStateOf(false) }
    val snapshot = document.snapshot
    val episodeCount = snapshot.shows.sumOf { it.episodes.size }

    PocketDialog(
        onDismissRequest = { if (!importing) onCancel() },
        dismissEnabled = !importing
    ) { animateClose ->
        val closeNow: () -> Unit = { animateClose { onCancel() } }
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
                text = if (confirmingReplace) "替换本机数据？" else "从备份恢复",
                color = palette.inkPrimary,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (confirmingReplace) {
                Text(
                    text = "替换会清空本机现有数据，无法撤销。",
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
                        label = "返回",
                        highlighted = false,
                        enabled = !importing,
                        onClick = { confirmingReplace = false }
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    LibraryPill(
                        label = if (importing) "恢复中…" else "确认替换",
                        highlighted = false,
                        danger = true,
                        filled = true,
                        enabled = !importing,
                        onClick = { onApply(ImportMode.REPLACE, closeNow) }
                    )
                }
            } else {
                Text(
                    text = "${formatBackupTime(document.createdAt)} · ${snapshot.shows.size} 档 · ${episodeCount} 集 · ${snapshot.progress.size} 条进度 · ${snapshot.bookmarks.size} 个书签 · ${snapshot.radioStations.size} 个电台",
                    color = palette.inkMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                ModeOptionText(
                    title = "合并",
                    body = "保留本机数据，补入备份新增内容；本机设置不变。"
                )
                Spacer(modifier = Modifier.height(8.dp))
                ModeOptionText(
                    title = "替换",
                    body = "清空本机数据，完全恢复为备份（含设置）。"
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
                        enabled = !importing,
                        onClick = closeNow
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    LibraryPill(
                        label = "替换",
                        highlighted = false,
                        danger = true,
                        enabled = !importing,
                        onClick = { confirmingReplace = true }
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    LibraryPill(
                        label = if (importing) "恢复中…" else "合并",
                        highlighted = false,
                        filled = true,
                        enabled = !importing,
                        onClick = { onApply(ImportMode.MERGE, closeNow) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeOptionText(title: String, body: String) {
    val palette = LocalPocketPalette.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = palette.inkPrimary,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Medium
        )
        Text(
            text = body,
            color = palette.inkMuted,
            fontSize = 11.5.sp,
            lineHeight = 16.5.sp
        )
    }
}
