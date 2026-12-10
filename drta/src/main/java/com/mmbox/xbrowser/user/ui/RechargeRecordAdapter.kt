package com.mmbox.xbrowser.user.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.model.RechargeRecordItem
import java.text.DecimalFormat

class RechargeRecordAdapter(private var records: List<RechargeRecordItem>) :
    RecyclerView.Adapter<RechargeRecordAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvRecordTitle: TextView = view.findViewById(R.id.tvRecordTitle)
        val tvAmount: TextView = view.findViewById(R.id.tvAmount)
        val tvMeta: TextView = view.findViewById(R.id.tvMeta)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_recharge_record, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = records[position]
        val context = holder.itemView.context
        val amountText = "+" + DecimalFormat("#,##0.00").format(item.amount)
        holder.tvRecordTitle.text = context.getString(R.string.fuel_recharge)
        holder.tvAmount.text = amountText
        holder.tvMeta.text = listOf(
            item.activateTime.replace("T", " ").split(".")[0],
            when (item.channel) {
                "线下渠道" -> context.getString(R.string.channel_offline)
                else -> item.channel
            }
        ).filter { it.isNotBlank() }.joinToString(" · ")
    }

    override fun getItemCount() = records.size

    fun updateData(newList: List<RechargeRecordItem>) {
        this.records = newList
        notifyDataSetChanged()
    }
}
