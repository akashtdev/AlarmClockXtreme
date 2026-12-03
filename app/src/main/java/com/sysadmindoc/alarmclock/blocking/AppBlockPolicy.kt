package com.sysadmindoc.alarmclock.blocking

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager

/**
 * Which packages a block may never touch, and which screens it guards.
 */
object AppBlockPolicy {
    /** Calling for help always works, and the phone stays usable. */
    private val ALWAYS_ALLOWED = setOf(
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.emergency",
        "com.google.android.dialer",
        "com.android.dialer",
        "com.samsung.android.dialer",
        "com.android.systemui",
        "com.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller"
    )

    /**
     * Screens that could switch the block off or remove the app: Settings
     * (App info, Accessibility, device admin) and the package installer's
     * uninstall prompt. They are only guarded while a block runs, and only
     * when they show this app's name.
     */
    private val GUARDED_PACKAGES = setOf(
        "com.android.settings",
        "com.samsung.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.securitycenter",
        "com.coloros.safecenter",
        "com.oplus.safecenter"
    )

    fun neverBlock(context: Context): Set<String> {
        val pm = context.packageManager
        val dialer = runCatching {
            (context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager)?.defaultDialerPackage
        }.getOrNull()
        val launcher = runCatching {
            pm.resolveActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DEFAULT_ONLY
            )?.activityInfo?.packageName
        }.getOrNull()
        return ALWAYS_ALLOWED + setOfNotNull(context.packageName, dialer, launcher)
    }

    fun isGuardedPackage(packageName: String): Boolean =
        packageName in GUARDED_PACKAGES || packageName.endsWith(".settings")
}
