package com.bbbbqaq.noisefloor.ui.sheets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.data.LeftKnobRole
import com.bbbbqaq.noisefloor.data.PlayerSettings
import com.bbbbqaq.noisefloor.data.PresetCatalog
import com.bbbbqaq.noisefloor.data.backup.BackupCodec
import com.bbbbqaq.noisefloor.data.backup.BackupDocument
import com.bbbbqaq.noisefloor.data.backup.ImportMode
import com.bbbbqaq.noisefloor.data.backup.ImportSummary
import com.bbbbqaq.noisefloor.ui.components.MatteGrainSurface
import com.bbbbqaq.noisefloor.ui.components.softClick
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import com.bbbbqaq.noisefloor.ui.theme.PocketMotion
import com.bbbbqaq.noisefloor.ui.theme.PocketPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

@Composable
fun SettingsSheet(
    settings: PlayerSettings,
    onUpdateSettings: (PlayerSettings) -> Unit,
    onDismiss: () -> Unit,
    onBuildBackup: suspend () -> String,
    onApplyBackup: suspend (BackupDocument, ImportMode) -> ImportSummary
) {
    val palette = LocalPocketPalette.current
    // 关闭即通知宿主：全屏侧滑面板的退场动画由宿主的 FullScreenSidePanel 统一播放
    fun closeSheet() {
        onDismiss()
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var backupBusy by remember { mutableStateOf(false) }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<BackupDocument?>(null) }
    var importing by remember { mutableStateOf(false) }

    // 导出：系统「保存到」选择位置，写出一份 JSON 备份（无需存储权限）
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                backupBusy = true
                val result = runCatching {
                    val json = onBuildBackup()
                    withContext(Dispatchers.IO) {
                        val stream = context.contentResolver.openOutputStream(uri)
                            ?: error("无法写入所选位置")
                        stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    }
                }
                backupBusy = false
                backupStatus = result.fold(
                    onSuccess = { "已导出" },
                    onFailure = { "导出失败：${it.message ?: "无法写入文件"}" }
                )
            }
        }
    }

    // 恢复第一步：选文件并解析，成功后弹窗让用户选择合并或替换
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                backupBusy = true
                val result = runCatching {
                    val bytes = withContext(Dispatchers.IO) {
                        val stream = context.contentResolver.openInputStream(uri)
                            ?: error("无法读取所选文件")
                        stream.use { readLimited(it, BackupCodec.MAX_FILE_BYTES) }
                    }
                    BackupCodec.decode(String(bytes, Charsets.UTF_8))
                }
                backupBusy = false
                result.fold(
                    onSuccess = { doc ->
                        backupStatus = null
                        pendingImport = doc
                    },
                    onFailure = { backupStatus = "无法读取备份：${it.message ?: "文件格式有误"}" }
                )
            }
        }
    }

    MatteGrainSurface {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 18.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(10.dp))
                SheetHeader("设置", ::closeSheet)
                Spacer(modifier = Modifier.height(18.dp))

                // 1. 外观 — 独立成组置于最前，主题切换是视觉层面的第一入口
                SectionLabel("外观")
                SettingsCard {
                    SettingToggleRow(
                        title = "深色主题",
                        subtitle = "暗光下使用深色外观",
                        checked = settings.darkThemeEnabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(darkThemeEnabled = it)) }
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))
                // 2. 操作方式 — the two segmented controls share one card and one selected colour
                //    (coral, the same "active" tone the switches use), so the sheet reads with a
                //    single accent language instead of coral here and ink there.
                SectionLabel("操作方式")
                SettingsCard {
                    SettingChoiceBlock("睡眠定时") {
                        SegmentedChoices(
                            options = PresetCatalog.sleepOptions,
                            selected = settings.sleepTimerMinutes,
                            selectedBg = palette.accentSoft,
                            selectedText = Color(0xFFFDFAF7),
                            label = { mins -> if (mins == null) "关" else "${mins}m" },
                            onSelect = { mins ->
                                onUpdateSettings(
                                    settings.copy(
                                        sleepTimerMinutes = mins,
                                        sleepTimerEndsAt = mins?.let { System.currentTimeMillis() + it * 60_000L }
                                    )
                                )
                            }
                        )
                    }
                    HairlineDivider()
                    SettingChoiceBlock("左侧小旋钮") {
                        SegmentedChoices(
                            options = LeftKnobRole.entries,
                            selected = settings.leftKnobRole,
                            selectedBg = palette.accentSoft,
                            selectedText = Color(0xFFFDFAF7),
                            label = { role -> role.displayTitle },
                            onSelect = { role -> onUpdateSettings(settings.copy(leftKnobRole = role)) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))
                // 3. 播客播放
                SectionLabel("播客播放")
                SettingsCard {
                    SettingToggleRow(
                        title = "跳过静音",
                        subtitle = "自动跳过人声停顿",
                        checked = settings.skipSilenceEnabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(skipSilenceEnabled = it)) }
                    )
                    HairlineDivider()
                    SettingToggleRow(
                        title = "人声增强",
                        subtitle = "提亮语音频段",
                        checked = settings.voiceBoostEnabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(voiceBoostEnabled = it)) }
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))
                // 4. 触感与声效
                SectionLabel("触感与声效")
                SettingsCard {
                    SettingToggleRow(
                        title = "震动反馈",
                        subtitle = "旋钮与按键的触感震动",
                        checked = settings.hapticsEnabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(hapticsEnabled = it)) }
                    )
                    HairlineDivider()
                    SettingToggleRow(
                        title = "按键音效",
                        subtitle = "按键与调频声效",
                        checked = settings.clickSoundEnabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(clickSoundEnabled = it)) }
                    )
                    HairlineDivider()
                    SettingToggleRow(
                        title = "调频底噪",
                        subtitle = "空白频段的白噪声",
                        checked = settings.fmStaticEnabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(fmStaticEnabled = it)) }
                    )
                    HairlineDivider()
                    SettingToggleRow(
                        title = "空频漫游",
                        subtitle = "空白频段偶遇切片",
                        checked = settings.emptyBandRoamingEnabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(emptyBandRoamingEnabled = it)) }
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))
                // 5. 数据 — 手动备份：导出为 JSON 文件；恢复时由用户选择合并或替换
                SectionLabel("数据")
                SettingsCard {
                    SettingActionRow(
                        title = "导出备份",
                        subtitle = "存成 JSON 文件",
                        enabled = !backupBusy,
                        onClick = { exportLauncher.launch(BackupCodec.suggestedFileName()) }
                    )
                    HairlineDivider()
                    SettingActionRow(
                        title = "从备份恢复",
                        subtitle = "可选合并或替换",
                        enabled = !backupBusy,
                        onClick = {
                            importLauncher.launch(
                                arrayOf("application/json", "text/plain", "application/octet-stream")
                            )
                        }
                    )
                }
                backupStatus?.let { text ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = text,
                        color = palette.inkMuted,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))
                SheetFooter()
            }
        }
    }

    pendingImport?.let { doc ->
        BackupImportDialog(
            document = doc,
            importing = importing,
            onCancel = { pendingImport = null },
            onApply = { mode, closeAfter ->
                scope.launch {
                    importing = true
                    val result = runCatching { onApplyBackup(doc, mode) }
                    importing = false
                    backupStatus = result.fold(
                        onSuccess = { importSummaryText(it) },
                        onFailure = { "恢复失败：${it.message ?: "写入数据时出错"}" }
                    )
                    closeAfter()
                }
            }
        )
    }
}

/** 读取上限保护：备份文件正常只有几十到几百 KB，超过上限直接判为选错文件，避免整份读进内存 */
private fun readLimited(stream: InputStream, limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val read = stream.read(buffer)
        if (read < 0) break
        if (out.size() + read > limit) throw IllegalStateException("文件太大，不像是备份文件")
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/** 设置页里的可点动作行：左侧标题 + 说明，右侧指示箭头，按下时整行柔和泛墨 */
@Composable
private fun SettingActionRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalPocketPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .softClick(enabled = enabled, cornerRadius = 10.dp, onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(
                text = title,
                color = if (enabled) palette.inkPrimary else palette.inkMuted,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.2.sp
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                color = palette.inkMuted,
                fontSize = 11.5.sp,
                lineHeight = 15.5.sp,
                letterSpacing = 0.15.sp
            )
        }
        Text(
            text = "›",
            color = if (enabled) palette.inkMuted else palette.inkMuted.copy(alpha = 0.4f),
            fontSize = 18.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Grouped settings card: a flat tinted plate with a hairline outline — no elevation, no
 * gradient. Sections become scannable blocks instead of one continuous run of rows.
 */
@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPocketPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceElev)
            .border(
                width = 0.65.dp,
                color = palette.bezelOuterStroke.copy(alpha = if (palette.isDark) 0.30f else 0.20f),
                shape = RoundedCornerShape(14.dp)
            )
            .padding(horizontal = 14.dp),
        content = content
    )
}

/** Title + control block used for the segmented choices inside a card. */
@Composable
private fun SettingChoiceBlock(title: String, content: @Composable () -> Unit) {
    val palette = LocalPocketPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
    ) {
        Text(
            text = title,
            color = palette.inkPrimary,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp
        )
        Spacer(modifier = Modifier.height(9.dp))
        content()
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalPocketPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
            Text(
                text = title,
                color = palette.inkPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.2.sp
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                color = palette.inkMuted,
                fontSize = 11.5.sp,
                lineHeight = 15.5.sp,
                letterSpacing = 0.15.sp
            )
        }
        TactileToggle(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

/**
 * Flat capsule switch: coral fill when on, a quiet recessed groove with a hairline
 * when off, and a clean circular thumb that glides across. Utility control — no gloss.
 */
@Composable
private fun TactileToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalPocketPalette.current
    val trackW = 45.dp
    val trackH = 26.dp
    val thumb = 20.dp
    val pad = 3.dp
    val travel = trackW - thumb - pad * 2
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) travel else 0.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "toggleThumb"
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) palette.accentSoft else palette.bgBottom,
        animationSpec = tween(PocketMotion.Medium, easing = PocketMotion.Standard),
        label = "toggleTrack"
    )

    Box(
        modifier = Modifier
            .size(width = trackW, height = trackH)
            .clip(RoundedCornerShape(percent = 50))
            .background(trackColor)
            .then(
                if (checked) {
                    Modifier
                } else {
                    Modifier.border(
                        width = 0.8.dp,
                        color = palette.bezelOuterStroke.copy(alpha = if (palette.isDark) 0.42f else 0.30f),
                        shape = RoundedCornerShape(percent = 50)
                    )
                }
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onCheckedChange(!checked) },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .padding(start = pad)
                .offset(x = thumbOffset)
                .size(thumb)
                .shadow(
                    elevation = 1.dp,
                    shape = CircleShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = 0.28f),
                    spotColor = Color.Black.copy(alpha = 0.24f)
                )
                .clip(CircleShape)
                .background(if (palette.isDark) Color(0xFFE4E1DA) else Color(0xFFFDFCF9))
        )
    }
}

@Composable
private fun SheetFooter() {
    val palette = LocalPocketPalette.current
    Text(
        text = "底噪FM · NOISE FLOOR · v0.3.0",
        color = palette.inkMuted.copy(alpha = 0.78f),
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 1.4.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}
