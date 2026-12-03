package com.sysadmindoc.alarmclock.blocking

import android.accessibilityservice.AccessibilityService
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.sysadmindoc.alarmclock.R
import java.util.Locale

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

    private val countdownTicker = object : Runnable {
        override fun run() {
            val currentOverlay = overlay ?: return
            val block = AppBlockStore.active(this@AppBlockAccessibilityService, bootCount)
            if (block == null) {
                hideOverlay()
                AppBlockNotifier.cancel(this@AppBlockAccessibilityService)
                lastNotifiedBlock = null
                return
            }
            currentOverlay.findViewWithTag<TextView>(TAG_COUNTDOWN)?.text =
                formatCountdown(block.remainingMillis)
            handler.postDelayed(this, COUNTDOWN_TICK_MILLIS)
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
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) return

        val pkg = event.packageName?.toString()
        if (pkg == packageName) {
            // If an alarm rings or the user opens our own Activity, never trap them under our overlay.
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                event.className?.toString()?.contains("Activity") == true
            ) {
                hideOverlay()
            }
            return
        }

        val blocked = AppBlockStore.active(this, bootCount)?.packages
        if (blocked == null) {
            hideOverlay()
            return
        }

        val blockedPkg = when {
            pkg != null && pkg in blocked && pkg !in neverBlock -> pkg
            else -> findVisibleBlockedWindow(blocked)
        }
        if (blockedPkg != null) {
            cover(blockedPkg)
            return
        }

        if (pkg != null && AppBlockPolicy.isGuardedPackage(pkg) && windowShowsThisApp()) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            cover(null)
        }
    }

    private fun findVisibleBlockedWindow(blocked: Set<String>): String? {
        val visibleWindows = runCatching { windows }.getOrNull() ?: return null
        for (window in visibleWindows) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val pkg = runCatching { window.root?.packageName?.toString() }.getOrNull() ?: continue
            if (pkg != packageName && pkg in blocked && pkg !in neverBlock) {
                return pkg
            }
        }
        return null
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

    private fun appIcon(pkg: String?): Drawable? = runCatching {
        packageManager.getApplicationIcon(pkg ?: packageName)
    }.getOrNull() ?: runCatching {
        packageManager.getApplicationIcon(packageName)
    }.getOrNull()

    private fun cover(blockedPackage: String?) {
        performGlobalAction(GLOBAL_ACTION_HOME)
        val block = AppBlockStore.active(this, bootCount) ?: return
        val title = if (blockedPackage != null) {
            getString(R.string.app_block_overlay_title, appLabel(blockedPackage))
        } else {
            getString(R.string.app_block_overlay_guard_title)
        }
        val subtitle = if (blockedPackage != null) {
            getString(R.string.app_block_overlay_subtitle)
        } else {
            getString(R.string.app_block_overlay_guard_subtitle)
        }
        showOverlay(
            icon = appIcon(blockedPackage),
            title = title,
            countdown = formatCountdown(block.remainingMillis),
            subtitle = subtitle
        )
    }

    private fun showOverlay(
        icon: Drawable?,
        title: String,
        countdown: String,
        subtitle: String
    ) {
        val existing = overlay
        if (existing != null) {
            existing.findViewWithTag<ImageView>(TAG_ICON)?.setImageDrawable(icon)
            existing.findViewWithTag<TextView>(TAG_TITLE)?.text = title
            existing.findViewWithTag<TextView>(TAG_COUNTDOWN)?.text = countdown
            existing.findViewWithTag<TextView>(TAG_BODY)?.text = subtitle
            return
        }
        val wm = getSystemService(WindowManager::class.java) ?: return
        val view = buildOverlay(icon, title, countdown, subtitle)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE
        )
        if (runCatching { wm.addView(view, params) }.isSuccess) {
            overlay = view
            handler.removeCallbacks(countdownTicker)
            handler.postDelayed(countdownTicker, COUNTDOWN_TICK_MILLIS)
        }
    }

    private fun hideOverlay() {
        handler.removeCallbacks(countdownTicker)
        val view = overlay ?: return
        overlay = null
        runCatching { getSystemService(WindowManager::class.java)?.removeView(view) }
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics
    ).toInt()

    private fun buildOverlay(
        icon: Drawable?,
        title: String,
        countdown: String,
        subtitle: String
    ): View = FrameLayout(this).apply {
        setBackgroundColor(COLOR_BG)
        setPadding(dp(24), dp(32), dp(24), dp(32))
        isFocusableInTouchMode = true
        requestFocus()
        setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                hideOverlay()
                true
            } else {
                false
            }
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(28), dp(24), dp(24))
            background = GradientDrawable().apply {
                setColor(COLOR_CARD)
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), COLOR_BORDER)
            }

            // Status pill badge
            addView(TextView(context).apply {
                text = getString(R.string.app_block_overlay_badge)
                setTextColor(COLOR_ACCENT)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(14), dp(6), dp(14), dp(6))
                background = GradientDrawable().apply {
                    setColor(COLOR_PILL_BG)
                    cornerRadius = dp(999).toFloat()
                }
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))

            // Blocked app icon
            addView(ImageView(context).apply {
                tag = TAG_ICON
                setImageDrawable(icon)
                scaleType = ImageView.ScaleType.CENTER_CROP
                clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, dp(18).toFloat())
                    }
                }
            }, LinearLayout.LayoutParams(dp(72), dp(72)).apply {
                topMargin = dp(20)
                bottomMargin = dp(16)
            })

            // Title
            addView(TextView(context).apply {
                tag = TAG_TITLE
                text = title
                setTextColor(COLOR_TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))

            // Subtitle
            addView(TextView(context).apply {
                tag = TAG_BODY
                text = subtitle
                setTextColor(COLOR_TEXT_SECONDARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            })

            // Countdown box
            val countdownBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(20), dp(16), dp(20), dp(16))
                background = GradientDrawable().apply {
                    setColor(COLOR_SURFACE_LIGHT)
                    cornerRadius = dp(16).toFloat()
                }

                addView(TextView(context).apply {
                    text = getString(R.string.app_block_overlay_time_left)
                    setTextColor(COLOR_TEXT_MUTED)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                })

                addView(TextView(context).apply {
                    tag = TAG_COUNTDOWN
                    text = countdown
                    setTextColor(COLOR_TEXT_PRIMARY)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 40f)
                    typeface = Typeface.DEFAULT_BOLD
                    fontFeatureSettings = "tnum"
                    gravity = Gravity.CENTER
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dp(4)
                })
            }
            addView(countdownBox, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(20)
                bottomMargin = dp(24)
            })

            // Back to Home button
            addView(Button(context).apply {
                text = getString(R.string.app_block_overlay_close)
                isAllCaps = false
                setTextColor(COLOR_TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.DEFAULT_BOLD
                minimumHeight = dp(48)
                setPadding(dp(24), dp(12), dp(24), dp(12))
                background = GradientDrawable().apply {
                    setColor(COLOR_SURFACE_LIGHT)
                    cornerRadius = dp(999).toFloat()
                    setStroke(dp(1), COLOR_BORDER_STRONG)
                }
                setOnClickListener {
                    performGlobalAction(GLOBAL_ACTION_HOME)
                    hideOverlay()
                }
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }

        val maxCardWidth = dp(360).coerceAtMost(resources.displayMetrics.widthPixels - dp(48))
        addView(card, FrameLayout.LayoutParams(
            maxCardWidth,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        handler.removeCallbacks(countdownTicker)
        hideOverlay()
        super.onDestroy()
    }

    private companion object {
        const val TICK_MILLIS = 30_000L
        const val COUNTDOWN_TICK_MILLIS = 1_000L

        const val TAG_ICON = "app_block_icon"
        const val TAG_TITLE = "app_block_title"
        const val TAG_BODY = "app_block_body"
        const val TAG_COUNTDOWN = "app_block_countdown"

        const val COLOR_BG = 0xFF0A0A0C.toInt()
        const val COLOR_CARD = 0xFF1C1C1E.toInt()
        const val COLOR_SURFACE_LIGHT = 0xFF2C2C2E.toInt()
        const val COLOR_PILL_BG = 0x26409CFF
        const val COLOR_ACCENT = 0xFF409CFF.toInt()
        const val COLOR_TEXT_PRIMARY = 0xFFF5F5F7.toInt()
        const val COLOR_TEXT_SECONDARY = 0xFFAEAEB2.toInt()
        const val COLOR_TEXT_MUTED = 0xFF98989F.toInt()
        const val COLOR_BORDER = 0x1AFFFFFF
        const val COLOR_BORDER_STRONG = 0x33FFFFFF

        fun formatCountdown(remainingMillis: Long): String {
            val totalSeconds = ((remainingMillis + 999L) / 1000L).coerceAtLeast(0L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }
    }
}
