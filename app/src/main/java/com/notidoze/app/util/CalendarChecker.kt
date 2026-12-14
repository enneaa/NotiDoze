package com.notidoze.app.util

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat

/**
 * 日历联动：查询当前正在进行的「忙碌」日程，返回其结束时刻。
 * 通知打盹期间遇到会议日程时，通知会打盹到日程结束后再叫醒。
 * 查询结果缓存 60 秒，避免每条通知都查一遍日历。
 */
object CalendarChecker {

    private const val CACHE_MS = 60_000L

    @Volatile private var cacheExpiry = 0L
    @Volatile private var cachedBusyUntil: Long? = null

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    /** 当前忙碌日程的结束时刻；无忙碌日程或无权限返回 null */
    fun busyUntil(context: Context, now: Long): Long? {
        if (now < cacheExpiry) return cachedBusyUntil
        val result = query(context, now)
        cacheExpiry = now + CACHE_MS
        cachedBusyUntil = result
        return result
    }

    private fun query(context: Context, now: Long): Long? {
        if (!hasPermission(context)) return null
        return try {
            val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(builder, now - 12 * 60 * 60_000L)
            ContentUris.appendId(builder, now + 12 * 60 * 60_000L)
            context.contentResolver.query(
                builder.build(),
                arrayOf(
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.AVAILABILITY,
                ),
                null, null,
                CalendarContract.Instances.BEGIN + " ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val begin = c.getLong(0)
                    val end = c.getLong(1)
                    val availability = c.getInt(2)
                    if (availability == CalendarContract.Instances.AVAILABILITY_BUSY &&
                        begin <= now && end > now
                    ) {
                        return end
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}
