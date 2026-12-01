package com.mmbox.xbrowser.user.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.model.RechargeRecordItem

class RechargeRecordAdapter(private var records: List<RechargeRecordItem>) :
    RecyclerView.Adapter<RechargeRecordAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTime: TextView = view.findViewById(R.id.tvTime)
        val tvAmount: TextView = view.findViewById(R.id.tvAmount)
        val tvCardKey: TextView = view.findViewById(R.id.tvCardKey)
        val tvChannel: TextView = view.findViewById(R.id.tvChannel)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_recharge_record, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = records[position]
        holder.tvTime.text = item.activateTime.replace("T", " ").split(".")[0]
        holder.tvAmount.text = "¥${item.amount}"
        holder.tvCardKey.text = if (item.activateCode.length > 8) {
            "${item.activateCode.take(4)}****${item.activateCode.takeLast(4)}"
        } else item.activateCode
        holder.tvChannel.text = when (item.channel) {
            "线下渠道" -> holder.itemView.context.getString(R.string.channel_offline)
            else -> item.channel
        }
    }

    override fun getItemCount() = records.size

    fun updateData(newList: List<RechargeRecordItem>) {
        this.records = newList
        notifyDataSetChanged()
    }
}
