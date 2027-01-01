package com.bbbbqaq.noisefloor.data

/**
 * 在线目录（Apple Podcasts / Radio Browser）的进程级内存 TTL 缓存。
 *
 * 发现页与电台广场每次进入标签、切换分类都会触发一次加载；没有缓存时弱网/超时下
 * 会长时间停在「正在读取…」。同一查询 10 分钟内直接复用结果（[peek] 供界面首帧即取），
 * 过期后重新请求；失败与空结果不写入缓存，保证「重新加载」是真实重试。
 */
object DirectoryCache {

    private const val TTL_MS = 10 * 60 * 1000L
    private const val MAX_ENTRIES = 24

    private class Entry(val value: Any, val savedAt: Long)

    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    @Synchronized
    fun peek(key: String, now: Long = System.currentTimeMillis()): Any? {
        val entry = entries[key] ?: return null
        if (now - entry.savedAt > TTL_MS) {
            entries.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: String, value: Any) {
        entries[key] = Entry(value, System.currentTimeMillis())
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }
}
