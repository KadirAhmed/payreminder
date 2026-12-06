package com.payremind.app

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.time.LocalDate

class EditPaymentActivity : AppCompatActivity() {

    private var existing: Payment? = null
    private var dueDate: LocalDate = LocalDate.now()

    private lateinit var nameLayout: TextInputLayout
    private lateinit var nameInput: TextInputEditText
    private lateinit var amountLayout: TextInputLayout
    private lateinit var amountInput: TextInputEditText
    private lateinit var notesInput: TextInputEditText
    private lateinit var categorySpinner: Spinner
    private lateinit var frequencySpinner: Spinner
    private lateinit var remindSpinner: Spinner
    private lateinit var dueButton: MaterialButton
    private lateinit var historyText: TextView

    private val remindOptions = listOf(0, 1, 2, 3, 5, 7, 10, 14)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_edit_payment)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        nameLayout = findViewById(R.id.nameLayout)
        nameInput = findViewById(R.id.nameInput)
        amountLayout = findViewById(R.id.amountLayout)
        amountInput = findViewById(R.id.amountInput)
        notesInput = findViewById(R.id.notesInput)
        categorySpinner = findViewById(R.id.categorySpinner)
        frequencySpinner = findViewById(R.id.frequencySpinner)
        remindSpinner = findViewById(R.id.remindSpinner)
        dueButton = findViewById(R.id.dueButton)
        historyText = findViewById(R.id.historyText)

        categorySpinner.adapter = spinnerAdapter(Category.values().map { it.label })
        frequencySpinner.adapter = spinnerAdapter(Frequency.values().map { it.label })
        remindSpinner.adapter = spinnerAdapter(remindOptions.map { Fmt.remindLabel(it) })

        val id = intent.getLongExtra(Reminders.EXTRA_PAYMENT_ID, -1L)
        existing = if (id != -1L) PaymentStore.get(this, id) else null

        val p = existing
        if (p != null) {
            title = "Edit payment"
            nameInput.setText(p.name)
            amountInput.setText(trimAmount(p.amount))
            notesInput.setText(p.notes)
            categorySpinner.setSelection(p.category.ordinal)
            frequencySpinner.setSelection(p.frequency.ordinal)
            val idx = remindOptions.indexOf(p.remindDaysBefore)
            remindSpinner.setSelection(if (idx >= 0) idx else remindOptions.indexOf(2))
            dueDate = p.nextDue
            showHistory(p)
        } else {
            title = "New payment"
            frequencySpinner.setSelection(Frequency.MONTHLY.ordinal)
            remindSpinner.setSelection(remindOptions.indexOf(2))
            historyText.visibility = View.GONE
        }
        updateDueButton()

        dueButton.setOnClickListener {
            DatePickerDialog(
                this,
                { _, y, m, d ->
                    dueDate = LocalDate.of(y, m + 1, d)
                    updateDueButton()
                },
                dueDate.year, dueDate.monthValue - 1, dueDate.dayOfMonth
            ).show()
        }

        findViewById<MaterialButton>(R.id.saveButton).setOnClickListener { save() }

        val deleteButton = findViewById<MaterialButton>(R.id.deleteButton)
        deleteButton.visibility = if (existing != null) View.VISIBLE else View.GONE
        deleteButton.setOnClickListener { confirmDelete() }
    }

    private fun spinnerAdapter(items: List<String>): ArrayAdapter<String> =
        ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)

    private fun trimAmount(a: Double): String =
        if (a == Math.floor(a)) a.toLong().toString() else String.format("%.2f", a)

    private fun updateDueButton() {
        dueButton.text = Fmt.date(dueDate)
    }

    private fun showHistory(p: Payment) {
        historyText.visibility = View.VISIBLE
        historyText.text = if (p.history.isEmpty()) {
            "No payments recorded yet."
        } else {
            val recent = p.history.take(10).joinToString("\n") { "• Paid on ${Fmt.date(it)}" }
            "Paid ${p.history.size} time(s)\n$recent"
        }
    }

    private fun save() {
        val nameStr = nameInput.text?.toString()?.trim().orEmpty()
        nameLayout.error = null
        amountLayout.error = null
        if (nameStr.isEmpty()) {
            nameLayout.error = "Enter a name, e.g. Car loan"
            return
        }
        val amountVal = amountInput.text?.toString()?.replace(",", "")?.trim()?.toDoubleOrNull()
        if (amountVal == null || amountVal < 0) {
            amountLayout.error = "Enter the amount"
            return
        }
        val cat = Category.values()[categorySpinner.selectedItemPosition]
        val freq = Frequency.values()[frequencySpinner.selectedItemPosition]
        val remind = remindOptions[remindSpinner.selectedItemPosition]
        val notesStr = notesInput.text?.toString()?.trim().orEmpty()

        val old = existing
        val payment = if (old != null) {
            if (old.nextDue != dueDate) old.anchorDay = dueDate.dayOfMonth
            old.name = nameStr
            old.amount = amountVal
            old.category = cat
            old.frequency = freq
            old.remindDaysBefore = remind
            old.notes = notesStr
            old.nextDue = dueDate
            old.active = true
            old
        } else {
            Payment(
                id = System.currentTimeMillis(),
                name = nameStr,
                category = cat,
                amount = amountVal,
                frequency = freq,
                nextDue = dueDate,
                anchorDay = dueDate.dayOfMonth,
                remindDaysBefore = remind,
                notes = notesStr
            )
        }
        PaymentStore.upsert(this, payment)
        Reminders.cancel(this, payment.id)
        finish()
    }

    private fun confirmDelete() {
        val p = existing ?: return
        AlertDialog.Builder(this)
            .setTitle("Delete ${p.name}?")
            .setMessage("This removes the payment and its history.")
            .setPositiveButton("Delete") { _, _ ->
                PaymentStore.delete(this, p.id)
                Reminders.cancel(this, p.id)
                finish()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
