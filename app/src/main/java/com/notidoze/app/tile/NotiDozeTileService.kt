package com.notidoze.app.tile

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.data.SESSION_NONE
import com.notidoze.app.data.SESSION_PAUSE
import com.notidoze.app.release.ReleaseManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 快捷磁贴：暂停打盹 1 小时 / 恢复。
 * 暂停时立即叫醒已暂存的通知，暂停期间新通知直接放行。
 * 与首页共用 ReleaseManager.applySession，保证行为一致。
 */
class NotiDozeTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var observeJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        val container = (applicationContext as NotiDozeApp).container
        observeJob = scope.launch {
            container.settings.settings.collect { render(it) }
        }
        // 冷启动补偿：磁贴首次展开时进程常是刚拉起的，顺带叫醒逾期项并重排闹钟
        scope.launch(Dispatchers.IO) {
            ReleaseManager.onTrigger(applicationContext)
        }
    }

    override fun onStopListening() {
        observeJob?.cancel()
        observeJob = null
        super.onStopListening()
    }

    override fun onClick() {
        val container = (applicationContext as NotiDozeApp).container
        val appContext = applicationContext
        scope.launch(Dispatchers.IO) {
            val settings = container.settings.current()
            val now = System.currentTimeMillis()
            val paused = settings.sessionMode == SESSION_PAUSE && settings.sessionUntil > now
            if (paused) {
                ReleaseManager.applySession(appContext, SESSION_NONE, 0L)
            } else {
                ReleaseManager.applySession(appContext, SESSION_PAUSE, now + 60 * 60_000L)
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun render(settings: com.notidoze.app.data.AppSettings) {
        val tile = qsTile ?: return
        val paused = settings.sessionMode == SESSION_PAUSE &&
            settings.sessionUntil > System.currentTimeMillis()
        tile.state = if (paused) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        // 磁贴标题直接体现状态：API 26–28 没有 subtitle，也能区分「打盹中 / 已暂停」
        tile.label = getString(
            if (paused) com.notidoze.app.R.string.tile_label_paused
            else com.notidoze.app.R.string.tile_label_napping
        )
        // Tile.setSubtitle 是 API 29 才有的方法，minSdk 26 必须守卫
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = if (paused) {
                getString(com.notidoze.app.R.string.tile_paused)
            } else {
                getString(com.notidoze.app.R.string.tile_pause_hint)
            }
        }
        tile.updateTile()
    }
}
