package com.payremind.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class Frequency(val label: String) {
    WEEKLY("Weekly"),
    FORTNIGHTLY("Fortnightly"),
    MONTHLY("Monthly"),
    QUARTERLY("Quarterly"),
    YEARLY("Yearly"),
    ONCE("One-off")
}

enum class Category(val label: String) {
    LOAN("Loan repayment"),
    INSURANCE("Insurance"),
    BILL("Bill / utility"),
    SUBSCRIPTION("Subscription"),
    RENT("Rent / mortgage"),
    OTHER("Other")
}

data class Payment(
    val id: Long,
    var name: String,
    var category: Category,
    var amount: Double,
    var frequency: Frequency,
    var nextDue: LocalDate,
    /** Day of month the payment is anchored to (keeps the 31st on the 31st after short months). */
    var anchorDay: Int,
    var remindDaysBefore: Int,
    var notes: String,
    var active: Boolean = true,
    /** Dates on which the payment was marked as paid, newest first. */
    val history: MutableList<LocalDate> = mutableListOf()
) {

    fun daysUntilDue(today: LocalDate = LocalDate.now()): Long =
        ChronoUnit.DAYS.between(today, nextDue)

    fun nextDateAfter(date: LocalDate): LocalDate = when (frequency) {
        Frequency.WEEKLY -> date.plusWeeks(1)
        Frequency.FORTNIGHTLY -> date.plusWeeks(2)
        Frequency.MONTHLY -> withAnchor(date.plusMonths(1))
        Frequency.QUARTERLY -> withAnchor(date.plusMonths(3))
        Frequency.YEARLY -> withAnchor(date.plusYears(1))
        Frequency.ONCE -> date
    }

    private fun withAnchor(d: LocalDate): LocalDate =
        d.withDayOfMonth(minOf(anchorDay, d.lengthOfMonth()))

    /** Records a payment and moves the due date to the next cycle. */
    fun markPaid(paidOn: LocalDate) {
        history.add(0, paidOn)
        if (frequency == Frequency.ONCE) {
            active = false
        } else {
            nextDue = nextDateAfter(nextDue)
        }
    }

    /** How many times this payment falls due between [from] and [to], inclusive. */
    fun occurrencesBetween(from: LocalDate, to: LocalDate): Int {
        if (!active) return 0
        var count = 0
        var d = nextDue
        var guard = 0
        while (!d.isAfter(to) && guard < 1000) {
            if (!d.isBefore(from)) count++
            if (frequency == Frequency.ONCE) break
            d = nextDateAfter(d)
            guard++
        }
        return count
    }

    fun toJson(): JSONObject {
        val hist = JSONArray()
        for (d in history) hist.put(d.toEpochDay())
        val o = JSONObject()
        o.put("id", id)
        o.put("name", name)
        o.put("category", category.name)
        o.put("amount", amount)
        o.put("frequency", frequency.name)
        o.put("nextDue", nextDue.toEpochDay())
        o.put("anchorDay", anchorDay)
        o.put("remind", remindDaysBefore)
        o.put("notes", notes)
        o.put("active", active)
        o.put("history", hist)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Payment {
            val hist = mutableListOf<LocalDate>()
            val arr = o.optJSONArray("history")
            if (arr != null) {
                for (i in 0 until arr.length()) hist.add(LocalDate.ofEpochDay(arr.getLong(i)))
            }
            val due = LocalDate.ofEpochDay(o.getLong("nextDue"))
            return Payment(
                id = o.getLong("id"),
                name = o.optString("name", "Payment"),
                category = runCatching { Category.valueOf(o.getString("category")) }
                    .getOrDefault(Category.OTHER),
                amount = o.optDouble("amount", 0.0),
                frequency = runCatching { Frequency.valueOf(o.getString("frequency")) }
                    .getOrDefault(Frequency.MONTHLY),
                nextDue = due,
                anchorDay = o.optInt("anchorDay", due.dayOfMonth),
                remindDaysBefore = o.optInt("remind", 2),
                notes = o.optString("notes", ""),
                active = o.optBoolean("active", true),
                history = hist
            )
        }
    }
}
