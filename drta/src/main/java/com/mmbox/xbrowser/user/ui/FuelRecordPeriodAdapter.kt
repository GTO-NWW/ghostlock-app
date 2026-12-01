package com.mmbox.xbrowser.user.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.R
import java.text.DecimalFormat

class FuelRecordPeriodAdapter(
    private val periods: List<String>
) : RecyclerView.Adapter<FuelRecordPeriodAdapter.PeriodViewHolder>() {

    private val statsMap = mutableMapOf<Int, Pair<Double, Double>>()
    private val decimalFormat = DecimalFormat("#,##0.00")

    class PeriodViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvProfitTotal: TextView = view.findViewById(R.id.tvPeriodProfit)
        val tvFuelTotal: TextView = view.findViewById(R.id.tvPeriodFuel)
        val ivChartPlaceholder: ImageView = view.findViewById(R.id.ivChartPlaceholder)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PeriodViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_fuel_record_period, parent, false)
        return PeriodViewHolder(view)
    }

    override fun onBindViewHolder(holder: PeriodViewHolder, position: Int) {
        val stats = statsMap[position]
        if (stats == null) {
            holder.tvProfitTotal.text = "--"
            holder.tvFuelTotal.text = "--"
            holder.tvProfitTotal.setTextColor(android.graphics.Color.parseColor("#FACC15"))
            holder.tvFuelTotal.setTextColor(android.graphics.Color.parseColor("#D4D8E0"))
            return
        }

        val (profit, fuel) = stats
        holder.tvProfitTotal.text = if (profit > 0) "+${decimalFormat.format(profit)}" else decimalFormat.format(profit)
        holder.tvFuelTotal.text = decimalFormat.format(fuel)
        holder.tvProfitTotal.setTextColor(android.graphics.Color.parseColor("#FACC15"))
        holder.tvFuelTotal.setTextColor(android.graphics.Color.parseColor("#D4D8E0"))
    }

    override fun getItemCount(): Int = periods.size

    fun updatePeriodStats(periodIndex: Int, profitTotal: Double, fuelTotal: Double) {
        statsMap[periodIndex] = profitTotal to fuelTotal
        notifyItemChanged(periodIndex)
    }
}
