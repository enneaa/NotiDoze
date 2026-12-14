package com.notidoze.app.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import android.widget.Toast
import com.notidoze.app.NotiDozeApp
import com.notidoze.app.R
import java.util.Locale

/** 应用列表条目（规则编辑 / 排除应用选择器共用） */
data class AppEntry(val pkg: String, val label: String)

object AppUtils {

    private val labelCache = LruCache<String, String>(256)

    fun appLabel(context: Context, pkg: String): String {
        labelCache.get(pkg)?.let { return it }
        val label = try {
            context.packageManager.getApplicationLabel(
                context.packageManager.getApplicationInfo(pkg, 0)
            ).toString()
        } catch (e: Exception) {
            pkg
        }
        labelCache.put(pkg, label)
        return label
    }

    fun appIconBitmap(context: Context, pkg: String, sizePx: Int = 128): Bitmap? {
        return try {
            val d = context.packageManager.getApplicationIcon(pkg)
            drawableToBitmap(d, sizePx)
        } catch (e: Exception) {
            null
        }
    }

    fun drawableToBitmap(d: android.graphics.drawable.Drawable, sizePx: Int): Bitmap? {
        if (d is BitmapDrawable) return d.bitmap
        return try {
            val w = if (d.intrinsicWidth > 0) d.intrinsicWidth else sizePx
            val h = if (d.intrinsicHeight > 0) d.intrinsicHeight else sizePx
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            d.setBounds(0, 0, canvas.width, canvas.height)
            d.draw(canvas)
            bmp
        } catch (e: Exception) {
            null
        }
    }

    fun launchIntent(context: Context, pkg: String): Intent? =
        context.packageManager.getLaunchIntentForPackage(pkg)

    /**
     * 打开一条消息：优先触发原通知的 contentIntent（直达会话），
     * 进程重启后缓存失效则回退为启动对应应用。
     */
    fun openNotification(context: Context, key: String, pkg: String) {
        val pi = (context.applicationContext as? NotiDozeApp)
            ?.container?.intentCache?.get(key)
        if (pi != null) {
            try {
                pi.send()
                return
            } catch (_: Exception) {
            }
        }
        val intent = launchIntent(context, pkg)
        val ok = if (intent == null) {
            false
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        }
        if (!ok) {
            Toast.makeText(context, R.string.open_failed, Toast.LENGTH_SHORT).show()
        }
    }

    fun notificationListenerSettings(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    /** 精确闹钟授权页；ROM 未提供该页面时回退到应用详情页 */
    fun exactAlarmSettings(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < 31) return null
        val intent = Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:${context.packageName}"),
        )
        val resolves = try {
            intent.resolveActivity(context.packageManager) != null
        } catch (_: Exception) {
            false
        }
        return if (resolves) intent else appDetailsSettings(context.packageName)
    }

    fun batteryOptimizationIntent(context: Context): Intent {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        )
        val resolves = try {
            intent.resolveActivity(context.packageManager) != null
        } catch (_: Exception) {
            false
        }
        return if (resolves) intent else Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    }

    fun appDetailsSettings(pkg: String): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))

    /** 可启动的应用列表（按名称排序，排除自身） */
    fun loadLaunchableApps(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, 0)
            .mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                AppEntry(pkg, ri.loadLabel(pm)?.toString() ?: pkg)
            }
            .filter { it.pkg != context.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }

    /** 厂商展示名（用于电池优化引导文案），识别不出返回 null */
    fun vendorNameRes(): Int? {
        val m = Build.MANUFACTURER.lowercase()
        return when {
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> R.string.vendor_xiaomi
            m.contains("huawei") -> R.string.vendor_huawei
            m.contains("honor") -> R.string.vendor_honor
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") -> R.string.vendor_oppo
            m.contains("vivo") || m.contains("iqoo") -> R.string.vendor_vivo
            m.contains("samsung") -> R.string.vendor_samsung
            m.contains("meizu") -> R.string.vendor_meizu
            else -> null
        }
    }

    /** 厂商电池/自启动管理页，逐个候选组件尝试，找不到则回退系统电池优化设置 */
    fun vendorBatteryIntent(context: Context): Intent {
        val m = Build.MANUFACTURER.lowercase()
        val candidates: List<ComponentName> = when {
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> listOf(
                ComponentName("com.miui.securitycenter", "com.miui.powerkeeper.PowerKeeperActivity"),
                ComponentName("com.miui.securitycenter", "com.miui.perfdomain.FunctionActivity"),
            )
            m.contains("huawei") -> listOf(
                ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
            )
            m.contains("honor") -> listOf(
                ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            )
            m.contains("oppo") || m.contains("realme") || m.contains("oneplus") -> listOf(
                ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            )
            m.contains("vivo") || m.contains("iqoo") -> listOf(
                ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            )
            m.contains("samsung") -> listOf(
                ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            )
            m.contains("meizu") -> listOf(
                ComponentName("com.meizu.safe", "com.meizu.safe.powerui.PowerAppPermissionActivity"),
            )
            else -> emptyList()
        }
        for (cn in candidates) {
            try {
                val intent = Intent().setComponent(cn)
                if (context.packageManager.resolveActivity(intent, 0) != null) return intent
            } catch (_: Exception) {
            }
        }
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    }
}
