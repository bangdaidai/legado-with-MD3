package io.legado.app.feature.scheduledtasks

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import io.legado.app.help.tasks.BackgroundVendor
import io.legado.app.help.tasks.ScheduledTaskBackgroundState
import io.legado.app.help.tasks.classifyBackgroundVendor

/** Android 后台状态读取与公开设置入口；不推断任何厂商私有自启动权限。 */
class ScheduledTaskBackgroundAccess(private val context: Context) {

    fun state(): ScheduledTaskBackgroundState {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val activity = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val exempt = runCatching { power?.isIgnoringBatteryOptimizations(context.packageName) }.getOrNull()
        val restricted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { activity?.isBackgroundRestricted }.getOrNull()
        } else null
        val vendor = classifyBackgroundVendor(Build.MANUFACTURER.orEmpty(), Build.BRAND.orEmpty())
        return ScheduledTaskBackgroundState(exempt, restricted, vendor)
    }

    fun openSettings(state: ScheduledTaskBackgroundState): Intent? {
        if (state.primaryIsBatteryRequest && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }.getOrNull()?.let { return it }
        }
        return runCatching {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }.getOrNull()
    }
}
