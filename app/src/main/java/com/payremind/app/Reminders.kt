package com.payremind.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Once a day (at the time chosen in the app, 9:00 by default) the app checks every payment
 * and posts a notification for anything that is overdue or inside its "remind me" window.
 */
object Reminders {
    const val CHANNEL_ID = "payment_reminders"
    const val EXTRA_PAYMENT_ID = "payment_id"
    const val EXTRA_DUE_DAY = "due_day"
    private const val ALARM_REQUEST = 100
    private const val TEST_ID = 999_999

    fun createChannel(c: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID, "Payment reminders", NotificationManager.IMPORTANCE_HIGH
        ).apply { description = "Alerts before loan, insurance and other payments are due" }
        c.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    /** Schedules the next daily check. Called on app start, after each check and after reboot. */
    fun scheduleDaily(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val now = LocalDateTime.now()
        var next = LocalDate.now().atTime(PaymentStore.reminderHour(c), PaymentStore.reminderMinute(c))
        if (!next.isAfter(now)) next = next.plusDays(1)
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(
            c, ALARM_REQUEST, Intent(c, ReminderReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** Runs today's check if it was missed (phone was off, app was killed, etc.). */
    fun runCheckIfMissed(c: Context) {
        val today = LocalDate.now()
        val time = LocalTime.of(PaymentStore.reminderHour(c), PaymentStore.reminderMinute(c))
        if (PaymentStore.lastCheckDay(c) != today.toEpochDay() && !LocalTime.now().isBefore(time)) {
            checkAndNotify(c)
        }
    }

    /** Posts notifications for overdue payments and those within their reminder window. Returns how many. */
    fun checkAndNotify(c: Context): Int {
        createChannel(c)
        val today = LocalDate.now()
        PaymentStore.setLastCheckDay(c, today.toEpochDay())
        var count = 0
        for (p in PaymentStore.load(c)) {
            if (!p.active) continue
            val days = p.daysUntilDue(today)
            if (days < 0 || days <= p.remindDaysBefore) {
                if (notifyPayment(c, p, days)) count++
            }
        }
        return count
    }

    private fun canNotify(c: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun notifyPayment(c: Context, p: Payment, days: Long): Boolean {
        if (!canNotify(c)) return false
        val nid = notificationId(p.id)

        val open = PendingIntent.getActivity(
            c, nid, Intent(c, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val paidIntent = Intent(c, MarkPaidReceiver::class.java)
            .putExtra(EXTRA_PAYMENT_ID, p.id)
            .putExtra(EXTRA_DUE_DAY, p.nextDue.toEpochDay())
        val paid = PendingIntent.getBroadcast(
            c, nid, paidIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "${p.name} · ${Fmt.money(p.amount)}"
        val text = "${Fmt.dueText(days)} (${Fmt.date(p.nextDue)})"
        val notification = NotificationCompat.Builder(c, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                if (p.notes.isBlank()) text else "$text\n${p.notes}"
            ))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(R.drawable.ic_check, "Mark as paid", paid)
            .build()
        return try {
            NotificationManagerCompat.from(c).notify(nid, notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    fun showTest(c: Context): Boolean {
        createChannel(c)
        if (!canNotify(c)) return false
        val n = NotificationCompat.Builder(c, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("PayRemind notifications are working")
            .setContentText("You'll be reminded before each payment is due.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        return try {
            NotificationManagerCompat.from(c).notify(TEST_ID, n)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    fun cancel(c: Context, paymentId: Long) {
        NotificationManagerCompat.from(c).cancel(notificationId(paymentId))
    }

    private fun notificationId(id: Long): Int = (id xor (id ushr 32)).toInt()
}
