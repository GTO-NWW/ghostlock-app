package com.mmbox.xbrowser.user.ui

import android.view.LayoutInflater
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.data.model.FuelRecordItem
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class FuelRecordDetailAdapter(
    private var records: List<FuelRecordItem>
) : RecyclerView.Adapter<FuelRecordDetailAdapter.ViewHolder>() {

    private val decimalFormat = DecimalFormat("#,##0.00")
    private val sourceDateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault())
    private val fallbackSourceDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvHandValue: TextView = view.findViewById(R.id.tvHandValue)
        val tvTimeValue: TextView = view.findViewById(R.id.tvTimeValue)
        val tvFuelValue: TextView = view.findViewById(R.id.tvFuelValue)
        val tvProfitValue: TextView = view.findViewById(R.id.tvProfitValue)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_fuel_record_detail, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = records[position]
        holder.tvHandValue.text = holder.itemView.context.getString(R.string.hand_sequence_format, item.handNumber)
        holder.tvTimeValue.text = formatDateText(item.createTime, holder.itemView.context)
        holder.tvFuelValue.text = decimalFormat.format(item.fuelCost)
        holder.tvProfitValue.text = if (item.profit > 0) "+${decimalFormat.format(item.profit)}" else decimalFormat.format(item.profit)
        holder.tvProfitValue.setTextColor(
            ContextCompat.getColor(
                holder.itemView.context,
                when {
                    item.profit > 0 -> R.color.drta_gold
                    item.profit < 0 -> R.color.drta_green
                    else -> R.color.drta_muted
                }
            )
        )
    }

    override fun getItemCount(): Int = records.size

    fun updateData(newRecords: List<FuelRecordItem>) {
        records = newRecords
        notifyDataSetChanged()
    }

    private fun formatDateText(raw: String, context: Context): String {
        val date = runCatching { sourceDateFormat.parse(raw) }.getOrNull()
            ?: runCatching { fallbackSourceDateFormat.parse(raw) }.getOrNull()
            ?: return raw
        val now = Calendar.getInstance()
        val recordCal = Calendar.getInstance().apply { time = date }
        val dayPrefix = when {
            isSameDay(now, recordCal) -> context.getString(R.string.today)
            isYesterday(now, recordCal) -> context.getString(R.string.yesterday)
            else -> "${recordCal.get(Calendar.MONTH) + 1}/${recordCal.get(Calendar.DAY_OF_MONTH)}"
        }
        return "$dayPrefix ${timeFormat.format(date)}"
    }

    private fun isSameDay(a: Calendar, b: Calendar): Boolean {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
                a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }

    private fun isYesterday(now: Calendar, record: Calendar): Boolean {
        val yesterday = now.clone() as Calendar
        yesterday.add(Calendar.DAY_OF_YEAR, -1)
        return isSameDay(yesterday, record)
    }
}
