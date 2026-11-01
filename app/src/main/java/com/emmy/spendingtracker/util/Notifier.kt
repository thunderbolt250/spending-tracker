package com.emmy.spendingtracker.util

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
import com.emmy.spendingtracker.MainActivity
import com.emmy.spendingtracker.R
import com.emmy.spendingtracker.data.TransactionEntity
import com.emmy.spendingtracker.data.isIncome
import com.emmy.spendingtracker.data.total

object Notifier {
    private const val CHANNEL = "captures"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, "Captured transactions", NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = "Shown when an M-Money payment or received money is recorded automatically"
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun captured(context: Context, tx: TransactionEntity) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) return
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${if (tx.isIncome) "Income" else "Expense"} recorded: ${Fmt.money(tx.total)}")
            .setContentText("${tx.title} • tap to review or change the category")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(tx.smsKey.hashCode(), n)
        } catch (_: SecurityException) {
        }
    }
}
