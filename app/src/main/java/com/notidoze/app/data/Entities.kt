package com.notidoze.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 通知状态：全量记录 */
const val STATUS_NAPPING = 0    // 打盹中（已拦截暂存，等待叫醒）
const val STATUS_PASSED = 1     // 已放行（未拦截，系统原样送达）
const val STATUS_RELEASED = 2   // 已叫醒（到点或手动释放）
const val STATUS_CANCELLED = 3  // 已撤回（原应用撤回或用户划掉）

/** 规则动作 */
const val ACTION_NAP = 1        // 打盹
const val ACTION_PASS = 2       // 直接放行
const val ACTION_MUTE = 3       // 静音：拦截原通知后立即无声重发
const val ACTION_DISCARD = 4    // 消除：直接移除，不提醒也不打盹，仅保留记录

/** 规则的系统状态条件 */
const val SYSCOND_NONE = 0      // 不限
const val SYSCOND_DND = 1       // 系统勿扰开启
const val SYSCOND_CALENDAR = 2  // 日历中有忙碌日程
const val SYSCOND_RINGER = 3    // 静音 / 振动模式
const val SYSCOND_SCREEN_ON = 4 // 屏幕亮起
const val SYSCOND_HIGH_PRIORITY = 5 // 高优先级通知
const val SYSCOND_BURST = 6     // 同应用短时间刷屏

/** 规则生效时段模式 */
const val WINDOW_ALL_DAY = 1    // 全天生效
const val WINDOW_CUSTOM = 2     // 自定义时段
const val WINDOW_INVERSE = 3    // 自定义时段反向：窗口内放行，窗口外打盹

/** 一条通知的完整记录（无论拦截或放行，全部入库） */
@Entity(
    tableName = "notifications",
    indices = [Index("key"), Index("status"), Index("postedAt"), Index("packageName", "postedAt")],
)
data class NotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** NotificationListenerService 的 sbn.key，同一通知更新期间保持不变 */
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val bigText: String? = null,
    /** 通知 category，用于历史筛选与排查 */
    val category: String? = null,
    /** 原始到达时间 */
    val postedAt: Long,
    /** 计划叫醒时间（仅打盹中有意义；网格对齐点） */
    val releaseAt: Long = 0,
    /** 实际叫醒时间 */
    val releasedAt: Long = 0,
    val status: Int = STATUS_NAPPING,
    /** 静音放行标记（拦截后立即无声重发） */
    val muted: Boolean = false,
    /** 原通知渠道本身是否静音（叫醒时据此选择有声 / 静默渠道） */
    @ColumnInfo(defaultValue = "0")
    val originSilent: Boolean = false,
    /** 防轰炸标记（同应用刷屏超阈值，强制打盹到窗口末尾） */
    val burst: Boolean = false,
    /** 决策原因码（Reasons），用于历史详情可解释展示 */
    val reason: String? = null,
    /** 命中的规则 id；0 表示未命中规则（总闸/会话/兜底） */
    @ColumnInfo(defaultValue = "0")
    val matchedRuleId: Long = 0,
)

/**
 * 统一规则：条件（应用范围 × 关键词 × 时段）+ 动作（放行/静音/打盹）。
 * 列表按创建顺序（id 升序）匹配，第一条命中的规则决定动作；
 * 全部未命中走全局兜底（打盹时段 → 防轰炸 → 网格打盹）。
 */
@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 启用 */
    val enabled: Boolean = true,
    /** 应用范围：逗号分隔包名；空 = 全部应用 */
    val packages: String = "",
    /** 关键词（普通或正则，随 regexEnabled）；空 = 不按关键词过滤 */
    val keyword: String = "",
    /** 按正则表达式匹配 */
    val regexEnabled: Boolean = false,
    /** 关键词匹配范围：0=标题+正文 1=仅标题 2=仅正文 */
    val matchScope: Int = 0,
    /** 通知类型（category，逗号分隔）；空 = 不限 */
    val categories: String = "",
    /** 系统状态条件：SYSCOND_* */
    val systemCondition: Int = SYSCOND_NONE,
    /** 刷屏条件：统计窗口（分钟） */
    val burstWindowMin: Int? = null,
    /** 刷屏条件：触发条数 */
    val burstCount: Int? = null,
    /** 是否为「应用默认行为」（消息页右上角设置），优先级低于普通规则 */
    val appDefault: Boolean = false,
    /** 命中后的动作：ACTION_PASS / ACTION_MUTE / ACTION_NAP */
    val action: Int = ACTION_NAP,
    /** 打盹间隔（分钟），null / <=0 表示跟随全局 */
    val intervalMinutes: Int? = null,
    /** 生效时段模式：WINDOW_ALL_DAY / WINDOW_CUSTOM / WINDOW_INVERSE */
    val windowMode: Int = WINDOW_ALL_DAY,
    /** 自定义时段起止（当日分钟数），跨午夜用 start > end 表示 */
    val windowStartMin: Int? = null,
    val windowEndMin: Int? = null,
    /** 创建时间（用于排序展示） */
    val createdAt: Long = 0,
    /** 规则来源：0=用户 1=内置（内置不可删除，可启停/编辑/恢复默认） */
    @ColumnInfo(defaultValue = "0")
    val source: Int = com.notidoze.app.domain.model.RULE_SOURCE_USER,
    /** 内置规则稳定标识（dnd/schedule/burst/bypass:<pkg>）；用户规则为 null */
    val seedKey: String? = null,
    /** 该行来自哪一代 seed（行级版本）；用户规则为 null */
    val seedVersion: Int? = null,
)
