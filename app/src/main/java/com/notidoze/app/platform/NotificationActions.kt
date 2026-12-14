package com.notidoze.app.platform

/** 通知动作 / 广播 Action 常量集中定义，避免散落在发布层与接收器 */
object NotificationActions {

    const val RELEASE = "com.notidoze.app.action.WAKE_UP"
    const val SELFTEST = "com.notidoze.app.action.SELFTEST"
    const val SNOOZE10 = "com.notidoze.app.action.SNOOZE_10"
    const val DISMISS = "com.notidoze.app.action.DISMISS"
    const val EXTRA_NOTIFY_ID = "notify_id"
}
