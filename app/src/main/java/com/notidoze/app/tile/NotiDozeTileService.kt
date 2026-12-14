package com.notidoze.app.tile

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.data.SESSION_NONE
import com.notidoze.app.data.SESSION_PAUSE
import com.notidoze.app.release.PlaceholderNotifier
import com.notidoze.app.release.ReleaseManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 快捷磁贴：暂停打盹 1 小时 / 恢复。
 * 暂停时立即叫醒已暂存的通知，暂停期间新通知直接放行。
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
                container.settings.clearSession()
            } else {
                container.settings.setSession(SESSION_PAUSE, now + 60 * 60_000L)
                val dao = container.database.digestDao()
                val ids = dao.pendingFlow().first().map { it.id }
                ReleaseManager.releaseNow(appContext, ids)
            }
            PlaceholderNotifier.update(appContext)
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
        tile.label = getString(com.notidoze.app.R.string.tile_label)
        tile.subtitle = if (paused) {
            getString(com.notidoze.app.R.string.tile_paused)
        } else {
            getString(com.notidoze.app.R.string.tile_pause_hint)
        }
        tile.updateTile()
    }
}
