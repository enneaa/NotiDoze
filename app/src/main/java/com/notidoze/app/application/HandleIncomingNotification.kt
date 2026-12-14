package com.notidoze.app.application

import com.notidoze.app.application.port.DecisionPort
import com.notidoze.app.application.port.IntentMemorizer
import com.notidoze.app.application.port.NotificationCanceller
import com.notidoze.app.application.port.NotificationRepository
import com.notidoze.app.data.SettingsRepository
import com.notidoze.app.domain.model.ActionType
import com.notidoze.app.domain.model.NotificationRecord
import com.notidoze.app.domain.model.NotificationSnapshot
import com.notidoze.app.domain.model.Reason
import com.notidoze.app.domain.model.RecordStatus
import com.notidoze.app.util.DecisionLog

/**
 * 通知进入用例：决策 → 落库 → 撤下校验 → 执行动作。
 * 监听服务只负责构造 [NotificationSnapshot] 并提供撤下能力。
 */
class HandleIncomingNotification(
    private val decisions: DecisionPort,
    private val settings: SettingsRepository,
    private val notifications: NotificationRepository,
    private val wakeUp: WakeUpCoordinator,
    private val intents: IntentMemorizer,
) {

    suspend fun handle(
        snapshot: NotificationSnapshot,
        contentIntent: Any?,
        canceller: NotificationCanceller,
    ) {
        val now = snapshot.postedAt
        val decision = decisions.decide(snapshot, settings.current(), now)

        // 先缓存跳转意图，保证叫醒时还能直达原会话
        if (decision.action == ActionType.NAP || decision.action == ActionType.MUTE) {
            intents.remember(snapshot.key, contentIntent)
        }

        val record = NotificationRecord(
            key = snapshot.key,
            packageName = snapshot.packageName,
            appName = snapshot.appName,
            title = snapshot.title,
            text = snapshot.text,
            bigText = snapshot.bigText,
            category = snapshot.category,
            postedAt = now,
            releaseAt = decision.releaseAt,
            // 静音动作会立即重发，落库时直接记为已叫醒并写入叫醒时间
            releasedAt = if (decision.action == ActionType.MUTE) now else 0,
            status = decision.action.toRecordStatus(),
            muted = decision.action == ActionType.MUTE,
            burst = decision.burst,
            originSilent = snapshot.channelSilent,
            reason = decision.reason.code,
            matchedRuleId = decision.matchedRuleId,
        )
        DecisionLog.log(
            snapshot.packageName,
            snapshot.appName,
            decision.action.code,
            decision.reason.code,
        )
        // 先落库再撤下：保证即使进程意外结束也不会丢失这条消息
        val id = notifications.record(record)

        if (decision.action == ActionType.PASS) return

        // 撤下原通知并校验；失败说明通知其实仍在栏里，记录改判为已放行
        if (!canceller.cancelAndVerify(snapshot.key)) {
            notifications.update(
                record.copy(
                    id = id,
                    status = RecordStatus.PASSED,
                    reason = Reason.CANCEL_FAILED.code,
                )
            )
            DecisionLog.log(
                snapshot.packageName,
                snapshot.appName,
                ActionType.PASS.code,
                Reason.CANCEL_FAILED.code,
            )
            return
        }

        when (decision.action) {
            ActionType.NAP -> wakeUp.onEnqueued()
            // 静音 = 撤下原通知，立即用无声渠道重发
            ActionType.MUTE -> wakeUp.releaseNow(listOf(id))
            ActionType.DISCARD, ActionType.PASS -> Unit
        }
    }

    private fun ActionType.toRecordStatus(): RecordStatus = when (this) {
        ActionType.NAP -> RecordStatus.NAPPING
        ActionType.DISCARD -> RecordStatus.WITHDRAWN
        // 静音 = 已叫醒（静音重发），不要先记「已放行」再被覆盖
        ActionType.MUTE -> RecordStatus.RELEASED
        ActionType.PASS -> RecordStatus.PASSED
    }
}
