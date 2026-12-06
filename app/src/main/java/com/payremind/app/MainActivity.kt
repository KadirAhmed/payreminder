package com.payremind.app

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: PaymentAdapter
    private lateinit var emptyView: TextView
    private lateinit var overdueText: TextView
    private lateinit var weekText: TextView
    private lateinit var monthText: TextView
    private lateinit var reminderTimeText: TextView

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                Toast.makeText(
                    this,
                    "Notifications are off — enable them in Settings to get payment reminders",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

    private val importPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importFrom(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        emptyView = findViewById(R.id.emptyView)
        overdueText = findViewById(R.id.overdueText)
        weekText = findViewById(R.id.weekText)
        monthText = findViewById(R.id.monthText)
        reminderTimeText = findViewById(R.id.reminderTimeText)

        adapter = PaymentAdapter(
            onClick = { p -> openEditor(p.id) },
            onPaid = { p -> markPaid(p) }
        )
        val recycler = findViewById<RecyclerView>(R.id.recycler)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        findViewById<FloatingActionButton>(R.id.fab).setOnClickListener { openEditor(null) }

        Reminders.createChannel(this)
        Reminders.scheduleDaily(this)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        if (savedInstanceState == null) handleIncoming(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
    }

    /** A spreadsheet opened with or shared to PayRemind from another app. */
    private fun handleIncoming(intent: Intent?) {
        if (intent == null) return
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
        if (uri != null) {
            intent.action = Intent.ACTION_MAIN // don't import again on rotation
            importFrom(uri)
        }
    }

    private fun importFrom(uri: Uri) {
        Toast.makeText(this, "Reading spreadsheet…", Toast.LENGTH_SHORT).show()
        Thread {
            val outcome: Result<ImportParser.Result> = runCatching { ExcelImport.read(applicationContext, uri) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                outcome.fold(
                    onSuccess = { showImportPreview(it) },
                    onFailure = { e ->
                        val msg = if (e is SpreadsheetReader.UnsupportedFormatException) {
                            e.message ?: "Unsupported file"
                        } else {
                            "Couldn't read this file. Make sure it's an Excel (.xlsx) or CSV file.\n\n(${e.message})"
                        }
                        AlertDialog.Builder(this)
                            .setTitle("Import failed")
                            .setMessage(msg)
                            .setPositiveButton("OK", null)
                            .show()
                    }
                )
            }
        }.start()
    }

    private fun showImportPreview(result: ImportParser.Result) {
        val builder = AlertDialog.Builder(this)
            .setMessage(ExcelImport.preview(result))
        if (result.rows.isEmpty()) {
            builder.setTitle("No payments found")
                .setPositiveButton("OK", null)
        } else {
            builder.setTitle("Import payments?")
                .setPositiveButton("Import") { _, _ ->
                    val s = ExcelImport.apply(this, result)
                    refresh()
                    Reminders.scheduleDaily(this)
                    val notified = Reminders.checkAndNotify(this)
                    val parts = mutableListOf<String>()
                    if (s.added > 0) parts.add("${s.added} added")
                    if (s.updated > 0) parts.add("${s.updated} updated")
                    var msg = "Imported: ${parts.joinToString(", ")}. Reminders are set."
                    if (s.movedForward > 0) msg += " ${s.movedForward} past date(s) moved to the next due date."
                    if (notified > 0) msg += " $notified due soon."
                    Snackbar.make(findViewById<View>(R.id.root), msg, Snackbar.LENGTH_LONG).show()
                }
                .setNegativeButton("Cancel", null)
        }
        builder.show()
    }

    override fun onResume() {
        super.onResume()
        refresh()
        Reminders.runCheckIfMissed(this)
    }

    private fun openEditor(id: Long?) {
        val i = Intent(this, EditPaymentActivity::class.java)
        if (id != null) i.putExtra(Reminders.EXTRA_PAYMENT_ID, id)
        startActivity(i)
    }

    private fun refresh() {
        val today = LocalDate.now()
        val active = PaymentStore.load(this).filter { it.active }.sortedBy { it.nextDue }
        adapter.submit(active)
        emptyView.visibility = if (active.isEmpty()) View.VISIBLE else View.GONE

        val overdue = active.filter { it.daysUntilDue(today) < 0 }
        if (overdue.isEmpty()) {
            overdueText.visibility = View.GONE
        } else {
            overdueText.visibility = View.VISIBLE
            overdueText.text = "Overdue: ${overdue.size} · ${Fmt.money(overdue.sumOf { it.amount })}"
        }

        val weekEnd = today.plusDays(6)
        val monthEnd = today.plusDays(29)
        var weekTotal = 0.0
        var weekCount = 0
        var monthTotal = 0.0
        var monthCount = 0
        for (p in active) {
            val w = p.occurrencesBetween(today, weekEnd)
            val m = p.occurrencesBetween(today, monthEnd)
            weekTotal += w * p.amount
            weekCount += w
            monthTotal += m * p.amount
            monthCount += m
        }
        weekText.text = "Next 7 days: ${Fmt.money(weekTotal)} ($weekCount)"
        monthText.text = "Next 30 days: ${Fmt.money(monthTotal)} ($monthCount)"

        val t = LocalTime.of(PaymentStore.reminderHour(this), PaymentStore.reminderMinute(this))
        val pattern = if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm a"
        reminderTimeText.text = "Daily reminder check at ${t.format(DateTimeFormatter.ofPattern(pattern))}"
    }

    private fun markPaid(p: Payment) {
        val backup = p.toJson()
        p.markPaid(LocalDate.now())
        PaymentStore.upsert(this, p)
        Reminders.cancel(this, p.id)
        refresh()
        val msg = if (p.active) {
            "${p.name} paid · next due ${Fmt.date(p.nextDue)}"
        } else {
            "${p.name} paid"
        }
        Snackbar.make(findViewById<View>(R.id.root), msg, Snackbar.LENGTH_LONG)
            .setAction("Undo") {
                PaymentStore.upsert(this, Payment.fromJson(backup))
                refresh()
            }
            .show()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_import -> {
                importPicker.launch(
                    arrayOf(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "application/vnd.ms-excel",
                        "text/csv",
                        "text/comma-separated-values",
                        "application/csv",
                        "text/plain",
                        "application/octet-stream"
                    )
                )
                return true
            }
            R.id.action_reminder_time -> {
                TimePickerDialog(
                    this,
                    { _, hour, minute ->
                        PaymentStore.setReminderTime(this, hour, minute)
                        Reminders.scheduleDaily(this)
                        refresh()
                    },
                    PaymentStore.reminderHour(this),
                    PaymentStore.reminderMinute(this),
                    DateFormat.is24HourFormat(this)
                ).show()
                return true
            }
            R.id.action_check_now -> {
                val n = Reminders.checkAndNotify(this)
                Toast.makeText(
                    this,
                    if (n == 0) "Nothing due inside its reminder window" else "Sent $n reminder(s)",
                    Toast.LENGTH_SHORT
                ).show()
                return true
            }
            R.id.action_test -> {
                if (!Reminders.showTest(this)) {
                    Toast.makeText(this, "Notifications are blocked for this app", Toast.LENGTH_LONG).show()
                }
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }
}
