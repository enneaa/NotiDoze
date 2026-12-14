package com.notidoze.app.platform

import android.app.PendingIntent
import com.notidoze.app.application.port.IntentMemorizer
import com.notidoze.app.release.PendingIntentCache

/**
 * 跳转意图缓存适配：domain/application 只传 Any?，
 * Android 类型收敛在这里转换，保证上层不出现 PendingIntent。
 */
class PendingIntentMemorizer(private val cache: PendingIntentCache) : IntentMemorizer {

    override fun remember(key: String, contentIntent: Any?) {
        cache.put(key, contentIntent as? PendingIntent)
    }

    override fun get(key: String): Any? = cache.get(key)

    override fun forget(keys: List<String>) = cache.removeKeys(keys)
}
