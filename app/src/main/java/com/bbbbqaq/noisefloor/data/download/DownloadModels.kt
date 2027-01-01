package com.bbbbqaq.noisefloor.data.download

import java.util.Locale

/**
 * 单集离线下载的持久化记录：只在下载完整落盘后写入数据库。
 * 文件保存在应用私有目录 files/downloads 下，随应用卸载一并清除。
 */
data class DownloadRecord(
    val episodeId: String,
    val showId: String,
    val audioUrl: String,
    val fileName: String,
    val sizeBytes: Long,
    val downloadedAt: Long
)

/** 下载的运行时状态（界面用）：已完成项来自数据库，其余只在进程存活期间存在 */
sealed interface DownloadState {
    data object Queued : DownloadState
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : DownloadState
    data class Completed(
        val sizeBytes: Long,
        val downloadedAt: Long
    ) : DownloadState
    data class Failed(val message: String) : DownloadState
}

/** 只有真实网络音频直链才能下载；内置合成音源（pocketfm-demo://）无需下载 */
fun isDownloadableUrl(url: String?): Boolean {
    val trimmed = url?.trim().orEmpty()
    return trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)
}

private val KNOWN_AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "m4b", "aac", "ogg", "oga", "opus", "wav", "flac", "mp4"
)

/** 从音频地址推断落盘扩展名（去掉 query / fragment，仅认常见音频扩展名，否则按 mp3 处理） */
fun audioFileExtension(url: String): String {
    val withoutQuery = url.trim().substringBefore('#').substringBefore('?')
    val lastSegment = withoutQuery.substringAfterLast('/')
    val dot = lastSegment.lastIndexOf('.')
    if (dot <= 0 || dot == lastSegment.lastIndex) return "mp3"
    val ext = lastSegment.substring(dot + 1).lowercase(Locale.US)
    return if (ext in KNOWN_AUDIO_EXTENSIONS) ext else "mp3"
}

/** 下载文件名：以单集 id 为稳定键（清理非法字符），加音频扩展名 */
fun downloadFileName(episodeId: String, url: String): String {
    val safe = episodeId.trim()
        .replace(Regex("[^A-Za-z0-9_-]"), "_")
        .trim('_')
        .take(64)
        .ifBlank { "episode" }
    return "$safe.${audioFileExtension(url)}"
}

/** 体积的人类可读文案：B / KB / MB / GB，保留适度小数 */
fun formatBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    if (safe < 1024L) return "$safe B"
    val kb = safe / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

/** 下载进度百分比（0–100），未知总长时返回 null */
fun downloadPercent(downloadedBytes: Long, totalBytes: Long): Int? {
    if (totalBytes <= 0L) return null
    return ((downloadedBytes.toDouble() / totalBytes.toDouble()) * 100.0)
        .toInt()
        .coerceIn(0, 100)
}
