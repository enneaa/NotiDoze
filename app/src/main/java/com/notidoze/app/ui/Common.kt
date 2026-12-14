package com.notidoze.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.notidoze.app.R
import com.notidoze.app.data.Reasons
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
            .padding(horizontal = if (inset) 16.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(desc, style = MaterialTheme.typography.bodySmall)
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
internal fun reasonLabel(reason: String?): String? = when (reason) {
    Reasons.MASTER_OFF -> stringResource(R.string.reason_master_off)
    Reasons.PAUSED -> stringResource(R.string.reason_paused)
    Reasons.SELF_APP -> stringResource(R.string.reason_self_app)
    Reasons.SYSTEM -> stringResource(R.string.reason_system)
    Reasons.CANCEL_FAILED -> stringResource(R.string.reason_cancel_failed)
    Reasons.CALENDAR -> stringResource(R.string.reason_calendar)
    Reasons.FOCUS -> stringResource(R.string.reason_focus)
    Reasons.EXCLUDED -> stringResource(R.string.reason_excluded)
    Reasons.DND_LINK -> stringResource(R.string.reason_dnd_link)
    Reasons.RINGER_LINK -> stringResource(R.string.reason_ringer_link)
    Reasons.SCREEN_LINK -> stringResource(R.string.reason_screen_link)
    Reasons.HIGH_PRIORITY -> stringResource(R.string.reason_high_priority)
    Reasons.RULE_PASS, Reasons.KEYWORD_RULE -> stringResource(R.string.reason_rule_pass)
    Reasons.RULE_MUTE, Reasons.KEYWORD_RULE_MUTE -> stringResource(R.string.reason_rule_mute)
    Reasons.RULE_NAP, Reasons.KEYWORD_RULE_NAP -> stringResource(R.string.reason_rule_nap)
    Reasons.RULE_APP -> stringResource(R.string.reason_rule_app)
    Reasons.DISCARD -> stringResource(R.string.reason_discard)
    Reasons.OUT_OF_WINDOW -> stringResource(R.string.reason_out_of_window)
    Reasons.NAP_BURST -> stringResource(R.string.reason_nap_burst)
    Reasons.NAP_GRID -> stringResource(R.string.reason_nap_grid)
    else -> null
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
