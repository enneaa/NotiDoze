package com.notidoze.app.release

import android.app.PendingIntent

/**
 * 原通知的 PendingIntent 只能保存在内存中（无法持久化到数据库），
 * 超过容量后按 LRU 淘汰；释放时拿不到就回退为打开对应 App。
 */
class PendingIntentCache {

    private val map = LinkedHashMap<String, PendingIntent>()
    private val lock = Any()

    private val maxEntries = 300

    fun put(key: String, pi: PendingIntent?) {
        if (pi == null) return
        synchronized(lock) {
            map.remove(key)
            map[key] = pi
            while (map.size > maxEntries) {
                val oldest = map.keys.firstOrNull() ?: break
                map.remove(oldest)
            }
        }
    }

    fun get(key: String): PendingIntent? = synchronized(lock) { map[key] }

    fun removeKeys(keys: List<String>) {
        synchronized(lock) {
            keys.forEach { map.remove(it) }
        }
    }
}
