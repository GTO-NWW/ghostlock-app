package com.mmbox.xbrowser.user.ui

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.data.model.FuelRecordItem
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * 战绩 Tab 的牌桌记录卡片（黑金风格）。
 */
class DrtaRecordAdapter(
    private val onItemClick: (FuelRecordItem) -> Unit
) : RecyclerView.Adapter<DrtaRecordAdapter.RecordViewHolder>() {

    private val decimalFormat = DecimalFormat("#,##0.00")
    private val sourceFormats = listOf(
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()),
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()),
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.getDefault())
    )
    private val dateTimeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

    private val items = mutableListOf<FuelRecordItem>()
    private var more = false

    private val goldColor = Color.parseColor("#D6B778")
    private val greenColor = Color.parseColor("#8ABFAC")
    private val textColor = Color.parseColor("#F1EFE9")

    class RecordViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTableName: TextView = view.findViewById(R.id.tvTableName)
        val tvProfit: TextView = view.findViewById(R.id.tvProfit)
        val tvPlatform: TextView = view.findViewById(R.id.tvPlatform)
        val tvFuel: TextView = view.findViewById(R.id.tvFuel)
        val tvTime: TextView = view.findViewById(R.id.tvTime)
        val tvHands: TextView = view.findViewById(R.id.tvHands)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecordViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_drta_record, parent, false)
        return RecordViewHolder(view)
    }

    override fun onBindViewHolder(holder: RecordViewHolder, position: Int) {
        val item = items[position]
        val context = holder.itemView.context

        holder.tvTableName.text = item.tableName.ifBlank {
            item.clubName.ifBlank { item.nickName.ifBlank { "-" } }
        }
        holder.tvProfit.text = formatProfit(item.profit)
        holder.tvProfit.setTextColor(
            when {
                item.profit > 0 -> goldColor
                item.profit < 0 -> greenColor
                else -> textColor
            }
        )

        val platform = item.platformName.ifBlank { item.platform }
        val gameType = item.gameTypeName.ifBlank { "" }
        holder.tvPlatform.text = listOf(platform, gameType)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
            .ifBlank { "-" }

        holder.tvFuel.text = context.getString(
            R.string.records_fuel_format,
            decimalFormat.format(item.fuelCost)
        )
        holder.tvTime.text = formatTime(item.createTime)
        holder.tvHands.text = context.getString(R.string.records_hands_format, item.handNumber)

        holder.itemView.setOnClickListener { onItemClick(item) }
    }

    override fun getItemCount(): Int = items.size

    fun submit(list: List<FuelRecordItem>, hasMore: Boolean) {
        items.clear()
        items.addAll(list)
        more = hasMore
        notifyDataSetChanged()
    }

    fun hasMore(): Boolean = more

    private fun formatProfit(value: Double): String {
        return when {
            value > 0 -> "+${decimalFormat.format(value)}"
            value < 0 -> "-${decimalFormat.format(-value)}"
            else -> decimalFormat.format(0.0)
        }
    }

    private fun formatTime(raw: String): String {
        if (raw.isBlank()) {
            return "-"
        }
        val parsed = sourceFormats.firstNotNullOfOrNull { format ->
            runCatching { format.parse(raw) }.getOrNull()
        } ?: return raw
        val calendar = Calendar.getInstance().apply { time = parsed }
        val now = Calendar.getInstance()
        val sameYear = calendar.get(Calendar.YEAR) == now.get(Calendar.YEAR)
        val sameDay = sameYear && calendar.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        return when {
            sameDay -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(parsed)
            sameYear -> dateTimeFormat.format(parsed)
            else -> SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(parsed)
        }
    }
}
