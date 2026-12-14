package com.notidoze.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.data.AppSettings
import com.notidoze.app.release.ReleaseManager
import com.notidoze.app.ui.theme.notidozeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val container = (applicationContext as NotiDozeApp).container
            val settings by container.settings.settings.collectAsState(initial = AppSettings())
            notidozeTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
                val notifPermLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { }
                LaunchedEffect(Unit) {
                    // 内置规则一次性写入；旧全局关键字配置迁移；启动兜底清理历史
                    container.seedBuiltinRulesIfNeeded()
                    container.migrateLegacyKeywords()
                    container.purgeHistoryIfDue()
                    // 启动补偿：叫醒逾期项并恢复闹钟（进程被系统回收后闹钟可能已丢失）
                    ReleaseManager.onTrigger(this@MainActivity)
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                            this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                MainScreen()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 回到前台兜底重排闹钟：覆盖被系统清理、时间跳变等情况
        lifecycleScope.launch(Dispatchers.IO) {
            ReleaseManager.scheduleNext(this@MainActivity)
        }
    }
}
