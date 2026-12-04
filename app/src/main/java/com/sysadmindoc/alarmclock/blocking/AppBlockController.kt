package com.sysadmindoc.alarmclock.blocking

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.provider.Settings

/** Entry points the rest of the app uses. */
object AppBlockController {
    /** Starts the dismissed alarm's block, if it has one. Never for a test run. */
    fun onAlarmDismissed(context: Context, alarmId: Long) {
        val config = AppBlockStore.config(context, alarmId)
        if (!config.isUsable) return
        val allowed = config.packages - AppBlockPolicy.neverBlock(context)
        if (allowed.isEmpty()) return
        AppBlockStore.start(context, allowed, config.minutes)
        AppBlockStore.active(context)?.let { block ->
            AppBlockNotifier.show(context, block, enforced = isAccessibilityEnabled(context))
        }
    }

    /** Re-anchors any running block after reboot and restores its notification. */
    fun onBootCompleted(context: Context) {
        val block = AppBlockStore.checkpoint(context) ?: return
        AppBlockNotifier.show(context, block, enforced = isAccessibilityEnabled(context))
    }

    /** Removes a leftover notification when no block is running any more. */
    fun clearStaleNotification(context: Context) {
        if (AppBlockStore.active(context) == null) AppBlockNotifier.cancel(context)
    }

    fun isAccessibilityEnabled(context: Context): Boolean {
        val expected = ComponentName(context, AppBlockAccessibilityService::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == expected
        }
    }

    fun adminComponent(context: Context): ComponentName =
        ComponentName(context, AppBlockDeviceAdminReceiver::class.java)

    fun isDeviceAdminActive(context: Context): Boolean {
        val dpm = context.getSystemService(DevicePolicyManager::class.java) ?: return false
        return dpm.isAdminActive(adminComponent(context))
    }
}
