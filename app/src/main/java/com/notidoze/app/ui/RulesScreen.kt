package com.notidoze.app.ui

import android.Manifest
import android.app.Notification
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.data.ACTION_DISCARD
import com.notidoze.app.data.ACTION_MUTE
import com.notidoze.app.data.ACTION_NAP
import com.notidoze.app.data.ACTION_PASS
import com.notidoze.app.data.AppSettings
import com.notidoze.app.data.SYSCOND_BURST
import com.notidoze.app.data.SYSCOND_CALENDAR
import com.notidoze.app.data.SYSCOND_DND
import com.notidoze.app.data.SYSCOND_HIGH_PRIORITY
import com.notidoze.app.data.SYSCOND_NONE
import com.notidoze.app.data.SYSCOND_RINGER
import com.notidoze.app.data.SYSCOND_SCREEN_ON
import com.notidoze.app.data.WINDOW_ALL_DAY
import com.notidoze.app.data.WINDOW_CUSTOM
import com.notidoze.app.data.WINDOW_INVERSE
import com.notidoze.app.domain.model.RULE_SOURCE_BUILTIN
import com.notidoze.app.domain.model.RuleDraft
import com.notidoze.app.domain.model.SEED_KEY_SCHEDULE
import com.notidoze.app.rules.BuiltinRules
import com.notidoze.app.rules.RuleListState
import com.notidoze.app.util.AppUtils
import com.notidoze.app.util.TimeFmt
import kotlinx.coroutines.launch

/**
 * 首页规则入口：只显示「启用 X / 共 Y」摘要，完整规则列表在规则页。
 * 避免首页内联全部规则导致序号与命中顺序被长列表稀释。
 */
@Composable
fun RulesEntry(onOpen: () -> Unit) {
    val context = LocalContext.current
    val rules by (context.applicationContext as NotiDozeApp).container.rules
        .observeDrafts()
        .collectAsState(initial = emptyList())
    Card(onClick = onOpen, shape = Ui.CardShape) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(horizontal = Ui.CardPadding, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    stringResource(R.string.rules_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(
                        R.string.rules_entry_summary_fmt,
                        RuleListState.enabledCount(rules),
                        rules.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private enum class RuleFilter { ALL, ENABLED, DISABLED }

private fun RuleFilter.toStateFilter(): RuleListState.Filter = when (this) {
    RuleFilter.ALL -> RuleListState.Filter.ALL
    RuleFilter.ENABLED -> RuleListState.Filter.ENABLED
    RuleFilter.DISABLED -> RuleListState.Filter.DISABLED
}

/** 规则页：单列表按实际顺序编号，不折叠、不按来源分组 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RulesView(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as NotiDozeApp).container
    val scope = rememberCoroutineScope()
    val ruleRepository = container.rules

    val rules by ruleRepository.observeDrafts().collectAsState(initial = emptyList())
    val appDefaults by ruleRepository.observeAppDefaults().collectAsState(initial = emptyList())
    val settings by container.settings.settings.collectAsState(initial = AppSettings())

    var editing by remember { mutableStateOf<RuleDraft?>(null) }
    var deleteTarget by remember { mutableStateOf<RuleDraft?>(null) }
    var filter by remember { mutableStateOf(RuleFilter.ALL) }
    var intervalDialog by remember { mutableStateOf(false) }

    // 系统返回键 / 手势与历史、消息页一致：回首页而不是退出 App
    BackHandler { onBack() }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.rule_delete_confirm_title)) },
            text = { Text(stringResource(R.string.rule_delete_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { ruleRepository.delete(target.id) }
                    deleteTarget = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    editing?.let { current ->
        RuleEditSheet(
            initial = current,
            onDismiss = { editing = null },
            onSave = { rule ->
                scope.launch { ruleRepository.save(rule) }
                editing = null
            },
            onDelete = {
                if (current.id != 0L && current.source != RULE_SOURCE_BUILTIN) {
                    scope.launch { ruleRepository.delete(current.id) }
                }
                editing = null
            },
        )
    }

    if (intervalDialog) {
        AlertDialog(
            onDismissRequest = { intervalDialog = false },
            title = { Text(stringResource(R.string.rule_interval_label)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(R.string.fallback_interval_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ChoiceChipRow(
                        options = listOf(15, 30, 60, 120),
                        selected = settings.defaultIntervalMin,
                        label = { v ->
                            if (v >= 120) stringResource(R.string.hours_fmt, v / 60)
                            else stringResource(R.string.minutes_fmt, v)
                        },
                        onSelect = { m -> scope.launch { container.settings.setDefaultInterval(m) } },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { intervalDialog = false }) {
                    Text(stringResource(R.string.ok))
                }
            },
        )
    }

    ScreenScaffold(
        title = stringResource(R.string.rules_title),
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                )
            }
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(pad)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 说明与新建：只保留一条短说明，长按排序放在溢出菜单
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(
                        R.string.rules_summary_fmt,
                        RuleListState.enabledCount(rules),
                        rules.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                )
                FilledTonalButton(
                    onClick = { editing = RuleDraft(createdAt = System.currentTimeMillis()) },
                    shape = Ui.ButtonShape,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.rule_new),
                        modifier = Modifier.padding(start = 4.dp),
                        maxLines = 1,
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    RuleFilter.ALL to R.string.rules_filter_all,
                    RuleFilter.ENABLED to R.string.rules_filter_enabled,
                    RuleFilter.DISABLED to R.string.rules_filter_disabled,
                ).forEach { (value, label) ->
                    ChoiceChip(
                        selected = filter == value,
                        label = stringResource(label),
                        onClick = { filter = value },
                    )
                }
            }

            if (rules.isEmpty()) {
                Card(
                    shape = Ui.CardShape,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Text(
                        stringResource(R.string.rules_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(Ui.CardPadding),
                    )
                }
            } else {
                Card(shape = Ui.CardShape) {
                    Column {
                        val visible = RuleListState.filter(rules, filter.toStateFilter())
                        if (visible.isEmpty()) {
                            Text(
                                stringResource(R.string.rules_filter_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(Ui.CardPadding),
                            )
                        }
                        visible.forEachIndexed { visibleIndex, (index, rule) ->
                            // 分隔线与规则标题左对齐（16dp 行内边距 + 26dp 徽标 + 12dp 间距）
                            if (visibleIndex > 0) HorizontalDivider(Modifier.padding(start = 54.dp))
                            key(rule.id) {
                                val builtin = rule.source == RULE_SOURCE_BUILTIN
                                RuleItem(
                                    rule = rule,
                                    position = index + 1,
                                    builtin = builtin,
                                    builtinTitle = if (builtin) builtinRuleTitle(rule.seedKey) else null,
                                    onClick = { editing = rule },
                                    onToggle = { enabled ->
                                        scope.launch { ruleRepository.save(rule.copy(enabled = enabled)) }
                                    },
                                    onDelete = { deleteTarget = rule },
                                    onMove = { target ->
                                        moveRule(rule, target, rules, scope) { ruleRepository.save(it) }
                                    },
                                    onRestore = {
                                        rule.seedKey?.let { key ->
                                            BuiltinRules.defaultDraft(
                                                seedKey = key,
                                                settings = settings,
                                                id = rule.id,
                                                createdAt = rule.createdAt,
                                            )?.let { draft ->
                                                scope.launch { ruleRepository.save(draft) }
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            AppDefaultsSection(appDefaults)

            // 兜底放在规则页最底部：未命中任何规则时的网格打盹，可跳到改间隔
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { intervalDialog = true }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusDot(MaterialTheme.colorScheme.primary)
                Text(
                    stringResource(
                        R.string.fallback_footer_fmt,
                        stringResource(R.string.minutes_fmt, settings.defaultIntervalMin),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

/** 应用默认行为：只读展示「应用 → 动作」，空态说明跟随规则与兜底 */
@Composable
private fun AppDefaultsSection(defaults: List<RuleDraft>) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.app_defaults_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Card(shape = Ui.CardShape) {
            if (defaults.isEmpty()) {
                Text(
                    stringResource(R.string.app_defaults_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(Ui.CardPadding),
                )
            } else {
                Column {
                    defaults.forEachIndexed { index, rule ->
                        if (index > 0) HorizontalDivider(Modifier.padding(start = 16.dp))
                        val pkg = rule.packages.split(',', '，', '\n')
                            .map { it.trim() }
                            .firstOrNull { it.isNotEmpty() }
                            .orEmpty()
                        val appName = remember(pkg) {
                            if (pkg.isBlank()) "" else AppUtils.appLabel(context, pkg)
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (pkg.isNotBlank()) {
                                AppIcon(pkg, 24.dp, 6)
                            }
                            Text(
                                appName.ifBlank { pkg },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            val color = actionColor(rule.action)
                            StatusDot(color)
                            Text(
                                ruleActionText(rule),
                                style = MaterialTheme.typography.bodySmall,
                                color = color,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

private enum class MoveTarget { TOP, UP, DOWN }

private fun moveRule(
    rule: RuleDraft,
    target: MoveTarget,
    rules: List<RuleDraft>,
    scope: kotlinx.coroutines.CoroutineScope,
    save: suspend (RuleDraft) -> Unit,
) {
    val index = rules.indexOfFirst { it.id == rule.id }
    if (index < 0) return
    val otherIndex = when (target) {
        MoveTarget.TOP -> 0
        MoveTarget.UP -> index - 1
        MoveTarget.DOWN -> index + 1
    }
    if (otherIndex !in rules.indices || otherIndex == index) return
    val other = rules[otherIndex]
    scope.launch {
        val a = rule.createdAt
        val b = other.createdAt
        save(rule.copy(createdAt = if (a == b) b + otherIndex - index else b))
        save(other.copy(createdAt = if (a == b) a + index - otherIndex else a))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RuleItem(
    rule: RuleDraft,
    position: Int,
    builtin: Boolean,
    builtinTitle: String?,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onMove: (MoveTarget) -> Unit,
    onRestore: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val color = if (rule.enabled) actionColor(rule.action)
    else MaterialTheme.colorScheme.onSurfaceVariant
    val titleText = builtinTitle ?: ruleConditionText(rule)
    val summaryText = if (builtin) ruleConditionText(rule).takeIf { it != titleText } else null
    val metaText = ruleMetaText(rule)
    val actionText = if (rule.seedKey == SEED_KEY_SCHEDULE) {
        stringResource(R.string.schedule_set_window)
    } else {
        ruleActionText(rule)
    }
    // 读屏播报：先报序号与来源，再报条件、元数据与动作
    var spoken = stringResource(R.string.rule_position_fmt, position)
    spoken = stringResource(
        R.string.dot_fmt,
        spoken,
        stringResource(if (builtin) R.string.rule_source_builtin else R.string.rule_source_user),
    )
    listOfNotNull(titleText, summaryText, metaText, actionText).forEach {
        spoken = stringResource(R.string.dot_fmt, spoken, it)
    }
    if (!rule.enabled) {
        spoken = stringResource(R.string.dot_fmt, spoken, stringResource(R.string.rule_disabled_tag))
    }

    Row(
        Modifier
            .fillMaxWidth()
            .animateItemPlacement(position)
            .heightIn(min = Ui.RowMinHeight)
            .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 序号徽标：1 起，帮助理解匹配顺序
        Box(
            Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                position.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        Column(
            Modifier
                .weight(1f)
                .clearAndSetSemantics { contentDescription = spoken },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    titleText,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (rule.enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false),
                )
                SourceBadge(builtin)
                if (!rule.enabled) {
                    DisabledTag()
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusDot(color)
                Text(
                    actionText,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = color,
                )
            }
            // 条件摘要（内置规则标题与条件分开；自定义规则标题即条件摘要）
            summaryText?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // 元数据（时段 / 防轰炸窗口）单独一行，与标题左对齐
            metaText?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.more_actions),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (builtin) {
                    // 内置不可删除，可启停/编辑/恢复默认
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.rule_restore_default)) },
                        onClick = { menuOpen = false; onRestore() },
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.move_top)) },
                        onClick = { menuOpen = false; onMove(MoveTarget.TOP) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.move_up)) },
                        onClick = { menuOpen = false; onMove(MoveTarget.UP) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.move_down)) },
                        onClick = { menuOpen = false; onMove(MoveTarget.DOWN) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.delete)) },
                        onClick = { menuOpen = false; onDelete() },
                    )
                }
            }
        }
        // 触摸目标保持 >= 48dp，避免误触
        Box(
            Modifier.size(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Switch(checked = rule.enabled, onCheckedChange = onToggle)
        }
    }
}

/** 来源徽标：内置（secondaryContainer）/ 我的（surfaceContainerHighest） */
@Composable
private fun SourceBadge(builtin: Boolean) {
    Text(
        stringResource(if (builtin) R.string.rule_source_builtin else R.string.rule_source_user),
        style = MaterialTheme.typography.labelSmall,
        color = if (builtin) MaterialTheme.colorScheme.onSecondaryContainer
        else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(start = 6.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (builtin) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHighest
            )
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun DisabledTag() {
    Text(
        stringResource(R.string.rule_disabled_tag),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(start = 6.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun actionColor(action: Int): Color = when (action) {
    ACTION_PASS -> MaterialTheme.colorScheme.tertiary
    ACTION_NAP -> MaterialTheme.colorScheme.primary
    ACTION_MUTE -> MaterialTheme.colorScheme.secondary
    else -> MaterialTheme.colorScheme.error
}

/**
 * 列表位移动画（等价于 LazyColumn 的 animateItemPlacement）：
 * 规则列表挂在垂直滚动内无法改用 LazyColumn，
 * 因此按行高把「旧位置 - 新位置」换算成位移，从旧位置滑回新位置。
 */
@Composable
private fun Modifier.animateItemPlacement(position: Int): Modifier {
    val rowHeightPx = remember { mutableIntStateOf(0) }
    var lastPosition by remember { mutableIntStateOf(position) }
    val shift = remember { Animatable(0f) }
    LaunchedEffect(position) {
        val delta = (lastPosition - position) * rowHeightPx.intValue.toFloat()
        lastPosition = position
        if (delta != 0f && rowHeightPx.intValue > 0) {
            shift.snapTo(delta)
            shift.animateTo(0f, animationSpec = tween(durationMillis = 180))
        }
    }
    return this
        .onSizeChanged { rowHeightPx.intValue = it.height }
        .graphicsLayer { translationY = shift.value }
}

/** 分钟数（0–1439）→ 系统时间制式文案，与全站时间显示保持一致 */
@Composable
private fun fmtMin(min: Int): String {
    val context = LocalContext.current
    val cal = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, min / 60)
        set(java.util.Calendar.MINUTE, min % 60)
    }
    return TimeFmt.clock(context, cal.timeInMillis)
}

@Composable
private fun categoryLabel(cat: String): String? = when (cat) {
    Notification.CATEGORY_MESSAGE -> stringResource(R.string.cat_message)
    Notification.CATEGORY_CALL -> stringResource(R.string.cat_call)
    Notification.CATEGORY_ALARM -> stringResource(R.string.cat_alarm)
    Notification.CATEGORY_REMINDER -> stringResource(R.string.cat_reminder)
    Notification.CATEGORY_EVENT -> stringResource(R.string.cat_event)
    Notification.CATEGORY_NAVIGATION -> stringResource(R.string.cat_navigation)
    Notification.CATEGORY_SERVICE -> stringResource(R.string.cat_service)
    Notification.CATEGORY_PROGRESS -> stringResource(R.string.cat_progress)
    else -> null
}

@Composable
private fun systemLabel(cond: Int): String? = when (cond) {
    SYSCOND_DND -> stringResource(R.string.sys_dnd)
    SYSCOND_CALENDAR -> stringResource(R.string.sys_calendar)
    SYSCOND_RINGER -> stringResource(R.string.sys_ringer)
    SYSCOND_SCREEN_ON -> stringResource(R.string.sys_screen_on)
    SYSCOND_HIGH_PRIORITY -> stringResource(R.string.sys_high_priority)
    SYSCOND_BURST -> stringResource(R.string.sys_burst)
    else -> null
}

@Composable
private fun ruleConditionText(rule: RuleDraft): String {
    val parts = mutableListOf<String>()
    parts += if (rule.packages.isBlank()) stringResource(R.string.scope_all_apps)
    else {
        val n = rule.packages.split(',', '，', '\n').count { it.isNotBlank() }
        stringResource(R.string.rule_apps_count_fmt, n)
    }
    rule.categories.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
        .mapNotNull { categoryLabel(it) }
        .takeIf { it.isNotEmpty() }
        ?.let { parts += it.joinToString("/") }
    systemLabel(rule.systemCondition)?.let { parts += it }
    if (rule.keyword.isNotBlank()) {
        parts += stringResource(R.string.keyword_chip_fmt, rule.keyword)
    }
    var joined = parts.firstOrNull() ?: return ""
    parts.drop(1).forEach { p -> joined = stringResource(R.string.dot_fmt, joined, p) }
    return joined
}

/** 规则元数据（防轰炸窗口 / 生效时段）：单独一行、12sp、弱化颜色 */
@Composable
private fun ruleMetaText(rule: RuleDraft): String? {
    val parts = mutableListOf<String>()
    if (rule.systemCondition == SYSCOND_BURST) {
        parts += stringResource(
            R.string.burst_detail_fmt,
            rule.burstWindowMin ?: 5,
            rule.burstCount ?: 5,
        )
    }
    if (rule.windowMode != WINDOW_ALL_DAY &&
        rule.windowStartMin != null && rule.windowEndMin != null
    ) {
        val window = "${fmtMin(rule.windowStartMin)}–${fmtMin(rule.windowEndMin)}"
        // 放行规则默认时段外生效；拦截类规则默认时段内生效
        val appliesInside = if (rule.action == ACTION_PASS) {
            rule.windowMode == WINDOW_INVERSE
        } else {
            rule.windowMode != WINDOW_INVERSE
        }
        parts += if (appliesInside)
            stringResource(R.string.window_inside_fmt, window)
        else stringResource(R.string.window_outside_fmt, window)
    }
    var joined = parts.firstOrNull() ?: return null
    parts.drop(1).forEach { p -> joined = stringResource(R.string.dot_fmt, joined, p) }
    return joined
}

@Composable
private fun ruleActionText(rule: RuleDraft): String = when (rule.action) {
    ACTION_PASS -> stringResource(R.string.rule_pass)
    ACTION_MUTE -> stringResource(R.string.rule_mute)
    ACTION_DISCARD -> stringResource(R.string.action_discard)
    else -> stringResource(
        R.string.rule_nap_fmt,
        if ((rule.intervalMinutes ?: 0) > 0)
            stringResource(R.string.minutes_fmt, rule.intervalMinutes!!)
        else stringResource(R.string.rule_interval_global),
    )
}

/** 规则编辑面板 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RuleEditSheet(
    initial: RuleDraft,
    onDismiss: () -> Unit,
    onSave: (RuleDraft) -> Unit,
    onDelete: () -> Unit,
) {
    var action by remember { mutableIntStateOf(initial.action) }
    var packages by remember { mutableStateOf(initial.packages) }
    var categories by remember { mutableStateOf(initial.categories) }
    var systemCondition by remember { mutableIntStateOf(initial.systemCondition) }
    var burstWindow by remember { mutableIntStateOf(initial.burstWindowMin ?: 5) }
    var burstCount by remember { mutableIntStateOf(initial.burstCount ?: 5) }
    var keyword by remember { mutableStateOf(initial.keyword) }
    var regex by remember { mutableStateOf(initial.regexEnabled) }
    var matchScope by remember { mutableIntStateOf(initial.matchScope) }
    var interval by remember { mutableStateOf(initial.intervalMinutes) }
    var windowMode by remember { mutableIntStateOf(initial.windowMode) }
    var windowStart by remember { mutableLongStateOf((initial.windowStartMin ?: (9 * 60)).toLong()) }
    var windowEnd by remember { mutableLongStateOf((initial.windowEndMin ?: (18 * 60)).toLong()) }
    var appPickerOpen by remember { mutableStateOf(false) }
    var windowPickerTarget by remember { mutableStateOf<String?>(null) }
    var confirmEmptySave by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val calendarPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { resumeTick++ }
    // 从系统授权页返回后重新判定，无需重建面板
    val permissions = (context.applicationContext as NotiDozeApp).container.permissions
    val calendarGranted = remember(resumeTick) { permissions.snapshot().calendar }
    val calendarBlocked = systemCondition == SYSCOND_CALENDAR && !calendarGranted

    fun buildRule(): RuleDraft = initial.copy(
        action = action,
        packages = packages,
        categories = categories,
        systemCondition = systemCondition,
        keyword = keyword.trim(),
        regexEnabled = regex,
        matchScope = matchScope,
        intervalMinutes = if (action == ACTION_NAP) interval else null,
        windowMode = windowMode,
        windowStartMin = if (windowMode == WINDOW_ALL_DAY) null else windowStart.toInt(),
        windowEndMin = if (windowMode == WINDOW_ALL_DAY) null else windowEnd.toInt(),
        burstWindowMin = if (systemCondition == SYSCOND_BURST) burstWindow else null,
        burstCount = if (systemCondition == SYSCOND_BURST) burstCount else null,
    )

    /** 完全没有条件（应用/类型/系统/关键词/时段都为空） */
    fun hasNoCondition(): Boolean = packages.isBlank() &&
        categories.isBlank() &&
        systemCondition == SYSCOND_NONE &&
        keyword.isBlank() &&
        windowMode == WINDOW_ALL_DAY

    if (confirmEmptySave) {
        AlertDialog(
            onDismissRequest = { confirmEmptySave = false },
            title = { Text(stringResource(R.string.empty_rule_confirm_title)) },
            text = { Text(stringResource(R.string.empty_rule_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmEmptySave = false
                    onSave(buildRule())
                }) { Text(stringResource(R.string.empty_rule_confirm_action)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmptySave = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (appPickerOpen) {
        AppPickerDialog(
            initialSelected = packages.split(',', '，', '\n')
                .map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
            onDismiss = { appPickerOpen = false },
            onConfirm = { set ->
                packages = set.joinToString(",")
                appPickerOpen = false
            },
        )
    }

    if (windowPickerTarget != null) {
        val initialMin = if (windowPickerTarget == "start") windowStart.toInt() else windowEnd.toInt()
        val tpState = rememberTimePickerState(
            initialHour = initialMin / 60,
            initialMinute = initialMin % 60,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { windowPickerTarget = null },
            title = {
                Text(
                    stringResource(
                        if (windowPickerTarget == "start") R.string.start_time else R.string.end_time
                    )
                )
            },
            text = { TimePicker(tpState) },
            confirmButton = {
                TextButton(onClick = {
                    val v = (tpState.hour * 60 + tpState.minute).toLong()
                    if (windowPickerTarget == "start") windowStart = v else windowEnd = v
                    windowPickerTarget = null
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { windowPickerTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                stringResource(if (initial.id == 0L) R.string.rule_new else R.string.rule_edit),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )

            // 实时预览：条件 · 动作
            val preview = initial.copy(
                action = action,
                packages = packages,
                categories = categories,
                systemCondition = systemCondition,
                burstWindowMin = if (systemCondition == SYSCOND_BURST) burstWindow else null,
                burstCount = if (systemCondition == SYSCOND_BURST) burstCount else null,
                keyword = keyword.trim(),
                matchScope = matchScope,
                intervalMinutes = if (action == ACTION_NAP) interval else null,
                windowMode = windowMode,
                windowStartMin = windowStart.toInt(),
                windowEndMin = windowEnd.toInt(),
            )
            Text(
                stringResource(
                    R.string.dot_fmt,
                    ruleConditionText(preview),
                    ruleActionText(preview),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // 模板：只影响本次编辑，不写入数据库、不参与求值
            if (initial.id == 0L) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditorLabel(stringResource(R.string.template_label))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        BuiltinRules.templates.forEach { template ->
                            ChoiceChip(
                                selected = false,
                                label = templateLabel(template.key),
                                onClick = {
                                    action = template.action
                                    systemCondition = template.systemCondition
                                    if (template.key == BuiltinRules.LEGACY_KEY_CALENDAR &&
                                        !permissions.snapshot().calendar
                                    ) {
                                        calendarPermLauncher.launch(Manifest.permission.READ_CALENDAR)
                                    }
                                },
                            )
                        }
                        ChoiceChip(
                            selected = false,
                            label = stringResource(R.string.template_bypass_apps),
                            onClick = {
                                action = ACTION_PASS
                                appPickerOpen = true
                            },
                        )
                    }
                }
            }

            // 动作：纵向单选，标题 + 说明
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorLabel(stringResource(R.string.action_label))
                val options = listOf(
                    Triple(ACTION_NAP, R.string.action_nap, R.string.action_nap_desc),
                    Triple(ACTION_PASS, R.string.rule_pass, R.string.action_pass_desc),
                    Triple(ACTION_MUTE, R.string.rule_mute, R.string.action_mute_desc),
                    Triple(ACTION_DISCARD, R.string.action_discard, R.string.action_discard_desc),
                )
                options.forEach { (value, titleRes, descRes) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .selectable(
                                selected = action == value,
                                role = Role.RadioButton,
                                onClick = { action = value },
                            )
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RadioButton(selected = action == value, onClick = null)
                        Column(
                            Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                stringResource(titleRes),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                stringResource(descRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 应用范围
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorLabel(stringResource(R.string.scope_apps_title))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = packages.isBlank(),
                        onClick = { packages = "" },
                        label = { Text(stringResource(R.string.scope_all_apps)) },
                    )
                    FilterChip(
                        selected = packages.isNotBlank(),
                        onClick = { appPickerOpen = true },
                        label = {
                            Text(
                                if (packages.isBlank()) stringResource(R.string.scope_pick_apps)
                                else stringResource(
                                    R.string.selected_apps_fmt,
                                    packages.split(',', '，', '\n').count { it.isNotBlank() },
                                )
                            )
                        },
                    )
                }
            }

            // 通知类型：多选，空串 = 不限
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorLabel(stringResource(R.string.rule_categories_label))
                val categoryOptions = listOf(
                    Notification.CATEGORY_MESSAGE to stringResource(R.string.cat_message),
                    Notification.CATEGORY_CALL to stringResource(R.string.cat_call),
                    Notification.CATEGORY_ALARM to stringResource(R.string.cat_alarm),
                    Notification.CATEGORY_REMINDER to stringResource(R.string.cat_reminder),
                    Notification.CATEGORY_EVENT to stringResource(R.string.cat_event),
                    Notification.CATEGORY_NAVIGATION to stringResource(R.string.cat_navigation),
                    Notification.CATEGORY_SERVICE to stringResource(R.string.cat_service),
                    Notification.CATEGORY_PROGRESS to stringResource(R.string.cat_progress),
                )
                val selectedCategories = remember(categories) {
                    categories.split(',', '，')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .toSet()
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = selectedCategories.isEmpty(),
                        onClick = { categories = "" },
                        label = { Text(stringResource(R.string.rule_cat_any)) },
                    )
                    categoryOptions.forEach { (value, label) ->
                        FilterChip(
                            selected = value in selectedCategories,
                            onClick = {
                                val next = selectedCategories.toMutableSet()
                                if (!next.add(value)) next.remove(value)
                                // 按固定顺序回写，保持存储串稳定
                                categories = categoryOptions
                                    .map { it.first }
                                    .filter { it in next }
                                    .joinToString(",")
                            },
                            label = { Text(label) },
                        )
                    }
                }
                // 日历联动缺少权限：常驻提示 + 去授权，且阻止保存
                if (calendarBlocked) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.calendar_perm_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = {
                                calendarPermLauncher.launch(Manifest.permission.READ_CALENDAR)
                            }
                        ) { Text(stringResource(R.string.perm_go_grant)) }
                    }
                }
            }

            // 系统状态
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorLabel(stringResource(R.string.rule_system_label))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val sysOptions = listOf(
                        SYSCOND_NONE to stringResource(R.string.any),
                        SYSCOND_DND to stringResource(R.string.sys_dnd),
                        SYSCOND_CALENDAR to stringResource(R.string.sys_calendar),
                        SYSCOND_RINGER to stringResource(R.string.sys_ringer),
                        SYSCOND_SCREEN_ON to stringResource(R.string.sys_screen_on),
                        SYSCOND_HIGH_PRIORITY to stringResource(R.string.sys_high_priority),
                        SYSCOND_BURST to stringResource(R.string.sys_burst),
                    )
                    sysOptions.forEach { (value, label) ->
                        FilterChip(
                            selected = systemCondition == value,
                            onClick = {
                                systemCondition = value
                                if (value == SYSCOND_CALENDAR &&
                                    !permissions.snapshot().calendar
                                ) {
                                    calendarPermLauncher.launch(Manifest.permission.READ_CALENDAR)
                                }
                            },
                            label = { Text(label) },
                        )
                    }
                }
                if (systemCondition == SYSCOND_BURST) {
                    // 窗口与条数各占一行，窄屏 + 大字体也不截断
                    BurstOptionRow(
                        label = stringResource(R.string.burst_window_label),
                        values = listOf(1, 5, 10),
                        selectedValue = burstWindow,
                        labelFor = { stringResource(R.string.minutes_fmt, it) },
                        onSelect = { burstWindow = it },
                    )
                    BurstOptionRow(
                        label = stringResource(R.string.burst_count_label),
                        values = listOf(3, 5, 10),
                        selectedValue = burstCount,
                        labelFor = { stringResource(R.string.burst_count_fmt, it) },
                        onSelect = { burstCount = it },
                    )
                }
            }

            // 关键词
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorLabel(stringResource(R.string.keyword_optional))
                OutlinedTextField(
                    value = keyword,
                    onValueChange = { keyword = it },
                    placeholder = { Text(stringResource(R.string.keyword_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (keyword.isNotBlank()) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            0 to R.string.scope_all,
                            1 to R.string.scope_title_only,
                            2 to R.string.scope_text_only,
                        ).forEach { (value, label) ->
                            FilterChip(
                                selected = matchScope == value,
                                onClick = { matchScope = value },
                                label = { Text(stringResource(label)) },
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.regex_title),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Switch(checked = regex, onCheckedChange = { regex = it })
                    }
                }
            }

            // 时段
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorLabel(stringResource(R.string.window_label))
                // 时段语义随动作而定：放行=时段外生效（作息），拦截类=时段内生效
                val passAction = action != ACTION_NAP && action != ACTION_MUTE && action != ACTION_DISCARD
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = windowMode == WINDOW_ALL_DAY,
                        onClick = { windowMode = WINDOW_ALL_DAY },
                        label = { Text(stringResource(R.string.window_all_day)) },
                    )
                    FilterChip(
                        selected = windowMode == WINDOW_CUSTOM,
                        onClick = { windowMode = WINDOW_CUSTOM },
                        label = {
                            Text(
                                stringResource(
                                    if (passAction) R.string.window_custom
                                    else R.string.window_inverse
                                )
                            )
                        },
                    )
                    FilterChip(
                        selected = windowMode == WINDOW_INVERSE,
                        onClick = { windowMode = WINDOW_INVERSE },
                        label = {
                            Text(
                                stringResource(
                                    if (passAction) R.string.window_inverse
                                    else R.string.window_custom
                                )
                            )
                        },
                    )
                }
                if (windowMode != WINDOW_ALL_DAY) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { windowPickerTarget = "start" }) {
                            Text(stringResource(R.string.start_time_fmt, fmtMin(windowStart.toInt())))
                        }
                        OutlinedButton(onClick = { windowPickerTarget = "end" }) {
                            Text(stringResource(R.string.end_time_fmt, fmtMin(windowEnd.toInt())))
                        }
                    }
                }
            }

            // 打盹间隔
            if (action == ACTION_NAP) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditorLabel(stringResource(R.string.rule_interval_label))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = interval == null,
                            onClick = { interval = null },
                            label = { Text(stringResource(R.string.rule_interval_global)) },
                        )
                        listOf(15, 30, 60, 120).forEach { m ->
                            FilterChip(
                                selected = interval == m,
                                onClick = { interval = m },
                                label = {
                                    Text(
                                        stringResource(
                                            if (m >= 120) R.string.hours_fmt
                                            else R.string.minutes_fmt,
                                            if (m >= 120) m / 60 else m,
                                        )
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // 底部操作区：避开导航栏与输入法
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        // 无条件时先确认；日历联动缺权限时按钮本身已禁用
                        if (hasNoCondition()) confirmEmptySave = true else onSave(buildRule())
                    },
                    enabled = !calendarBlocked,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.save)) }

                if (initial.id != 0L && initial.source != RULE_SOURCE_BUILTIN) {
                    TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

/** 模板标题：复用旧联动文案，避免新增一套概念 */
@Composable
private fun templateLabel(key: String): String = when (key) {
    BuiltinRules.LEGACY_KEY_RINGER -> stringResource(R.string.ringer_link_title)
    BuiltinRules.LEGACY_KEY_SCREEN -> stringResource(R.string.screen_link_title)
    BuiltinRules.LEGACY_KEY_HIGH_PRIORITY -> stringResource(R.string.high_priority_title)
    BuiltinRules.LEGACY_KEY_CALENDAR -> stringResource(R.string.calendar_link_title)
    else -> stringResource(R.string.dnd_link_title)
}

/** 刷屏规则的一行：标题在上，选项在下（窄屏不挤压） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BurstOptionRow(
    label: String,
    values: List<Int>,
    selectedValue: Int,
    labelFor: @Composable (Int) -> String,
    onSelect: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            values.forEach { value ->
                FilterChip(
                    selected = selectedValue == value,
                    onClick = { onSelect(value) },
                    label = { Text(labelFor(value), maxLines = 1) },
                )
            }
        }
    }
}

@Composable
private fun EditorLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}
