package com.notidoze.app.release

import android.content.Context
import com.notidoze.app.application.port.DisplayPort
import com.notidoze.app.util.WidgetUpdater

/** 外部展示刷新端口实现：桌面小部件 + 状态栏占位通知 */
class AndroidDisplayPort(context: Context) : DisplayPort {

    private val context = context.applicationContext

    override suspend fun refresh() {
        WidgetUpdater.update(context)
        PlaceholderNotifier.update(context)
    }
}
