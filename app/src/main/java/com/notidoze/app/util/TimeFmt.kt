package com.notidoze.app.util

import android.content.Context
import android.text.format.DateFormat
import com.notidoze.app.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 全站时间格式：时间部分一律跟随系统 12/24 小时制（DateFormat.getTimeFormat），
 * 避免自写 "HH:mm" 在 12 小时制系统上与其它应用不一致。
 */
object TimeFmt {

    /** 只显示时间，如「下午 3:05」/「15:05」 */
    fun clock(context: Context, ts: Long): String =
        DateFormat.getTimeFormat(context).format(Date(ts))

    /** 非今天的行内时间：MM-dd + 系统时间制式 */
    fun dateTime(context: Context, ts: Long): String {
        val day = SimpleDateFormat("MM-dd", Locale.getDefault()).format(Date(ts))
        return context.getString(R.string.date_time_fmt, day, clock(context, ts))
    }

    /** 历史分组标题：今天 / 昨天 / M月d日（英文 MMM d） */
    fun dayLabel(context: Context, ts: Long): String {
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = ts }
        val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
        if (sameYear && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) {
            return context.getString(R.string.history_today)
        }
        val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        if (sameYear && yesterday.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) {
            return context.getString(R.string.history_yesterday)
        }
        return SimpleDateFormat(
            context.getString(R.string.history_date_pattern),
            Locale.getDefault(),
        ).format(Date(ts))
    }
}
