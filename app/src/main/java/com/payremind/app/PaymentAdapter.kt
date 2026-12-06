package com.payremind.app

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton

class PaymentAdapter(
    private val onClick: (Payment) -> Unit,
    private val onPaid: (Payment) -> Unit
) : RecyclerView.Adapter<PaymentAdapter.VH>() {

    private var items: List<Payment> = emptyList()

    @SuppressLint("NotifyDataSetChanged")
    fun submit(list: List<Payment>) {
        items = list
        notifyDataSetChanged()
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val name: TextView = v.findViewById(R.id.name)
        val meta: TextView = v.findViewById(R.id.meta)
        val amount: TextView = v.findViewById(R.id.amount)
        val due: TextView = v.findViewById(R.id.due)
        val dueDate: TextView = v.findViewById(R.id.dueDate)
        val paid: MaterialButton = v.findViewById(R.id.paidButton)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_payment, parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val p = items[position]
        val days = p.daysUntilDue()
        h.name.text = p.name
        h.meta.text = "${p.category.label} · ${p.frequency.label}"
        h.amount.text = Fmt.money(p.amount)
        h.due.text = Fmt.dueText(days)
        h.dueDate.text = Fmt.date(p.nextDue)
        val colorRes = when {
            days < 0 -> R.color.overdue
            days <= p.remindDaysBefore -> R.color.due_soon
            else -> R.color.due_later
        }
        h.due.setTextColor(ContextCompat.getColor(h.itemView.context, colorRes))
        h.itemView.setOnClickListener { onClick(p) }
        h.paid.setOnClickListener { onPaid(p) }
    }
}
