package com.sysadmindoc.alarmclock.blocking

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import com.sysadmindoc.alarmclock.R

/**
 * Uninstall protection. Android refuses to uninstall an app while it is an
 * active device admin. The admin asks for no policies at all: it can't lock,
 * wipe or watch anything. During a block the screen that switches it off is
 * covered by [AppBlockAccessibilityService]; outside one it turns off normally.
 */
class AppBlockDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getString(R.string.app_block_admin_disable_warning)
}
