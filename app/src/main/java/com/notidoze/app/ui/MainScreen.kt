package com.notidoze.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.notidoze.app.R
import com.notidoze.app.data.AppSummary

/**
 * 单页结构：打盹消息 → 消息应用 → 快捷操作 → 规则 → 高级设置。
 * 应用详情作为唯一的下钻页面。
 */
@Composable
fun MainScreen() {
    var openApp by remember { mutableStateOf<AppSummary?>(null) }
    var openAll by remember { mutableStateOf(false) }

    if (openAll) {
        AppMessagesView(summary = null, onBack = { openAll = false })
        return
    }

    val current = openApp
    if (current != null) {
        AppMessagesView(summary = current, onBack = { openApp = null })
        return
    }

    ScreenScaffold(title = stringResource(R.string.app_name)) { pad ->
        HomeScreen(
            onOpenApp = { openApp = it },
            onOpenAll = { openAll = true },
            modifier = Modifier.padding(pad),
        )
    }
}

/** 统一的原生顶栏骨架 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    actions: @Composable RowScope.() -> Unit = {},
    fab: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        floatingActionButton = fab,
        content = content,
    )
}
