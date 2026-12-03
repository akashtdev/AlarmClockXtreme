package com.sysadmindoc.alarmclock.blocking

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.sysadmindoc.alarmclock.R

/**
 * Enforces the running app block.
 *
 * It only reacts to which app's window is in front. When that is a blocked
 * app it covers the screen and goes to the home screen. While a block runs it
 * also covers Settings and uninstall screens that show this app's name, so
 * the block can't be switched off, force-stopped or uninstalled mid-way.
 * With no block running it does nothing at all. Nothing it sees is stored or
 * sent anywhere.
 */
class AppBlockAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var overlay: View? = null
    private var bootCount = -1
    private var neverBlock: Set<String> = emptySet()
    private var ownLabel: String = ""
    private var lastNotifiedBlock: ActiveAppBlock? = null

    private val ticker = object : Runnable {
        override fun run() {
            val block = AppBlockStore.checkpoint(this@AppBlockAccessibilityService, bootCount)
            if (block == null) {
                hideOverlay()
                if (lastNotifiedBlock != null) AppBlockNotifier.cancel(this@AppBlockAccessibilityService)
                lastNotifiedBlock = null
            } else {
                AppBlockNotifier.show(this@AppBlockAccessibilityService, block, enforced = true)
                lastNotifiedBlock = block
            }
            handler.postDelayed(this, TICK_MILLIS)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        bootCount = AppBlockStore.bootCount(this)
        neverBlock = AppBlockPolicy.neverBlock(this)
        ownLabel = applicationInfo.loadLabel(packageManager).toString()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        val blocked = AppBlockStore.active(this, bootCount)?.packages
        if (blocked == null) {
            hideOverlay()
            return
        }

        if (pkg in blocked && pkg !in neverBlock) {
            cover(appLabel(pkg))
            return
        }
        if (AppBlockPolicy.isGuardedPackage(pkg) && windowShowsThisApp()) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            cover(null)
        }
    }

    private fun windowShowsThisApp(): Boolean {
        if (ownLabel.isBlank()) return false
        val root = rootInActiveWindow ?: return false
        return runCatching { root.findAccessibilityNodeInfosByText(ownLabel).isNotEmpty() }
            .getOrDefault(false)
    }

    private fun appLabel(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private fun cover(blockedAppLabel: String?) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        val block = AppBlockStore.active(this, bootCount) ?: return
        val minutesLeft = ((block.remainingMillis + 59_999L) / 60_000L).toInt()
        val title = if (blockedAppLabel != null) {
            getString(R.string.app_block_overlay_title, blockedAppLabel)
        } else {
            getString(R.string.app_block_overlay_guard_title)
        }
        val body = resources.getQuantityString(R.plurals.app_block_overlay_body, minutesLeft, minutesLeft)
        showOverlay(title, body)
    }

    private fun showOverlay(title: String, body: String) {
        val existing = overlay
        if (existing != null) {
            existing.findViewWithTag<TextView>(TAG_TITLE)?.text = title
            existing.findViewWithTag<TextView>(TAG_BODY)?.text = body
            return
        }
        val wm = getSystemService(WindowManager::class.java) ?: return
        val view = buildOverlay(title, body)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        )
        if (runCatching { wm.addView(view, params) }.isSuccess) overlay = view
    }

    private fun hideOverlay() {
        val view = overlay ?: return
        overlay = null
        runCatching { getSystemService(WindowManager::class.java)?.removeView(view) }
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
    ).toInt()

    private fun buildOverlay(title: String, body: String): View =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xFF0A0A0C.toInt())
            setPadding(dp(32), dp(32), dp(32), dp(32))
            addView(TextView(context).apply {
                tag = TAG_TITLE
                text = title
                setTextColor(0xFFF5F5F7.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                tag = TAG_BODY
                text = body
                setTextColor(0xFFAEAEB2.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(28))
            })
            addView(Button(context).apply {
                text = getString(R.string.app_block_overlay_close)
                isAllCaps = false
                setOnClickListener { hideOverlay() }
            })
        }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        hideOverlay()
        super.onDestroy()
    }

    private companion object {
        const val TICK_MILLIS = 30_000L
        const val TAG_TITLE = "app_block_title"
        const val TAG_BODY = "app_block_body"
    }
}
