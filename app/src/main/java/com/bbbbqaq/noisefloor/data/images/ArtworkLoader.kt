package com.bbbbqaq.noisefloor.data.images

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * 极简播客封面加载器（不引入第三方图片库）：
 *  - L1 内存：LruCache 按位图字节数计量，上限 16 MB；
 *  - L2 磁盘：cacheDir/artwork/<sha1(url)>，原始字节约 40–200 KB/张，杀进程后仍可秒开；
 *  - L3 网络：HttpURLConnection，8s/12s 超时，单张上限 6 MB，只接受 http/https。
 * 解码时按目标尺寸取 2 的幂 inSampleSize，避免整张 600px 原图常驻内存。
 */
object ArtworkLoader {

    private const val MAX_BYTES = 6 * 1024 * 1024
    private const val MAX_MEMORY_KB = 16 * 1024
    private const val DEFAULT_PX = 320

    private val memory = object : LruCache<String, Bitmap>(MAX_MEMORY_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount / 1024
    }

    /** 同步读取内存缓存，供 Compose 首帧直接命中、避免占位图闪烁 */
    fun peek(url: String?): Bitmap? = if (url.isNullOrBlank()) null else memory.get(url)

    suspend fun load(context: Context, url: String?, maxPx: Int = DEFAULT_PX): Bitmap? =
        withContext(Dispatchers.IO) {
            if (url.isNullOrBlank()) return@withContext null
            if (!url.startsWith("http://") && !url.startsWith("https://")) return@withContext null
            memory.get(url)?.let { return@withContext it }

            val cacheDir = File(context.cacheDir, "artwork").apply { runCatching { mkdirs() } }
            val file = File(cacheDir, sha1(url))
            val bytes = if (file.exists() && file.length() > 0) {
                runCatching { file.readBytes() }.getOrNull()?.takeIf { it.isNotEmpty() }
            } else {
                download(url)?.also { data ->
                    runCatching { file.writeBytes(data) }
                }
            }
            val bitmap = bytes?.let { decodeScaled(it, maxPx) } ?: return@withContext null
            memory.put(url, bitmap)
            bitmap
        }

    private fun download(url: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 12_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) NoiseFloor/0.3")
                setRequestProperty("Accept", "image/*,*/*;q=0.8")
            }
            val code = conn.responseCode
            if (code !in 200..299) return null
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_BYTES) throw IOException("封面图过大")
                    out.write(buf, 0, n)
                }
                out.toByteArray().takeIf { it.isNotEmpty() }
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun decodeScaled(bytes: ByteArray, maxPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxPx && bounds.outHeight / (sample * 2) >= maxPx) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
    }

    private fun sha1(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }
}
