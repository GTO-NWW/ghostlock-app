package com.mmbox.xbrowser.user.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.model.MyGameAccountItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL

class MyGameAccountAdapter(
    private var rows: List<MyGameAccountItem>
) : RecyclerView.Adapter<MyGameAccountAdapter.ViewHolder>() {

    private val adapterScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val imageJobs = mutableMapOf<ImageView, Job>()

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivAvatar: ImageView = view.findViewById(R.id.ivAvatar)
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
        holder.tvNickName.text = item.nickName.ifBlank { "-" }
        holder.tvPlayerId.text = "ID：${item.playerId.ifBlank { "-" }}"
        holder.tvPlatform.text = if (item.platformName == "WePoker-H5") {
            "WePoker"
        } else {
            item.platformName.ifBlank { "-" }
        }
        holder.tvGameAccount.text = item.gameAccount.ifBlank { "-" }
        bindAvatar(holder.ivAvatar, item.avatarUrl)
    }

    override fun getItemCount(): Int = rows.size

    fun updateData(newRows: List<MyGameAccountItem>) {
        rows = newRows
        notifyDataSetChanged()
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        imageJobs.remove(holder.ivAvatar)?.cancel()
        holder.ivAvatar.setImageResource(R.drawable.ic_user_placeholder)
        holder.ivAvatar.tag = null
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        imageJobs.values.forEach { it.cancel() }
        imageJobs.clear()
    }

    private fun bindAvatar(imageView: ImageView, avatarUrl: String?) {
        imageJobs.remove(imageView)?.cancel()
        imageView.setImageResource(R.drawable.ic_user_placeholder)

        val url = avatarUrl?.trim().orEmpty()
        if (url.isBlank()) {
            imageView.tag = null
            return
        }

        imageView.tag = url
        imageJobs[imageView] = adapterScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    URL(url).openStream().use { input ->
                        BitmapFactory.decodeStream(input)
                    }
                }.getOrNull()
            }
            if (bitmap != null && imageView.tag == url) {
                imageView.setImageBitmap(cropToCircle(bitmap))
            }
        }
    }

    private fun cropToCircle(source: Bitmap): Bitmap {
        val size = minOf(source.width, source.height)
        val x = (source.width - size) / 2
        val y = (source.height - size) / 2
        val square = Bitmap.createBitmap(source, x, y, size, size)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        val radius = size / 2f
        canvas.drawCircle(radius, radius, radius, paint)
        return output
    }
}
