package com.payremind.app

import android.content.Context
import android.net.Uri
import java.time.LocalDate

/** Saves rows read from a spreadsheet as payments. */
object ExcelImport {

    class Summary(val added: Int, val updated: Int, val movedForward: Int)

    /** Reads and parses the file. Runs on a background thread. */
    fun read(context: Context, uri: Uri): ImportParser.Result {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Couldn't open the file")
        val rows = input.use { SpreadsheetReader.read(it) }
        return ImportParser.parse(rows)
    }

    /**
     * Adds the payments. A payment whose name already exists in the app is updated instead of
     * duplicated (its payment history is kept). Repeating payments with a due date in the past
     * are moved forward to their next upcoming date.
     */
    fun apply(context: Context, result: ImportParser.Result): Summary {
        val today = LocalDate.now()
        val list = PaymentStore.load(context)
        var added = 0
        var updated = 0
        var moved = 0
        var idSeed = System.currentTimeMillis()

        for (row in result.rows) {
            val frequency = runCatching { Frequency.valueOf(row.frequency) }.getOrDefault(Frequency.MONTHLY)
            val category = runCatching { Category.valueOf(row.category) }.getOrDefault(Category.OTHER)
            val due = LocalDate.ofEpochDay(row.dueEpochDay)

            val match = list.firstOrNull { it.name.trim().equals(row.name.trim(), ignoreCase = true) }
            val payment = Payment(
                id = match?.id ?: idSeed++,
                name = row.name,
                category = category,
                amount = row.amount,
                frequency = frequency,
                nextDue = due,
                anchorDay = due.dayOfMonth,
                remindDaysBefore = row.remindDays,
                notes = row.notes ?: "",
                active = true,
                history = match?.history ?: mutableListOf()
            )

            if (frequency != Frequency.ONCE && payment.nextDue.isBefore(today)) {
                var guard = 0
                while (payment.nextDue.isBefore(today) && guard < 2000) {
                    payment.nextDue = payment.nextDateAfter(payment.nextDue)
                    guard++
                }
                moved++
            }

            if (match != null) {
                list[list.indexOf(match)] = payment
                updated++
            } else {
                list.add(payment)
                added++
            }
            Reminders.cancel(context, payment.id)
        }
        PaymentStore.save(context, list)
        return Summary(added, updated, moved)
    }

    fun preview(result: ImportParser.Result): String {
        val sb = StringBuilder()
        if (result.rows.isNotEmpty()) {
            sb.append("Found ${result.rows.size} payment(s):\n")
            for (r in result.rows.take(25)) {
                val freq = runCatching { Frequency.valueOf(r.frequency).label }.getOrDefault(r.frequency)
                sb.append("• ${r.name} – ${Fmt.money(r.amount)} – $freq – ${Fmt.date(LocalDate.ofEpochDay(r.dueEpochDay))}\n")
            }
            if (result.rows.size > 25) sb.append("…and ${result.rows.size - 25} more\n")
            sb.append("\nPayments with the same name as one already in the app will be updated. ")
            sb.append("Repeating payments dated in the past move to their next upcoming date.\n")
        }
        if (result.problems.isNotEmpty()) {
            sb.append("\nNotes:\n")
            for (p in result.problems.take(15)) sb.append("• $p\n")
            if (result.problems.size > 15) sb.append("…and ${result.problems.size - 15} more\n")
        }
        return sb.toString().trim()
    }
}
