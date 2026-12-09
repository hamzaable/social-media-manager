package com.mediamanager.summary

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mediamanager.R
import com.mediamanager.ui.MainActivity

class Notifier(private val context: Context) {

    fun createChannels() {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_POSTING, context.getString(R.string.channel_posting), NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CH_SUMMARY, context.getString(R.string.channel_summary), NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CH_PROBLEMS, context.getString(R.string.channel_problems), NotificationManager.IMPORTANCE_HIGH),
            )
        )
    }

    fun postingNotification(text: String) =
        NotificationCompat.Builder(context, CH_POSTING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .build()

    fun problem(title: String, text: String) = post(CH_PROBLEMS, title, text, MainActivity.ROUTE_HOME, title.hashCode())

    fun summary(title: String, text: String) = post(CH_SUMMARY, title, text, MainActivity.ROUTE_SUMMARY, ID_SUMMARY)

    private fun post(channel: String, title: String, text: String, route: String, id: Int) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_ROUTE, route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, n)
    }

    companion object {
        const val CH_POSTING = "posting"
        const val CH_SUMMARY = "summary"
        const val CH_PROBLEMS = "problems"
        const val ID_POSTING = 1
        private const val ID_SUMMARY = 2
    }
}
