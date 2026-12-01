package com.mmbox.xbrowser.user.dialog

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.NestedScrollView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.local.PilotApiBaseUrlStore
import com.mmbox.xbrowser.user.data.model.PilotLineItem
import com.mmbox.xbrowser.user.data.repository.ConsumerRepository
import com.mmbox.xbrowser.user.util.PilotLineResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 线路切换：底部弹层、拉取 pilot 线路、测速、持久化选择与刷新 API 客户端。
 */
class SwitchLineDialog(
    private val activity: AppCompatActivity,
    private val scope: CoroutineScope,
    private val consumerRepository: ConsumerRepository,
    private val onLineSwitched: () -> Unit
) {

    fun show() {
        val dialog = Dialog(activity, R.style.BottomDialogStyle)
        val content = activity.layoutInflater.inflate(
            com.mmbox.xbrowser.R.layout.dialog_switch_api_line,
            null,
            false
        )
        dialog.setContentView(content)
        dialog.window?.apply {
            setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            setGravity(Gravity.BOTTOM)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        val btnClose = content.findViewById<ImageButton>(com.mmbox.xbrowser.R.id.btnCloseDialog)
        val progress =
            content.findViewById<ProgressBar>(com.mmbox.xbrowser.R.id.progressLoadingLines)
        val scroll = content.findViewById<NestedScrollView>(com.mmbox.xbrowser.R.id.scrollLines)
        val container = content.findViewById<LinearLayout>(com.mmbox.xbrowser.R.id.containerLines)
        val btnConfirm =
            content.findViewById<MaterialButton>(com.mmbox.xbrowser.R.id.btnConfirmLine)

        val holders = mutableListOf<PilotLineRowHolder>()
        var selectedUrl: String? = null
        var selectedLine: PilotLineItem? = null

        btnClose.setOnClickListener { dialog.dismiss() }
        btnConfirm.isEnabled = false

        btnConfirm.setOnClickListener {
            val pick = selectedLine ?: return@setOnClickListener
            PilotApiBaseUrlStore.setSavedPilotBaseUrl(pick.baseWsUrl, pick.baseUrl)
            Toast.makeText(activity, activity.getString(R.string.switch_line_success), Toast.LENGTH_SHORT).show()
            dialog.dismiss()
            onLineSwitched()
        }

        scope.launch {
            val probeResult = PilotLineResolver.loadAndProbeLines(consumerRepository)
            val items = probeResult.items
            if (items.isEmpty()) {
                progress.visibility = View.GONE
                Toast.makeText(activity, activity.getString(R.string.no_line_available), Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                return@launch
            }
            selectedLine = probeResult.bestLine
            selectedUrl = selectedLine?.baseWsUrl
            btnConfirm.isEnabled = selectedUrl != null
            progress.visibility = View.GONE
            scroll.visibility = View.VISIBLE

            val inflater = activity.layoutInflater
            for (line in items) {
                val row = inflater.inflate(
                    com.mmbox.xbrowser.R.layout.item_pilot_line_row,
                    container,
                    false
                ) as MaterialCardView
                val rowContent = row.findViewById<View>(com.mmbox.xbrowser.R.id.rowContent)
                val tvTitle = row.findViewById<TextView>(com.mmbox.xbrowser.R.id.tvLineTitle)
                val badge = row.findViewById<TextView>(com.mmbox.xbrowser.R.id.tvRecommendBadge)
                val status = row.findViewById<TextView>(com.mmbox.xbrowser.R.id.tvLineStatus)
                val rowProgress =
                    row.findViewById<ProgressBar>(com.mmbox.xbrowser.R.id.progressLineLatency)
                tvTitle.text = line.displayTitle
                status.visibility = View.VISIBLE
                rowProgress.visibility = View.GONE
                val holder = PilotLineRowHolder(
                    line,
                    rowContent,
                    badge,
                    status,
                    rowProgress,
                    latencyMs = probeResult.latencyByBaseUrl[line.baseUrl],
                    isMeasured = true
                )
                holders.add(holder)
                val selectThis = {
                    if (holder.isMeasured && holder.latencyMs != null) {
                        selectedLine = line
                        selectedUrl = line.baseWsUrl
                        btnConfirm.isEnabled = true
                        applyPilotLineSelection(holders, selectedUrl)
                    }
                }
                rowContent.setOnClickListener { selectThis() }
                row.setOnClickListener { selectThis() }
                container.addView(row)
            }
            applyPilotLineStatuses(holders)
            applyPilotLineSelection(holders, selectedUrl)
        }
        dialog.show()
    }

    private data class PilotLineRowHolder(
        val item: PilotLineItem,
        val rowContent: View,
        val badge: TextView,
        val status: TextView,
        val progress: ProgressBar,
        var latencyMs: Long? = null,
        var isMeasured: Boolean = false
    )

    private fun applyPilotLineStatuses(holders: List<PilotLineRowHolder>) {
        val rankByBaseUrl = holders
            .filter { it.isMeasured && it.latencyMs != null }
            .sortedBy { it.latencyMs }
            .mapIndexed { index, holder -> holder.item.baseUrl to index }
            .toMap()

        holders.forEach { h ->
            if (!h.isMeasured) {
                h.progress.visibility = View.VISIBLE
                h.status.visibility = View.GONE
                h.badge.visibility = View.GONE
                return@forEach
            }

            h.progress.visibility = View.GONE
            h.status.visibility = View.VISIBLE
            val ms = h.latencyMs
            if (ms == null) {
                h.badge.visibility = View.GONE
                h.status.text = activity.getString(R.string.line_unavailable)
                return@forEach
            }

            val pos = rankByBaseUrl[h.item.baseUrl] ?: Int.MAX_VALUE
            h.badge.visibility = if (pos == 0) View.VISIBLE else View.GONE
            val label = when (pos) {
                0 -> activity.getString(R.string.line_best)
                1 -> activity.getString(R.string.line_stable)
                else -> activity.getString(R.string.line_normal)
            }
            h.status.text = "$label · ${ms}ms"
        }
    }

    private fun applyPilotLineSelection(holders: List<PilotLineRowHolder>, selectedUrl: String?) {
        holders.forEach { h ->
            val sel = h.item.baseWsUrl == selectedUrl
            h.rowContent.setBackgroundResource(
                if (sel) com.mmbox.xbrowser.R.drawable.bg_pilot_line_row_selected else com.mmbox.xbrowser.R.drawable.bg_pilot_line_row_normal
            )
        }
    }
}
