package com.notidoze.app.platform

import android.content.Context
import com.notidoze.app.application.port.CalendarGateway
import com.notidoze.app.util.CalendarChecker

/** 日历能力适配：查询结果由 [CalendarChecker] 缓存 60 秒 */
class AndroidCalendarGateway(context: Context) : CalendarGateway {

    private val context = context.applicationContext

    override fun hasPermission(): Boolean = CalendarChecker.hasPermission(context)

    override fun busyUntil(now: Long): Long? = CalendarChecker.busyUntil(context, now)
}
