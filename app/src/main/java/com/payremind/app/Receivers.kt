package com.payremind.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDate

/** Fired by the daily alarm. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.checkAndNotify(context)
        Reminders.scheduleDaily(context)
    }
}

/** "Mark as paid" button on a notification. */
class MarkPaidReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(Reminders.EXTRA_PAYMENT_ID, -1L)
        val dueDay = intent.getLongExtra(Reminders.EXTRA_DUE_DAY, Long.MIN_VALUE)
        Reminders.cancel(context, id)
        val p = PaymentStore.get(context, id) ?: return
        // Ignore stale notifications (e.g. already marked paid inside the app).
        if (!p.active || p.nextDue.toEpochDay() != dueDay) return
        p.markPaid(LocalDate.now())
        PaymentStore.upsert(context, p)
    }
}

/** Alarms are cleared when the phone restarts, so set them up again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.createChannel(context)
        Reminders.scheduleDaily(context)
        Reminders.runCheckIfMissed(context)
    }
}
