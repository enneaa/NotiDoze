package com.notidoze.app.domain.model

/** 记录状态（与 Room 中的 status 整数一一对应） */
enum class RecordStatus(val code: Int) {
    NAPPING(0),   // 打盹中（已拦截暂存，等待叫醒）
    PASSED(1),    // 已放行（未拦截，系统原样送达）
    RELEASED(2),  // 已叫醒（到点或手动释放）
    WITHDRAWN(3), // 已撤回 / 已清除
    ;

    companion object {
        fun fromCode(code: Int): RecordStatus = entries.firstOrNull { it.code == code } ?: PASSED
    }
}

/** 决策动作的最终形态 */
enum class ActionType(val code: Int) {
    NAP(1),
    PASS(2),
    MUTE(3),
    DISCARD(4),
    ;

    companion object {
        fun fromCode(code: Int): ActionType = entries.firstOrNull { it.code == code } ?: PASS
    }
}

/**
 * 通知快照：监听服务一次性采集的原始输入（等价于原 sbn + extras 解析结果），
 * domain 层不再触碰 StatusBarNotification。
 */
data class NotificationSnapshot(
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val bigText: String? = null,
    val category: String? = null,
    val postedAt: Long,
    /** 原通知渠道本身是否静音 */
    val channelSilent: Boolean = false,
    /** 系统标记为高优先级（RankingMap importance >= HIGH） */
    val highImportance: Boolean = false,
    val ongoing: Boolean = false,
    val clearable: Boolean = true,
)

/** 一条通知的完整历史记录 */
data class NotificationRecord(
    val id: Long = 0,
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val bigText: String? = null,
    val category: String? = null,
    val postedAt: Long,
    val releaseAt: Long = 0,
    val releasedAt: Long = 0,
    val status: RecordStatus = RecordStatus.NAPPING,
    val muted: Boolean = false,
    val originSilent: Boolean = false,
    val burst: Boolean = false,
    /** 决策原因码（[Reason.code]） */
    val reason: String? = null,
    /** 命中的规则 id；0 表示未命中任何规则（L0/L1/L3） */
    val matchedRuleId: Long = 0,
) {
    val isNapping: Boolean get() = status == RecordStatus.NAPPING

    fun toQueueItem(): QueueItem = QueueItem(
        id = id,
        key = key,
        packageName = packageName,
        appName = appName,
        title = title,
        text = text,
        bigText = bigText,
        postedAt = postedAt,
        releaseAt = releaseAt,
        muted = muted,
        originSilent = originSilent,
        burst = burst,
    )
}

/** 打盹队列项：只关心「待叫醒」所需的字段 */
data class QueueItem(
    val id: Long,
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val bigText: String? = null,
    val postedAt: Long,
    val releaseAt: Long,
    val muted: Boolean = false,
    val originSilent: Boolean = false,
    val burst: Boolean = false,
)

/** 单条送达记录：叫醒时实际发布的这一条通知 */
data class DeliveryRecord(
    val notificationId: Long,
    val releasedAt: Long,
    val muted: Boolean,
    val originSilent: Boolean,
) {
    val audible: Boolean get() = !muted && !originSilent
}

/**
 * 一次叫醒批次：同一时刻被叫醒的队列项集合。
 * 逐条模式按 [items] 发布，摘要模式合并为一条 InboxStyle 通知。
 */
data class ReleaseBatch(
    val items: List<QueueItem>,
    val releasedAt: Long,
) {
    val size: Int get() = items.size

    val deliveries: List<DeliveryRecord> = items.map {
        DeliveryRecord(
            notificationId = it.id,
            releasedAt = releasedAt,
            muted = it.muted,
            originSilent = it.originSilent,
        )
    }

    /** 只要有一条需要出声，摘要就走有声渠道 */
    val hasAudible: Boolean get() = deliveries.any { it.audible }
}

/** 消息页应用聚合行 */
data class AppSummary(
    val packageName: String,
    val appName: String,
    val total: Int,
    val lastAt: Long,
    val napping: Int,
)
