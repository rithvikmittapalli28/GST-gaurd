package com.billguard.app.core.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.billguard.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val channelId = "billguard_verification_channel"
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Bill Verification Results",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications for completed bill scans and GST rate checks"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun showVerificationCompletedNotification(storeName: String?, hasIssue: Boolean) {
        val title = if (hasIssue) {
            context.getString(R.string.status_possible_mismatch)
        } else {
            context.getString(R.string.status_no_issues)
        }

        val message = if (hasIssue) {
            "A possible rate mismatch or issue was detected for ${storeName ?: "scanned bill"}."
        } else {
            "GST verification completed successfully with no issues."
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        notificationManager.notify((System.currentTimeMillis() % 10000).toInt(), notification)
    }
}
