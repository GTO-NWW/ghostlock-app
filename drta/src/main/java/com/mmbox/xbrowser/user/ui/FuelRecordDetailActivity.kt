package com.mmbox.xbrowser.user.ui

import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.user.data.local.AppLanguageStore
import kotlinx.coroutines.launch
import java.text.DecimalFormat

class FuelRecordDetailActivity : AppCompatActivity() {

    private val adapter = FuelRecordDetailAdapter(emptyList())
    private val decimalFormat = DecimalFormat("#,##0.00")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_fuel_record_detail)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<RecyclerView>(R.id.rvDetail).apply {
            layoutManager = LinearLayoutManager(this@FuelRecordDetailActivity)
            adapter = this@FuelRecordDetailActivity.adapter
        }

        bindHeader()
        loadDetails()
    }

    private fun bindHeader() {
        findViewById<ImageView>(R.id.ivHeaderIcon).setImageResource(
            if (isPokerStarPlatform(intent.getStringExtra("platform"))) {
                R.drawable.deput
            } else {
                R.drawable.fuel_detail_01
            }
        )
        findViewById<TextView>(R.id.tvClubValue).text = "-"
        findViewById<TextView>(R.id.tvClubIdValue).text = getString(R.string.id_format, "")
        findViewById<TextView>(R.id.tvTableValue).text = "-"
        findViewById<TextView>(R.id.tvTableIdValue).text = getString(R.string.id_format, "")
        findViewById<TextView>(R.id.tvAccountValue).text = "-"
        findViewById<TextView>(R.id.tvAccountIdValue).text = getString(R.string.account_id_format, "-")
        findViewById<TextView>(R.id.tvSummaryType).text = "-"
        findViewById<TextView>(R.id.tvSummaryBlind).text = "1/2"
        findViewById<TextView>(R.id.tvSummaryHand).text = getString(R.string.hand_count_format, 0)
        findViewById<TextView>(R.id.tvSummaryFuel).text = decimalFormat.format(0)
        findViewById<TextView>(R.id.tvHandTotal).text = getString(R.string.hand_total_format, 0)
        val tvProfit = findViewById<TextView>(R.id.tvSummaryProfit)
        tvProfit.text = decimalFormat.format(0)
        tvProfit.setTextColor(ContextCompat.getColor(this, R.color.drta_muted))
    }

    private fun applyHeaderFromApi(data: com.mmbox.xbrowser.data.model.FuelRecordResponse) {
        val firstRow = data.fuelRecordDetails.rows.firstOrNull()
        val clubId = firstNonZeroInt(
            data.clubId,
            firstRow?.clubId
        )
        val clubName = data.clubName?.takeIf { it.isNotBlank() }
            ?: firstRow?.clubName?.takeIf { it.isNotBlank() }
            ?: "-"
        findViewById<TextView>(R.id.tvClubValue).text = clubName
        findViewById<TextView>(R.id.tvClubIdValue).text =
            getString(R.string.id_format, if (clubId > 0) clubId.toString() else "")

        val tableId = firstNonZeroLong(
            data.tableId,
            firstRow?.tableId
        )
        val tableName = data.tableName?.takeIf { it.isNotBlank() }
            ?: firstRow?.tableName?.takeIf { it.isNotBlank() }
            ?: "-"
        findViewById<TextView>(R.id.tvTableValue).text = tableName
        findViewById<TextView>(R.id.tvTableIdValue).text =
            getString(R.string.id_format, if (tableId > 0) tableId.toString() else "")

        val nickName = data.playerNickname?.takeIf { it.isNotBlank() }
            ?: "-"
        val playerId = data.playerId?.takeIf { it.isNotBlank() } ?: "-"
        findViewById<TextView>(R.id.tvAccountValue).text = nickName
        findViewById<TextView>(R.id.tvAccountIdValue).text =
            getString(R.string.account_id_format, playerId)

        findViewById<TextView>(R.id.tvSummaryType).text =
            data.gameTypeName?.takeIf { it.isNotBlank() }?.let(::localizedGameType) ?: "-"

        val summaryBigBlind = parseBigBlindLevel(data.bigBlindLevel) ?: (firstRow?.bigBlind ?: 0)
        findViewById<TextView>(R.id.tvSummaryBlind).text =
            if (summaryBigBlind > 0) "${summaryBigBlind / 2}/${summaryBigBlind}" else "1/2"

        val handCount = data.handCount
            ?: data.fuelRecordDetails.rows.map { it.handNumber }.maxOrNull()?.takeIf { it > 0 }
            ?: data.fuelRecordDetails.rows.size
        findViewById<TextView>(R.id.tvSummaryHand).text = getString(R.string.hand_count_format, handCount)
        findViewById<TextView>(R.id.tvHandTotal).text = getString(R.string.hand_total_format, handCount)
        findViewById<TextView>(R.id.tvSummaryFuel).text = decimalFormat.format(data.fuelCostTotal)

        val profit = data.profitTotal
        val tvProfit = findViewById<TextView>(R.id.tvSummaryProfit)
        tvProfit.text = formatProfit(profit)
        tvProfit.setTextColor(ContextCompat.getColor(this, profitColorRes(profit)))
    }

    private fun formatProfit(profit: Double): String {
        return if (profit > 0) "+${decimalFormat.format(profit)}" else decimalFormat.format(profit)
    }

    private fun profitColorRes(profit: Double): Int {
        return when {
            profit > 0 -> R.color.drta_gold
            profit < 0 -> R.color.drta_green
            else -> R.color.drta_muted
        }
    }

    private fun parseBigBlindLevel(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        return raw.toDoubleOrNull()?.toInt()
    }

    private fun firstNonZeroInt(vararg values: Int?): Int {
        return values.firstOrNull { (it ?: 0) > 0 } ?: 0
    }

    private fun firstNonZeroLong(vararg values: Long?): Long {
        return values.firstOrNull { (it ?: 0L) > 0L } ?: 0L
    }

    private fun isPokerStarPlatform(platform: String?): Boolean {
        val value = platform?.trim()?.lowercase().orEmpty()
        return value == "poker_star" || value == "deput" || value == "pokerstar"
    }

    private fun localizedGameType(gameTypeName: String): String {
        if (AppLanguageStore.getLanguageTag(this) != AppLanguageStore.ENGLISH) {
            return gameTypeName
        }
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

    private fun loadDetails() {
        val detailTableId = intent.getLongExtra("tableId", 0L).takeIf { it > 0L }
        val playerId = intent.getStringExtra("playerId").orEmpty().trim().takeIf { it.isNotEmpty() }
        val platform = intent.getStringExtra("platform").orEmpty().trim().takeIf { it.isNotEmpty() }
        val keyword = intent.getStringExtra("keyword").orEmpty().trim()
        val pageNum = 1
        val pageSize = 1000

        val progress = findViewById<View>(R.id.progress)
        progress.visibility = View.VISIBLE

        lifecycleScope.launch {
            val repo = App.instance().consumerRepository
            // 详情页不分页，直接请求大页码容量一次性展示
            val result = repo.getFuelRecords(
                page = pageNum,
                size = pageSize,
                keyword = keyword.ifBlank { null },
                tableId = detailTableId,
                playerId = playerId,
                platform = platform
            )
            progress.visibility = View.GONE

            result.onSuccess { data ->
                applyHeaderFromApi(data)
                val safeRows = data.fuelRecordDetails.rows
                adapter.updateData(safeRows)
                if (safeRows.isEmpty()) {
                    Toast.makeText(this@FuelRecordDetailActivity, getString(R.string.no_detail_data), Toast.LENGTH_SHORT).show()
                }
            }.onFailure { e ->
                Toast.makeText(this@FuelRecordDetailActivity, e.message ?: getString(R.string.load_detail_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }
}
