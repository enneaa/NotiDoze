package com.notidoze.app.ui

import android.Manifest
import android.app.Notification
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import com.notidoze.app.data.ACTION_DISCARD
import com.notidoze.app.data.ACTION_MUTE
import com.notidoze.app.data.ACTION_NAP
import com.notidoze.app.data.ACTION_PASS
import com.notidoze.app.data.AppSettings
import com.notidoze.app.data.RuleEntity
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
import kotlinx.coroutines.launch

/** 规则区：内置规则（时段/防轰炸/联动）+ 自定义规则 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesSection() {
    val context = LocalContext.current
    val container = (context.applicationContext as NotiDozeApp).container
    val scope = rememberCoroutineScope()
    val ruleDao = container.database.ruleDao()

    val rules by ruleDao.allFlow().collectAsState(initial = emptyList())
    val settings by container.settings.settings.collectAsState(initial = AppSettings())

    // 规则写入后立即失效 RuleEngine 缓存（否则最多 2s 仍按旧规则判定）
    val saveRule: suspend (RuleEntity) -> Unit = { rule ->
        ruleDao.put(rule)
        container.ruleEngine.invalidateCache()
    }
    val deleteRule: suspend (Long) -> Unit = { id ->
        ruleDao.deleteById(id)
        container.ruleEngine.invalidateCache()
    }

    var editing by remember { mutableStateOf<RuleEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<RuleEntity?>(null) }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.rule_delete_confirm_title)) },
            text = { Text(stringResource(R.string.rule_delete_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { deleteRule(target.id) }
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
                scope.launch { saveRule(rule) }
                editing = null
            },
            onDelete = {
                if (current.id != 0L) {
                    scope.launch { deleteRule(current.id) }
                }
                editing = null
            },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.rules_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (rules.isNotEmpty()) {
                    Text(
                        stringResource(R.string.rules_subtitle_fmt, rules.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            FilledTonalButton(
                onClick = { editing = RuleEntity(createdAt = System.currentTimeMillis()) },
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.rule_new),
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }

        if (rules.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Text(
                    stringResource(R.string.rules_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            Card {
                Column {
                    rules.forEachIndexed { index, rule ->
                        if (index > 0) HorizontalDivider()
                        RuleItem(
                            rule = rule,
                            onClick = { editing = rule },
                            onToggle = { enabled ->
                                scope.launch { saveRule(rule.copy(enabled = enabled)) }
                            },
                            onDelete = { deleteTarget = rule },
                            onMove = { target -> moveRule(rule, target, rules, scope) { saveRule(it) } },
                        )
                    }
                }
            }
        }

        // 未命中时的兜底
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(
                    stringResource(R.string.fallback_title),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(
                        R.string.fallback_summary_fmt,
                        stringResource(R.string.minutes_fmt, settings.defaultIntervalMin),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

private enum class MoveTarget { TOP, UP, DOWN }

private fun moveRule(
    rule: RuleEntity,
    target: MoveTarget,
    rules: List<RuleEntity>,
    scope: kotlinx.coroutines.CoroutineScope,
    save: suspend (RuleEntity) -> Unit,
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
    rule: RuleEntity,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onMove: (MoveTarget) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val actionColor = when (rule.action) {
        ACTION_PASS -> MaterialTheme.colorScheme.primary
        ACTION_MUTE -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    ruleConditionText(rule),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (rule.enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    ruleActionText(rule),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (rule.enabled) actionColor
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Switch(checked = rule.enabled, onCheckedChange = onToggle)
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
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

private fun fmtMin(min: Int): String =
    String.format(java.util.Locale.getDefault(), "%02d:%02d", min / 60, min % 60)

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
private fun ruleConditionText(rule: RuleEntity): String {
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
    if (rule.systemCondition == SYSCOND_BURST) {
        parts += stringResource(
            R.string.burst_detail_fmt,
            rule.burstWindowMin ?: 5,
            rule.burstCount ?: 5,
        )
    }
    if (rule.keyword.isNotBlank()) {
        parts += stringResource(R.string.keyword_chip_fmt, rule.keyword)
    }
    if (rule.windowMode != WINDOW_ALL_DAY &&
        rule.windowStartMin != null && rule.windowEndMin != null
    ) {
        val window = "${fmtMin(rule.windowStartMin)}-${fmtMin(rule.windowEndMin)}"
        parts += if (rule.windowMode == WINDOW_INVERSE)
            stringResource(R.string.window_inside_fmt, window)
        else stringResource(R.string.window_outside_fmt, window)
    }
    return parts.joinToString(" · ")
}

@Composable
private fun ruleActionText(rule: RuleEntity): String = when (rule.action) {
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RuleEditSheet(
    initial: RuleEntity,
    onDismiss: () -> Unit,
    onSave: (RuleEntity) -> Unit,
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
    val context = LocalContext.current
    val calendarPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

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
                .navigationBarsPadding()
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
                ruleConditionText(preview) + " · " + ruleActionText(preview),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // 动作
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorLabel(stringResource(R.string.action_label))
                val options = listOf(
                    ACTION_NAP to R.string.action_nap,
                    ACTION_PASS to R.string.rule_pass,
                    ACTION_MUTE to R.string.rule_mute,
                    ACTION_DISCARD to R.string.action_discard,
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    options.forEachIndexed { i, (value, label) ->
                        SegmentedButton(
                            selected = action == value,
                            onClick = { action = value },
                            shape = SegmentedButtonDefaults.itemShape(i, options.size),
                            label = { Text(stringResource(label), maxLines = 1) },
                        )
                    }
                }
                Text(
                    stringResource(
                        when (action) {
                            ACTION_PASS -> R.string.action_pass_desc
                            ACTION_MUTE -> R.string.action_mute_desc
                            ACTION_DISCARD -> R.string.action_discard_desc
                            else -> R.string.action_nap_desc
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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

            // 通知类型
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorLabel(stringResource(R.string.rule_categories_label))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val categoryOptions = listOf(
                        Notification.CATEGORY_MESSAGE to stringResource(R.string.cat_message),
                        Notification.CATEGORY_CALL to stringResource(R.string.cat_call),
                        Notification.CATEGORY_ALARM to stringResource(R.string.cat_alarm),
                        Notification.CATEGORY_REMINDER to stringResource(R.string.cat_reminder),
                        Notification.CATEGORY_EVENT to stringResource(R.string.cat_event),
                        Notification.CATEGORY_NAVIGATION to stringResource(R.string.cat_navigation),
                    )
                    FilterChip(
                        selected = categories.isBlank(),
                        onClick = { categories = "" },
                        label = { Text(stringResource(R.string.any)) },
                    )
                    categoryOptions.forEach { (value, label) ->
                        FilterChip(
                            selected = categories == value,
                            onClick = { categories = if (categories == value) "" else value },
                            label = { Text(label) },
                        )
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
                                    !com.notidoze.app.util.CalendarChecker.hasPermission(context)
                                ) {
                                    calendarPermLauncher.launch(Manifest.permission.READ_CALENDAR)
                                }
                            },
                            label = { Text(label) },
                        )
                    }
                }
                if (systemCondition == SYSCOND_BURST) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 5, 10).forEach { m ->
                            FilterChip(
                                selected = burstWindow == m,
                                onClick = { burstWindow = m },
                                label = { Text(stringResource(R.string.minutes_fmt, m)) },
                            )
                        }
                        FilterChip(
                            selected = burstCount == 3,
                            onClick = { burstCount = 3 },
                            label = { Text(stringResource(R.string.burst_count_fmt, 3)) },
                        )
                        FilterChip(
                            selected = burstCount == 5,
                            onClick = { burstCount = 5 },
                            label = { Text(stringResource(R.string.burst_count_fmt, 5)) },
                        )
                        FilterChip(
                            selected = burstCount == 10,
                            onClick = { burstCount = 10 },
                            label = { Text(stringResource(R.string.burst_count_fmt, 10)) },
                        )
                    }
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = windowMode == WINDOW_ALL_DAY,
                        onClick = { windowMode = WINDOW_ALL_DAY },
                        label = { Text(stringResource(R.string.window_all_day)) },
                    )
                    FilterChip(
                        selected = windowMode == WINDOW_CUSTOM,
                        onClick = { windowMode = WINDOW_CUSTOM },
                        label = { Text(stringResource(R.string.window_custom)) },
                    )
                    FilterChip(
                        selected = windowMode == WINDOW_INVERSE,
                        onClick = { windowMode = WINDOW_INVERSE },
                        label = { Text(stringResource(R.string.window_inverse)) },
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
                                label = { Text(stringResource(R.string.minutes_fmt, m)) },
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            action = action,
                            packages = packages,
                            categories = categories,
                            systemCondition = systemCondition,
                            keyword = keyword.trim(),
                            regexEnabled = regex,
                            matchScope = matchScope,
                            intervalMinutes = if (action == ACTION_NAP) interval else null,
                            windowMode = windowMode,
                            windowStartMin = if (windowMode == WINDOW_ALL_DAY) null
                            else windowStart.toInt(),
                            windowEndMin = if (windowMode == WINDOW_ALL_DAY) null
                            else windowEnd.toInt(),
                            burstWindowMin = if (systemCondition == SYSCOND_BURST) burstWindow else null,
                            burstCount = if (systemCondition == SYSCOND_BURST) burstCount else null,
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.save)) }

            if (initial.id != 0L) {
                TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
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
