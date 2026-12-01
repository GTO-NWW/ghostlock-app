package com.mmbox.xbrowser.user.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.local.AppLanguageStore
import com.mmbox.xbrowser.user.data.model.FuelBillingPolicyRow

class FuelBillingPolicyAdapter(
    private var rows: List<FuelBillingPolicyRow>
) : RecyclerView.Adapter<FuelBillingPolicyAdapter.ViewHolder>() {

    companion object {
        private const val TYPE_SECTION = 0
        private const val TYPE_NORMAL = 1
    }

    open class ViewHolder(view: View) : RecyclerView.ViewHolder(view)

    class NormalViewHolder(view: View) : ViewHolder(view) {
        val tvGameType: TextView = view.findViewById(R.id.tvGameType)
        val tvLimit: TextView = view.findViewById(R.id.tvLimit)
        val tvPrice: TextView = view.findViewById(R.id.tvPrice)
        val rowRoot: View = view.findViewById(R.id.rowRoot)
    }

    class SectionViewHolder(view: View) : ViewHolder(view) {
        val tvSectionTitle: TextView = view.findViewById(R.id.tvSectionTitle)
    }

    override fun getItemViewType(position: Int): Int {
        return if (rows[position].isSection) TYPE_SECTION else TYPE_NORMAL
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_SECTION) {
            SectionViewHolder(inflater.inflate(R.layout.item_fuel_billing_policy_section, parent, false))
        } else {
            NormalViewHolder(inflater.inflate(R.layout.item_fuel_billing_policy, parent, false))
        }
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = rows[position]
        if (holder is SectionViewHolder) {
            holder.tvSectionTitle.text = localizedGameType(holder.itemView.context, item.gameType)
            return
        }

        if (holder is NormalViewHolder) {
            holder.tvGameType.text = localizedGameType(holder.itemView.context, item.gameType)
            holder.tvLimit.text = item.limit
            holder.tvPrice.text = item.price

            val normalRowIndex = rows.subList(0, position + 1).count { !it.isSection } - 1
            holder.rowRoot.setBackgroundResource(
                if (normalRowIndex % 2 == 0) R.color.fuel_policy_row_even else R.color.fuel_policy_row_odd
            )
        }
    }

    override fun getItemCount(): Int = rows.size

    private fun localizedGameType(context: Context, gameType: String): String {
        if (AppLanguageStore.getLanguageTag(context) != AppLanguageStore.ENGLISH) {
            return gameType
        }
        return when (gameType) {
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
            else -> gameType
        }
    }

    fun updateData(newRows: List<FuelBillingPolicyRow>) {
        rows = newRows
        notifyDataSetChanged()
    }
}
