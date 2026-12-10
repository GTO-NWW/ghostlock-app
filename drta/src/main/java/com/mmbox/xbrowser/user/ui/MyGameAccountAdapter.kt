package com.mmbox.xbrowser.user.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.model.MyGameAccountItem
import java.util.Locale

class MyGameAccountAdapter(
    private var rows: List<MyGameAccountItem>
) : RecyclerView.Adapter<MyGameAccountAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvAvatar: TextView = view.findViewById(R.id.tvAvatar)
        val tvNickName: TextView = view.findViewById(R.id.tvNickName)
        val tvPlayerId: TextView = view.findViewById(R.id.tvPlayerId)
        val tvPlatform: TextView = view.findViewById(R.id.tvPlatform)
        val tvGameAccount: TextView = view.findViewById(R.id.tvGameAccount)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_my_game_account, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = rows[position]
        val nickName = item.nickName.ifBlank { "-" }
        holder.tvAvatar.text = avatarInitial(item.nickName)
        holder.tvNickName.text = nickName
        holder.tvPlayerId.text =
            holder.itemView.context.getString(R.string.player_id_format, item.playerId.ifBlank { "-" })
        holder.tvPlatform.text = if (item.platformName == "WePoker-H5") {
            "WePoker"
        } else {
            item.platformName.ifBlank { "-" }
        }
        holder.tvGameAccount.text = item.gameAccount.ifBlank { "-" }
    }

    override fun getItemCount(): Int = rows.size

    fun updateData(newRows: List<MyGameAccountItem>) {
        rows = newRows
        notifyDataSetChanged()
    }

    /** 设计稿用首字母头像：取昵称首个字符，空值回退为 "?"。 */
    private fun avatarInitial(nickName: String): String {
        val first = nickName.trim().firstOrNull() ?: return "?"
        return first.toString().uppercase(Locale.getDefault())
    }
}
