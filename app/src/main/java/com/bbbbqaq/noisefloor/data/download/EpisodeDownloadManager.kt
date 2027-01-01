@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.bbbbqaq.noisefloor.data.download

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.bbbbqaq.noisefloor.data.PodcastEpisode
import com.bbbbqaq.noisefloor.data.local.LibraryRepository
import com.bbbbqaq.noisefloor.playback.RoutingDataSourceFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * 播客单集离线下载管理器（应用进程级单例）。
 *
 * - 文件落在 files/downloads/<episodeId>.<ext>；先写 .part 再原子改名，完整落盘后才写 Room
 * - 最多同时下载 [maxConcurrent] 集，其余排队；下载进度通过 [states] 以 StateFlow 暴露
 * - 取消 / 删除 / 退订节目 / 备份替换后清理孤立记录，均同步更新状态与磁盘文件
 * - 启动时用数据库记录校对磁盘：文件缺失或大小不符的记录自动清除，残留 .part 一并清理
 * - 本类只负责文件与记录；离线播放由 DemoMediaItems 按 [localFileFor] 走本地文件
 */
class EpisodeDownloadManager(
    context: Context,
    private val repository: LibraryRepository,
    private val maxConcurrent: Int = 2
) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, DIR_NAME)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    /** episodeId -> 运行状态（排队 / 下载中 / 已完成 / 失败） */
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    /** 已完整落盘的记录缓存（episodeId -> 记录），供播放线程同步查询本地文件 */
    private val records = ConcurrentHashMap<String, DownloadRecord>()

    private val lock = Any()
    private val pending = ArrayDeque<DownloadTask>()
    /** 排队 + 下载中的任务元数据（用于取消与按节目清理） */
    private val knownTasks = mutableMapOf<String, DownloadTask>()
    private val activeJobs = mutableMapOf<String, Job>()

    private val ready = CompletableDeferred<Unit>()

    init {
        scope.launch {
            try {
                reconcileFromDatabase()
            } finally {
                ready.complete(Unit)
            }
        }
    }

    /** 等待启动校对完成（水合后恢复播放前调用，避免离线时漏掉本地文件） */
    suspend fun ensureLoaded() {
        ready.await()
    }

    /**
     * 把一集加入下载队列。
     * @return false 表示该单集没有可下载的网络音频（内置合成音源 / 地址为空）；已在队列或已下载返回 true
     */
    fun enqueue(showId: String, episode: PodcastEpisode): Boolean {
        val url = episode.audioUrl?.trim().orEmpty()
        if (!isDownloadableUrl(url)) return false
        val fileName = downloadFileName(episode.id, url)
        synchronized(lock) {
            val existing = _states.value[episode.id]
            if (existing is DownloadState.Completed || knownTasks.containsKey(episode.id)) return true
            val task = DownloadTask(episode.id, showId, url, fileName)
            knownTasks[episode.id] = task
            pending.addLast(task)
            publishState(episode.id, DownloadState.Queued)
            scheduleLocked()
        }
        return true
    }

    /** 取消进行中或排队中的下载（已完成的下载请用 [delete]） */
    fun cancel(episodeId: String) {
        synchronized(lock) {
            pending.removeAll { it.episodeId == episodeId }
            knownTasks.remove(episodeId)
            activeJobs.remove(episodeId)?.cancel()
            val current = _states.value[episodeId]
            if (current !is DownloadState.Completed) {
                publishState(episodeId, null)
            }
        }
    }

    /** 删除已下载的文件与记录；若正在下载则一并取消 */
    fun delete(episodeId: String) {
        cancel(episodeId)
        scope.launch {
            val record = records.remove(episodeId) ?: runCatching {
                repository.allDownloads().firstOrNull { it.episodeId == episodeId }
            }.getOrNull()
            if (record != null) {
                File(dir, record.fileName).delete()
                File(dir, record.fileName + PART_SUFFIX).delete()
            }
            runCatching { repository.deleteDownload(episodeId) }
            publishState(episodeId, null)
        }
    }

    /** 退订节目时清理该节目所有已下载 / 下载中的单集 */
    fun deleteForShow(showId: String) {
        val cancelledIds = mutableSetOf<String>()
        synchronized(lock) {
            pending.filter { it.showId == showId }.forEach { pending.remove(it) }
            activeJobs.entries
                .filter { (id, _) -> knownTasks[id]?.showId == showId }
                .forEach { entry ->
                    entry.value.cancel()
                    activeJobs.remove(entry.key)
                    knownTasks.remove(entry.key)
                    cancelledIds += entry.key
                }
            cancelledIds.forEach { id ->
                val current = _states.value[id]
                if (current !is DownloadState.Completed) publishState(id, null)
            }
        }
        scope.launch {
            val stored = runCatching { repository.downloadsForShow(showId) }.getOrNull().orEmpty()
            stored.forEach { record ->
                records.remove(record.episodeId)
                File(dir, record.fileName).delete()
                File(dir, record.fileName + PART_SUFFIX).delete()
                cancelledIds += record.episodeId
            }
            runCatching { repository.deleteDownloadsForShow(showId) }
            if (cancelledIds.isNotEmpty()) {
                _states.update { current -> current - cancelledIds }
            }
        }
    }

    /** 备份替换 / 水合后清理已不在库中的单集下载（防止退订数据被替换后残留文件） */
    suspend fun pruneMissingEpisodes(validEpisodeIds: Set<String>) = withContext(Dispatchers.IO) {
        val staleTasks = synchronized(lock) { knownTasks.keys.filter { it !in validEpisodeIds } }
        staleTasks.forEach { cancel(it) }
        val stored = runCatching { repository.allDownloads() }.getOrNull() ?: return@withContext
        val removed = mutableSetOf<String>()
        stored.forEach { record ->
            if (record.episodeId !in validEpisodeIds) {
                cancel(record.episodeId)
                records.remove(record.episodeId)
                File(dir, record.fileName).delete()
                File(dir, record.fileName + PART_SUFFIX).delete()
                runCatching { repository.deleteDownload(record.episodeId) }
                removed += record.episodeId
            }
        }
        if (removed.isNotEmpty()) {
            _states.update { current -> current - removed }
        }
    }

    /** 本地已下载文件；未下载或文件不存在返回 null（供播放构造 MediaItem 时同步调用） */
    fun localFileFor(episodeId: String): File? {
        val record = records[episodeId] ?: return null
        val file = File(dir, record.fileName)
        return file.takeIf { it.isFile && it.length() > 0L }
    }

    // —— 内部实现 ——

    private fun publishState(episodeId: String, state: DownloadState?) {
        _states.update { current ->
            if (state == null) current - episodeId else current + (episodeId to state)
        }
    }

    /** 调用方必须持有 [lock] */
    private fun scheduleLocked() {
        while (activeJobs.size < maxConcurrent && pending.isNotEmpty()) {
            val task = pending.removeFirst()
            val job = scope.launch(start = CoroutineStart.LAZY) { runDownload(task) }
            activeJobs[task.episodeId] = job
            job.invokeOnCompletion {
                synchronized(lock) {
                    if (activeJobs[task.episodeId] === job) activeJobs.remove(task.episodeId)
                    if (knownTasks[task.episodeId] === task) knownTasks.remove(task.episodeId)
                    scheduleLocked()
                }
            }
            job.start()
        }
    }

    private suspend fun runDownload(task: DownloadTask) {
        val part = File(dir, task.fileName + PART_SUFFIX)
        val dest = File(dir, task.fileName)
        var source: DataSource? = null
        var completed = false
        try {
            if (!dir.exists() && !dir.mkdirs()) throw IOException("无法创建下载目录")
            part.delete()
            val dataSource = RoutingDataSourceFactory.defaultHttpFactory().createDataSource()
            source = dataSource
            publishState(
                task.episodeId,
                DownloadState.Downloading(0f, 0L, -1L)
            )
            val contentLength = dataSource.open(DataSpec(Uri.parse(task.audioUrl)))
            val totalBytes = if (contentLength > 0L) contentLength else -1L
            var downloaded = 0L
            var lastEmit = 0L
            withContext(Dispatchers.IO) {
                FileOutputStream(part).use { out ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = dataSource.read(buffer, 0, buffer.size)
                        if (read < 0) break
                        if (read == 0) continue
                        out.write(buffer, 0, read)
                        downloaded += read
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastEmit >= PROGRESS_INTERVAL_MS) {
                            lastEmit = now
                            val progress = if (totalBytes > 0L) {
                                (downloaded.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                            } else 0f
                            publishState(
                                task.episodeId,
                                DownloadState.Downloading(progress, downloaded, totalBytes)
                            )
                        }
                    }
                    out.flush()
                }
            }
            if (downloaded <= 0L) throw IOException("下载内容为空")
            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
            val record = DownloadRecord(
                episodeId = task.episodeId,
                showId = task.showId,
                audioUrl = task.audioUrl,
                fileName = task.fileName,
                sizeBytes = dest.length(),
                downloadedAt = System.currentTimeMillis()
            )
            repository.saveDownload(record)
            records[task.episodeId] = record
            completed = true
            publishState(
                task.episodeId,
                DownloadState.Completed(record.sizeBytes, record.downloadedAt)
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            publishState(task.episodeId, DownloadState.Failed(downloadErrorMessage(t)))
        } finally {
            runCatching { source?.close() }
            if (!completed) part.delete()
        }
    }

    private fun downloadErrorMessage(error: Throwable): String = when (error) {
        is java.net.UnknownHostException -> "网络不可用"
        is java.net.SocketTimeoutException -> "连接超时"
        is java.net.ConnectException -> "无法连接服务器"
        is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException -> "服务器返回 ${error.responseCode}"
        else -> "下载失败"
    }

    private suspend fun reconcileFromDatabase() {
        val stored = runCatching { repository.allDownloads() }.getOrNull().orEmpty()
        val valid = mutableListOf<DownloadRecord>()
        stored.forEach { record ->
            val file = File(dir, record.fileName)
            if (file.isFile && file.length() > 0L && file.length() == record.sizeBytes) {
                records[record.episodeId] = record
                valid += record
            } else {
                file.delete()
                runCatching { repository.deleteDownload(record.episodeId) }
            }
        }
        // 清理未登记的残留文件（下载中进程被杀留下的 .part 等），不动正在进行的任务文件
        val validNames = valid.map { it.fileName }.toSet()
        val liveNames = synchronized(lock) { knownTasks.values.map { it.fileName }.toSet() }
        dir.listFiles()?.forEach { file ->
            val baseName = file.name.removeSuffix(PART_SUFFIX)
            if (baseName !in validNames && baseName !in liveNames) {
                file.delete()
            }
        }
        if (valid.isNotEmpty()) {
            _states.update { current ->
                buildMap {
                    putAll(current)
                    valid.forEach { record ->
                        if (this[record.episodeId] == null || this[record.episodeId] is DownloadState.Failed) {
                            put(
                                record.episodeId,
                                DownloadState.Completed(record.sizeBytes, record.downloadedAt)
                            )
                        }
                    }
                }
            }
        }
    }

    private data class DownloadTask(
        val episodeId: String,
        val showId: String,
        val audioUrl: String,
        val fileName: String
    )

    companion object {
        const val DIR_NAME = "downloads"
        private const val PART_SUFFIX = ".part"
        private const val BUFFER_BYTES = 64 * 1024
        private const val PROGRESS_INTERVAL_MS = 140L
    }
}
