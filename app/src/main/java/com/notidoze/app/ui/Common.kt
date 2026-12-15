package com.notidoze.app.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.notidoze.app.R
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.domain.model.RULE_SOURCE_BUILTIN
import com.notidoze.app.domain.model.Reason
import com.notidoze.app.domain.model.RuleDraft
import com.notidoze.app.domain.model.SEED_KEY_BURST
import com.notidoze.app.domain.model.SEED_KEY_BYPASS_PREFIX
import com.notidoze.app.domain.model.SEED_KEY_DND
import com.notidoze.app.domain.model.SEED_KEY_SCHEDULE
import com.notidoze.app.util.AppUtils

/** 开关卡：标题 + 说明 + Switch（inset 用于分组内的次级开关） */
@Composable
internal fun SwitchCard(
    title: String,
    desc: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    inset: Boolean = false,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Ui.RowMinHeight)
            .padding(horizontal = if (inset) 16.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 应用图标：统一尺寸、圆角与加载失败的占位样式 */
@Composable
internal fun AppIcon(pkg: String, size: Dp, corner: Int = 8) {
    val context = LocalContext.current
    val bitmap = remember(pkg, size) {
        AppUtils.appIconBitmap(context, pkg, (size.value * 2).toInt())?.asImageBitmap()
    }
    if (bitmap != null) {
        Image(
            bitmap,
            contentDescription = null,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(corner.dp)),
        )
    } else {
        Box(
            Modifier
                .size(size)
                .clip(RoundedCornerShape(corner.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Notifications,
                contentDescription = null,
                modifier = Modifier.size(size / 2),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 决策原因 → 可读文案；未知原因返回 null */
@Composable
internal fun reasonLabel(reason: String?): String? = when (Reason.fromCode(reason)) {
    Reason.MASTER_OFF -> stringResource(R.string.reason_master_off)
    Reason.PAUSED -> stringResource(R.string.reason_paused)
    Reason.SELF_APP -> stringResource(R.string.reason_self_app)
    Reason.SYSTEM -> stringResource(R.string.reason_system)
    Reason.CANCEL_FAILED -> stringResource(R.string.reason_cancel_failed)
    Reason.CALENDAR -> stringResource(R.string.reason_calendar)
    Reason.FOCUS -> stringResource(R.string.reason_focus)
    Reason.EXCLUDED -> stringResource(R.string.reason_excluded)
    Reason.DND_LINK -> stringResource(R.string.reason_dnd_link)
    Reason.SCHEDULE -> stringResource(R.string.reason_schedule)
    Reason.BURST -> stringResource(R.string.reason_burst)
    Reason.BYPASS -> stringResource(R.string.reason_bypass)
    Reason.RINGER_LINK -> stringResource(R.string.reason_ringer_link)
    Reason.SCREEN_LINK -> stringResource(R.string.reason_screen_link)
    Reason.HIGH_PRIORITY -> stringResource(R.string.reason_high_priority)
    Reason.RULE_PASS, Reason.KEYWORD_RULE -> stringResource(R.string.reason_rule_pass)
    Reason.RULE_MUTE, Reason.KEYWORD_RULE_MUTE -> stringResource(R.string.reason_rule_mute)
    Reason.RULE_NAP, Reason.KEYWORD_RULE_NAP -> stringResource(R.string.reason_rule_nap)
    Reason.RULE_APP -> stringResource(R.string.reason_rule_app)
    Reason.DISCARD -> stringResource(R.string.reason_discard)
    Reason.OUT_OF_WINDOW -> stringResource(R.string.reason_out_of_window)
    Reason.NAP_BURST -> stringResource(R.string.reason_nap_burst)
    Reason.NAP_GRID -> stringResource(R.string.reason_nap_grid)
    null -> null
}

/** 分组小标题 */
@Composable
internal fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
    )
}

/**
 * 命中规则的详情信息：内置规则展示稳定标题（如「勿扰联动」），
 * 自定义规则展示 1 起序号，避免把数据库 id 暴露给用户。
 */
internal data class MatchedRuleInfo(val ordinal: Int, val builtinTitle: String?)

@Composable
internal fun rememberMatchedRuleInfo(ruleId: Long): MatchedRuleInfo {
    val context = LocalContext.current
    var info by remember(ruleId) { mutableStateOf(MatchedRuleInfo(0, null)) }
    LaunchedEffect(ruleId) {
        if (ruleId <= 0) return@LaunchedEffect
        val rules = (context.applicationContext as NotiDozeApp).container.rules
        val draft: RuleDraft? = rules.draftById(ruleId)
        val ordinal = rules.ordinalOf(ruleId)
        val title = draft
            ?.takeIf { it.source == RULE_SOURCE_BUILTIN }
            ?.seedKey
            ?.let { builtinRuleTitle(context, it) }
        info = MatchedRuleInfo(ordinal, title)
    }
    return info
}

/** 内置规则展示标题（组合期版本，供规则列表使用） */
@Composable
internal fun builtinRuleTitle(seedKey: String?): String? {
    val context = LocalContext.current
    return remember(seedKey) { builtinRuleTitle(context, seedKey) }
}

/** 内置规则展示标题；用户规则返回 null。bypass 用应用名更易读 */
internal fun builtinRuleTitle(context: Context, seedKey: String?): String? = when {
    seedKey == SEED_KEY_DND -> context.getString(R.string.builtin_dnd_title)
    seedKey == SEED_KEY_SCHEDULE -> context.getString(R.string.builtin_schedule_title)
    seedKey == SEED_KEY_BURST -> context.getString(R.string.builtin_burst_title)
    seedKey?.startsWith(SEED_KEY_BYPASS_PREFIX) == true -> context.getString(
        R.string.builtin_bypass_title_fmt,
        AppUtils.appLabel(context, seedKey.removePrefix(SEED_KEY_BYPASS_PREFIX)),
    )
    else -> null
}
