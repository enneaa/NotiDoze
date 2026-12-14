package com.notidoze.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notidoze.app.R

/** 全局视觉 token：卡片 / chip / 按钮圆角、间距与行高统一从这里取 */
internal object Ui {
    val CardShape = RoundedCornerShape(16.dp)
    val ChipShape = RoundedCornerShape(12.dp)
    val ButtonShape = RoundedCornerShape(16.dp)
    val SectionGap = 24.dp
    val CardPadding = 16.dp
    val ChipMinHeight = 40.dp
    val RowMinHeight = 64.dp
}

/**
 * 统一选择 chip：同一尺寸、圆角与选中态（primaryContainer + 1dp primary 描边）。
 * 文案不换行；窄屏或大字号由调用方用 [ChoiceChipRow] 换行承载。
 */
@Composable
internal fun ChoiceChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                label,
                maxLines = 1,
                softWrap = false,
                style = MaterialTheme.typography.labelLarge,
            )
        },
        shape = Ui.ChipShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        border = if (selected) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
        } else {
            FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = false,
                borderColor = MaterialTheme.colorScheme.outlineVariant,
            )
        },
        modifier = modifier.heightIn(min = Ui.ChipMinHeight),
    )
}

/** 一行放不下时自动换行的 chip 组（FlowRow，2×N 兜底） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChoiceChipRow(
    options: List<Int>,
    selected: Int,
    label: @Composable (Int) -> String,
    onSelect: (Int) -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { value ->
            ChoiceChip(
                selected = selected == value,
                label = label(value),
                onClick = { onSelect(value) },
            )
        }
    }
}

/** 空态：图标 + 标题 + 说明，高度 72dp 起步，避免两块空态占满首屏 */
@Composable
internal fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(Ui.CardShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 6dp 状态点：用于规则动作 / 权限状态，比纯文字更易扫读 */
@Composable
internal fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(color)
    )
}

/**
 * 统一设置行：标题（可带「可选」标签）+ 说明 + 右侧状态/操作。
 * [granted] 不为空时展示权限状态图标与「已开启/未开启」，未开启时右侧给出「去开启」。
 */
@Composable
internal fun SettingRow(
    title: String,
    description: String? = null,
    optional: Boolean = false,
    granted: Boolean? = null,
    onOpen: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    val stateColor = when {
        granted == true -> MaterialTheme.colorScheme.primary
        granted == false && !optional -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    // 读屏播报「必需/可选 · 已开启/未开启」，与权限行语义保持一致
    val stateDesc = if (granted != null) {
        stringResource(
            R.string.dot_fmt,
            stringResource(
                if (optional) R.string.perm_optional_label else R.string.perm_required_label
            ),
            stringResource(if (granted) R.string.perm_state_on else R.string.perm_state_off),
        )
    } else null
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .then(
                if (stateDesc != null) {
                    Modifier.semantics(mergeDescendants = true) {
                        stateDescription = stateDesc
                    }
                } else Modifier
            )
            .heightIn(min = Ui.RowMinHeight)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (granted != null) {
            Icon(
                if (granted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = stateColor,
            )
        }
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (optional) {
                    Text(
                        stringResource(R.string.perm_optional_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            if (granted != null) {
                Text(
                    stringResource(
                        if (granted) R.string.perm_state_on else R.string.perm_state_off
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = stateColor,
                )
            }
            description?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (granted == false && onOpen != null) {
            TextButton(
                onClick = onOpen,
                modifier = Modifier.heightIn(min = 40.dp),
            ) {
                Text(
                    stringResource(R.string.grant_action),
                    maxLines = 1,
                    color = if (optional) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                )
            }
        } else if (trailing != null) {
            trailing()
        }
    }
}

/** 设置页分组：标题 + 内容，组间距由外层 24dp 控制，组内 8dp */
@Composable
internal fun SectionBlock(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(title)
        content()
    }
}
