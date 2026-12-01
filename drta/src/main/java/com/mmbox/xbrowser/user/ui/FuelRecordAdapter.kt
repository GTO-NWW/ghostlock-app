package com.mmbox.xbrowser.adapter

import android.content.res.ColorStateList
import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.data.model.FuelRecordItem
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class FuelRecordAdapter(
    private var records: MutableList<FuelRecordItem>,
    private val onItemClick: ((FuelRecordItem) -> Unit)? = null,
    private val onLoadMoreClick: (() -> Unit)? = null
) :
    RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val VIEW_TYPE_ITEM = 0
        private const val VIEW_TYPE_FOOTER = 1
    }

    private val decimalFormat = DecimalFormat("#,##0.00")
    private val sourceDateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault())
    private val fallbackSourceDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    private var showLoadMoreFooter = false

    class RecordViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTableName: TextView = view.findViewById(R.id.tvTableName)
        val tvDate: TextView = view.findViewById(R.id.tvDate)
        val ivBlindIcon: ImageView = view.findViewById(R.id.ivBlindIcon)
        val ivHandIcon: ImageView = view.findViewById(R.id.ivHandIcon)
        val tvBlindValue: TextView = view.findViewById(R.id.tvBlindValue)
        val tvHandNumber: TextView = view.findViewById(R.id.tvHandNumber)
        val tvNickName: TextView = view.findViewById(R.id.tvNickName)
        val tvGameTypeTag: TextView = view.findViewById(R.id.tvGameTypeTag)
        val ivClubTagIcon: ImageView = view.findViewById(R.id.ivClubTagIcon)
        val tvClubName: TextView = view.findViewById(R.id.tvClubName)
        val tvFuelCostItem: TextView = view.findViewById(R.id.tvFuelCostItem)
        val tvMainProfit: TextView = view.findViewById(R.id.tvMainProfit)
    }

    class FooterViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val btnLoadMore: Button = view.findViewById(R.id.btnLoadMoreFooter)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            VIEW_TYPE_FOOTER -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_fuel_record_load_more, parent, false)
                FooterViewHolder(view)
            }
            else -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.item_fuel_record, parent, false)
                RecordViewHolder(view)
            }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is RecordViewHolder -> bindRecord(holder, position)
            is FooterViewHolder -> bindFooter(holder)
        }
    }

    private fun bindRecord(holder: RecordViewHolder, position: Int) {
        val item = records[position]
        val nickName = safeString(item.nickName)
        val clubName = safeString(item.clubName)
        val createTime = safeString(item.createTime)

        holder.tvTableName.text = buildTableName(item)
        holder.tvDate.text = formatDateText(createTime, holder.itemView.context)
        holder.tvBlindValue.text = buildBlindText(item.bigBlind)
        holder.tvHandNumber.text = holder.itemView.context.getString(R.string.hand_count_format, item.handNumber)
        holder.tvNickName.text = if (nickName.isBlank()) "-" else nickName
        holder.tvGameTypeTag.text = buildGameTypeTag(item, holder.itemView.context)
        val isRdPoker = isRdPokerPlatform(item.platform)
        holder.tvGameTypeTag.setTextColor(
            Color.parseColor(
                when {
                    isPokerStarPlatform(item.platform) -> "#279CE5"
                    isRdPoker -> "#FF2200"
                    else -> "#20BFC0"
                }
            )
        )
        holder.tvGameTypeTag.backgroundTintList = ColorStateList.valueOf(
            Color.parseColor(if (isRdPoker) "#FFE9E6" else "#EAF8F8")
        )
        holder.ivClubTagIcon.setImageResource(
            when {
                isPokerStarPlatform(item.platform) -> R.drawable.deput
                isRdPokerPlatform(item.platform) -> R.drawable.honglong
                else -> R.drawable.fuel_03
            }
        )
        holder.tvClubName.text = if (clubName.isBlank()) "-" else clubName
        holder.tvFuelCostItem.text = holder.itemView.context.getString(R.string.fuel_format, decimalFormat.format(item.fuelCost))

        val profitValue = item.profit
        if (profitValue > 0) {
            holder.tvMainProfit.setTextColor(Color.parseColor("#FF5252"))
            holder.tvMainProfit.text = holder.itemView.context.getString(R.string.profit_positive_format, decimalFormat.format(profitValue))
        } else if (profitValue < 0) {
            holder.tvMainProfit.setTextColor(Color.parseColor("#00B365"))
            holder.tvMainProfit.text = holder.itemView.context.getString(R.string.profit_format, decimalFormat.format(profitValue))
        } else {
            holder.tvMainProfit.setTextColor(Color.parseColor("#666666"))
            holder.tvMainProfit.text = holder.itemView.context.getString(R.string.profit_zero)
        }

        holder.tvMainProfit.setOnClickListener {
            onItemClick?.invoke(item)
        }
        holder.itemView.setOnClickListener {
            onItemClick?.invoke(item)
        }
    }

    private fun bindFooter(holder: FooterViewHolder) {
        holder.btnLoadMore.setOnClickListener {
            onLoadMoreClick?.invoke()
        }
    }

    override fun getItemViewType(position: Int): Int {
        return if (showLoadMoreFooter && position == records.size) VIEW_TYPE_FOOTER else VIEW_TYPE_ITEM
    }

    override fun getItemCount(): Int = records.size + if (showLoadMoreFooter) 1 else 0

    fun updateData(newRecords: List<FuelRecordItem>) {
        records.clear()
        records.addAll(newRecords)
        notifyDataSetChanged()
    }

    fun addData(moreRecords: List<FuelRecordItem>) {
        val startPosition = records.size
        records.addAll(moreRecords)
        notifyItemRangeInserted(startPosition, moreRecords.size)
    }

    fun setLoadMoreFooterVisible(visible: Boolean) {
        val previous = showLoadMoreFooter
        showLoadMoreFooter = visible
        if (previous != visible) {
            if (visible) {
                notifyItemInserted(records.size)
            } else {
                notifyItemRemoved(records.size)
            }
        }
    }

    private fun buildTableName(item: FuelRecordItem): String {
        return if (item.tableName.isNotBlank()) item.tableName else "-"
    }

    private fun buildBlindText(bigBlind: Int): String {
        if (bigBlind <= 0) return "1/2"
        val smallBlind = bigBlind / 2
        return "$smallBlind/$bigBlind"
    }

    private fun buildGameTypeTag(item: FuelRecordItem, context: Context): String {
        val gameTypeName = item.gameTypeName.takeIf { it.isNotBlank() } ?: return "-"
        if (context.resources.configuration.locale.language != "en") return gameTypeName

        return when (gameTypeName) {
            "经典德州" -> "NL"
            "经典德州+暴击" -> "NLB"
            "鱿鱼/血战鱿鱼" -> "NLSQ"
            "鱿鱼+暴击" -> "NLSQB"
            "蘑菇/爆炸蘑菇" -> "NLRIP"
            "蘑菇+暴击" -> "NLRIPB"
            "经典奥马哈" -> "PLO"
            "经典奥马哈+暴击" -> "PLOB"
            "奥马哈5张" -> "PLO5C"
            "奥马哈5张+暴击" -> "PLO5CB"
            else -> gameTypeName
        }
    }

    private fun isPokerStarPlatform(platform: String?): Boolean {
        val value = platform?.trim()?.lowercase().orEmpty()
        return value == "poker_star" || value == "deput" || value == "pokerstar"
    }

    private fun isRdPokerPlatform(platform: String?): Boolean {
        return platform?.trim()?.lowercase() == "rd_poker"
    }

    private fun formatDateText(raw: String, context: Context): String {
        if (raw.isBlank()) return "-"
        val date = parseDate(raw) ?: return raw

        val now = Calendar.getInstance()
        val recordCal = Calendar.getInstance().apply { time = date }

        return when {
            isSameDay(now, recordCal) -> context.getString(R.string.today_time_format, timeFormat.format(date))
            isYesterday(now, recordCal) -> context.getString(R.string.yesterday_time_format, timeFormat.format(date))
            else -> dateTimeFormat.format(date)
        }
    }

    private fun parseDate(raw: String) =
        runCatching { sourceDateFormat.parse(raw) }.getOrNull()
            ?: runCatching { fallbackSourceDateFormat.parse(raw) }.getOrNull()

    private fun safeString(value: Any?): String = (value as? String).orEmpty()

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
