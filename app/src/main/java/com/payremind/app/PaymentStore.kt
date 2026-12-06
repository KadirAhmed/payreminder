package com.payremind.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/** Saves payments and settings on the phone (private app storage, nothing leaves the device). */
object PaymentStore {
    private const val PREFS = "payremind"
    private const val KEY_PAYMENTS = "payments"
    private const val KEY_HOUR = "remind_hour"
    private const val KEY_MINUTE = "remind_minute"
    private const val KEY_LAST_CHECK = "last_check_day"

    private fun prefs(c: Context): SharedPreferences =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context): MutableList<Payment> {
        val raw = prefs(c).getString(KEY_PAYMENTS, null) ?: return mutableListOf()
        val result = mutableListOf<Payment>()
        val arr = try {
            JSONArray(raw)
        } catch (e: Exception) {
            return result
        }
        for (i in 0 until arr.length()) {
            try {
                result.add(Payment.fromJson(arr.getJSONObject(i)))
            } catch (e: Exception) {
                // skip a damaged entry rather than losing everything
            }
        }
        return result
    }

    fun save(c: Context, list: List<Payment>) {
        val arr = JSONArray()
        for (p in list) arr.put(p.toJson())
        prefs(c).edit().putString(KEY_PAYMENTS, arr.toString()).commit()
    }

    fun get(c: Context, id: Long): Payment? = load(c).find { it.id == id }

    fun upsert(c: Context, p: Payment) {
        val list = load(c)
        val i = list.indexOfFirst { it.id == p.id }
        if (i >= 0) list[i] = p else list.add(p)
        save(c, list)
    }

    fun delete(c: Context, id: Long) {
        save(c, load(c).filter { it.id != id })
    }

    fun reminderHour(c: Context): Int = prefs(c).getInt(KEY_HOUR, 9)
    fun reminderMinute(c: Context): Int = prefs(c).getInt(KEY_MINUTE, 0)

    fun setReminderTime(c: Context, hour: Int, minute: Int) {
        prefs(c).edit().putInt(KEY_HOUR, hour).putInt(KEY_MINUTE, minute).commit()
    }

    fun lastCheckDay(c: Context): Long = prefs(c).getLong(KEY_LAST_CHECK, -1L)

    fun setLastCheckDay(c: Context, epochDay: Long) {
        prefs(c).edit().putLong(KEY_LAST_CHECK, epochDay).commit()
    }
}
