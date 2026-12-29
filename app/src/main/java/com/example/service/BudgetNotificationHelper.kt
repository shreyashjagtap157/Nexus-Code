package com.example.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Manages the Android system notification channel and alert posting for
 * pre-run expensive task warnings and live budget threshold crossings.
 */
object BudgetNotificationHelper {

    const val CHANNEL_ID = "anvil_budget_alerts"
    private const val PRE_RUN_NOTIFICATION_ID = 4201
    private const val TEST_NOTIFICATION_ID = 4202

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.notification_channel_budget),
                        NotificationManager.IMPORTANCE_HIGH
                    ).apply {
                        description = context.getString(R.string.notification_channel_budget_desc)
                        enableVibration(true)
                    }
                )
            }
        }
    }

    fun postPreRunWarning(
        context: Context,
        title: String,
        message: String,
        isCritical: Boolean
    ): Boolean = postInternal(
        context = context,
        notificationId = PRE_RUN_NOTIFICATION_ID,
        title = title,
        message = message,
        isCritical = isCritical,
        includeStopAction = false
    )

    fun postRuntimeThresholdAlert(
        context: Context,
        sessionId: String,
        title: String,
        message: String,
        isCritical: Boolean
    ): Boolean = postInternal(
        context = context,
        notificationId = 4300 + (sessionId.hashCode() and 0x0FFF),
        title = title,
        message = message,
        isCritical = isCritical,
        includeStopAction = true
    )

    fun postTestNotification(context: Context): Boolean = postInternal(
        context = context,
        notificationId = TEST_NOTIFICATION_ID,
        title = "Anvil Budget Alert Test",
        message = "Budget threshold notifications are active and will warn before or during expensive runs.",
        isCritical = false,
        includeStopAction = false
    )

    private fun postInternal(
        context: Context,
        notificationId: Int,
        title: String,
        message: String,
        isCritical: Boolean,
        includeStopAction: Boolean
    ): Boolean {
        if (!hasNotificationPermission(context)) return false
        return runCatching {
            ensureChannel(context)
            val nm = context.getSystemService(NotificationManager::class.java) ?: return false
            val openIntent = PendingIntent.getActivity(
                context,
                notificationId,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_anvil_clean)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(if (isCritical) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setAutoCancel(true)
                .setContentIntent(openIntent)

            if (includeStopAction) {
                val stopIntent = PendingIntent.getService(
                    context,
                    notificationId + 10_000,
                    Intent(context, AgentForegroundService::class.java).apply {
                        action = AgentForegroundService.ACTION_STOP
                    },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                builder.addAction(0, context.getString(R.string.action_stop), stopIntent)
            }

            nm.notify(notificationId, builder.build())
            true
        }.getOrDefault(false)
    }
}
