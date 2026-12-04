package com.sysadmindoc.alarmclock.blocking

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.sysadmindoc.alarmclock.MainActivity
import com.sysadmindoc.alarmclock.R

/** The ongoing "apps blocked" notification with its countdown. */
object AppBlockNotifier {
    private const val CHANNEL_ID = "app_block"
    private const val NOTIFICATION_ID = 0x0A9B

    fun show(context: Context, block: ActiveAppBlock, enforced: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.app_block_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val count = block.packages.size
        val text = if (enforced) {
            context.resources.getQuantityString(R.plurals.app_block_notification_text, count, count)
        } else {
            context.getString(R.string.app_block_notification_not_enforced)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(context.getString(R.string.app_block_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            // Only pinned while the block is really enforced; otherwise the
            // user can swipe it away.
            .setOngoing(enforced)
            // Android removes it by itself when the countdown reaches zero,
            // even if nothing in the app is running then to cancel it.
            .setTimeoutAfter(block.remainingMillis.coerceAtLeast(1L))
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setWhen(System.currentTimeMillis() + block.remainingMillis)
            .setContentIntent(open)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    fun cancel(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }
}
