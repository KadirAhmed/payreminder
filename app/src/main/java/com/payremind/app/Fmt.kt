package com.payremind.app

import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object Fmt {
    private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy")

    fun date(d: LocalDate): String = d.format(dateFormat)

    fun money(amount: Double): String = NumberFormat.getCurrencyInstance().format(amount)

    fun dueText(days: Long): String = when {
        days < -1L -> "Overdue by ${-days} days"
        days == -1L -> "Overdue by 1 day"
        days == 0L -> "Due today"
        days == 1L -> "Due tomorrow"
        else -> "Due in $days days"
    }

    fun remindLabel(days: Int): String = when (days) {
        0 -> "On the due date"
        1 -> "1 day before"
        else -> "$days days before"
    }
}
