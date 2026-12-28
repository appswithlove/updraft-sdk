package com.appswithlove.updraft.installer

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/**
 * Runs in the new version and brings the user back. Android 10 and newer don't let the app reopen
 * itself, so there it is a notification.
 */
internal class AppUpdatedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED || !UpdateMarker(context).isJustUpdated()) return
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            notifyUpdated(context, launch)
        }
    }

    @SuppressLint("MissingPermission") // areNotificationsEnabled covers it
    private fun notifyUpdated(context: Context, launch: Intent) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(context.getString(R.string.updraft_installer_channel))
                .build(),
        )
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(context.getString(R.string.updraft_installer_updated_title))
                .setContentText(context.getString(R.string.updraft_installer_updated_text, version))
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE))
                .build(),
        )
    }

    companion object {
        private const val CHANNEL_ID = "updraft_updates"
        private const val NOTIFICATION_ID = 0x0bdf

        fun cancelNotification(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }
}
