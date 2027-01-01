package com.bbbbqaq.noisefloor.ui.sheets

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bbbbqaq.noisefloor.R
import com.bbbbqaq.noisefloor.ui.components.softClick
import com.bbbbqaq.noisefloor.ui.theme.LocalPocketPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * 设置页底部「关于」模块：应用图标、名称、slogan、版本号（带检测更新）与项目地址。
 * 检测更新读取 GitHub 最新 Release 的 tag，与当前安装版本做数值比较；有新版本时给出前往下载入口。
 */
@Composable
internal fun AboutSection() {
    val palette = LocalPocketPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val versionName = remember(context) { appVersionName(context) }
    var update by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }

    fun checkForUpdate() {
        if (update is UpdateState.Checking) return
        update = UpdateState.Checking
        scope.launch {
            update = withContext(Dispatchers.IO) { checkLatestRelease(versionName) }
        }
    }

    SectionLabel("关于")
    SettingsCard {
        // 应用图标 + 名称 + slogan
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppBadgeIcon(size = 52.dp)
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    color = palette.inkPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "沙沙作响，隐入人心",
                    color = palette.inkSecondary,
                    fontSize = 12.5.sp,
                    letterSpacing = 0.5.sp
                )
            }
        }
        HairlineDivider()
        // 版本号 + 检查更新
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    text = "版本号",
                    color = palette.inkPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.2.sp
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = update.message(),
                    color = if (update is UpdateState.Available) palette.accentInk else palette.inkMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 15.5.sp,
                    letterSpacing = 0.15.sp
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = versionName,
                    color = palette.inkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.width(10.dp))
                val available = update as? UpdateState.Available
                val pillLabel = when (update) {
                    UpdateState.Checking -> "检查中…"
                    is UpdateState.Available -> "前往下载"
                    else -> "检查更新"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            if (available != null) palette.coral
                            else palette.coral.copy(alpha = if (palette.isDark) 0.22f else 0.12f)
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (available != null) openUrl(context, available.url) else checkForUpdate()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = pillLabel,
                        color = if (available != null) androidx.compose.ui.graphics.Color(0xFFFDFAF7) else palette.accentInk,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        HairlineDivider()
        // 项目地址
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .softClick(cornerRadius = 10.dp) { openUrl(context, PROJECT_URL) }
                .padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "项目地址",
                color = palette.inkPrimary,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.2.sp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = PROJECT_LABEL,
                color = palette.inkSecondary,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "›",
                color = palette.inkMuted,
                fontSize = 18.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/** 自适应图标合成预览：石墨底图 + 收音机前景，按系统图标比例裁成圆角方块 */
@Composable
private fun AppBadgeIcon(size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.225f))
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
    }
}

private const val PROJECT_URL = "https://github.com/BBBBQAQ/NoiseFloor"
private const val PROJECT_LABEL = "github.com/BBBBQAQ/NoiseFloor"
private const val LATEST_RELEASE_API = "https://api.github.com/repos/BBBBQAQ/NoiseFloor/releases/latest"

private sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val version: String, val url: String) : UpdateState
    data class Failed(val reason: String) : UpdateState

    fun message(): String = when (this) {
        Idle -> "点按右侧检查新版本"
        Checking -> "正在检查…"
        UpToDate -> "已是最新版本"
        is Available -> "发现新版本 v$version，点按前往下载"
        is Failed -> "检查失败：$reason"
    }
}

private fun appVersionName(context: Context): String = runCatching {
    val pm = context.packageManager
    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, 0)
    }
    info.versionName?.takeIf { it.isNotBlank() } ?: "1.0.0"
}.getOrDefault("1.0.0")

private fun checkLatestRelease(currentVersion: String): UpdateState = runCatching {
    val conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 8_000
        readTimeout = 8_000
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "NoiseFloor-Android")
    }
    try {
        val code = conn.responseCode
        if (code !in 200..299) error("服务返回 $code")
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val json = JSONObject(body)
        val tag = json.optString("tag_name").trim().trimStart('v', 'V')
        val url = json.optString("html_url").ifBlank { "$PROJECT_URL/releases/latest" }
        if (tag.isBlank()) error("未找到版本信息")
        if (compareVersions(tag, currentVersion) > 0) UpdateState.Available(tag, url) else UpdateState.UpToDate
    } finally {
        conn.disconnect()
    }
}.getOrElse { e ->
    val reason = when (e) {
        is UnknownHostException, is SocketTimeoutException, is ConnectException -> "网络不可用"
        else -> e.message ?: "未知错误"
    }
    UpdateState.Failed(reason)
}

/** 按数值逐段比较版本号（1.10.0 > 1.9.0）；缺少的段按 0 计 */
private fun compareVersions(a: String, b: String): Int {
    val pa = a.split('.').map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    val pb = b.split('.').map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val x = pa.getOrElse(i) { 0 }
        val y = pb.getOrElse(i) { 0 }
        if (x != y) return x.compareTo(y)
    }
    return 0
}

private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
