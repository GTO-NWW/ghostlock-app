package com.mmbox.xbrowser.user.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.adapter.FuelRecordAdapter
import com.mmbox.xbrowser.data.model.FuelRecordItem
import com.mmbox.xbrowser.user.data.local.AppLanguageStore
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class FuelRecordActivity : AppCompatActivity() {
    private data class PeriodOption(val label: String, val days: Int)
    private data class PlatformOption(val label: String, val value: String?)
    private data class ListCacheEntry(
        val rows: List<FuelRecordItem>,
        val totalCount: Int,
        val currentPage: Int
    )

    private val periodOptions by lazy { listOf(
        PeriodOption(getString(R.string.today), 1),
        PeriodOption(getString(R.string.seven_days), 7),
        PeriodOption(getString(R.string.thirty_days), 30),
        PeriodOption(getString(R.string.ninety_days), 90)
    ) }

    private var currentPeriodIndex = 0
    private var currentPage = 1
    private val pageSize = 20
    private val allPlatformOption by lazy { PlatformOption(getString(R.string.all), null) }
    private lateinit var selectedPlatform: PlatformOption
    private var currentStart: String? = null
    private var currentEnd: String? = null
    private lateinit var platformTabContainer: LinearLayout
    private val platformTabViews = mutableListOf<TextView>()
    private var platformOptions: List<PlatformOption> = emptyList()
    private val listCache = mutableMapOf<String, ListCacheEntry>()
    private var currentRows: MutableList<FuelRecordItem> = mutableListOf()

    private val recordAdapter = FuelRecordAdapter(
        mutableListOf(),
        onItemClick = { item ->
            val keyword = when {
                item.tableId > 0L -> item.tableId.toString()
                item.playerId.isNotBlank() -> item.playerId
                item.nickName.isNotBlank() -> item.nickName
                item.deviceId.isNotBlank() -> item.deviceId
                else -> ""
            }
            startActivity(Intent(this, FuelRecordDetailActivity::class.java).apply {
                putExtra("keyword", keyword)
                putExtra("tableId", item.tableId)
                putExtra("playerId", item.playerId)
                putExtra("platform", item.platform)
            })
        },
        onLoadMoreClick = {
            currentPage++
            loadListData(isRefresh = false)
        }
    )
    private lateinit var periodAdapter: FuelRecordPeriodAdapter
    private lateinit var periodTabViews: List<TextView>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_fuel_record)
        selectedPlatform = allPlatformOption
        platformOptions = listOf(allPlatformOption)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        setupPeriodPager()
        setupRecyclerView()
        setupPlatformTabs()

        onPeriodChanged(0)
        loadPlatformOptions()
    }

    private fun setupPeriodPager() {
        val vpPeriod = findViewById<ViewPager2>(R.id.vpPeriod)
        periodAdapter = FuelRecordPeriodAdapter(periodOptions.map { it.label })
        vpPeriod.adapter = periodAdapter

        periodTabViews = listOf(
            findViewById(R.id.tvPeriodToday),
            findViewById(R.id.tvPeriod7),
            findViewById(R.id.tvPeriod30),
            findViewById(R.id.tvPeriod90)
        )
        periodTabViews.forEachIndexed { index, tv ->
            tv.setOnClickListener {
                vpPeriod.setCurrentItem(index, true)
            }
        }
        updatePeriodTabSelection(0)

        vpPeriod.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updatePeriodTabSelection(position)
                if (position != currentPeriodIndex) {
                    onPeriodChanged(position)
                }
            }
        })
    }

    private fun updatePeriodTabSelection(selectedIndex: Int) {
        periodTabViews.forEachIndexed { index, tv ->
            val selected = index == selectedIndex
            tv.isSelected = selected
            tv.setTextColor(
                Color.parseColor(if (selected) "#171717" else "#9AA0AD")
            )
        }
    }

    private fun setupRecyclerView() {
        val rvRecords = findViewById<RecyclerView>(R.id.rvRecords)
        rvRecords.layoutManager = LinearLayoutManager(this)
        rvRecords.adapter = recordAdapter
        rvRecords.isNestedScrollingEnabled = false
    }

    private fun setupPlatformTabs() {
        platformTabContainer = findViewById(R.id.llPlatformTabs)
        renderPlatformTabs()
    }

    private fun renderPlatformTabs() {
        platformTabContainer.removeAllViews()
        platformTabViews.clear()
        platformOptions.forEach { option ->
            val tab = TextView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    1f
                )
                gravity = android.view.Gravity.CENTER
                text = option.label
                textSize = 15f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setOnClickListener {
                    if (selectedPlatform == option) return@setOnClickListener
                    selectedPlatform = option
                    updatePlatformTabSelection()
                    currentPage = 1
                    loadListData(isRefresh = true)
                }
            }
            platformTabContainer.addView(tab)
            platformTabViews.add(tab)
        }
        updatePlatformTabSelection()
    }

    private fun loadPlatformOptions() {
        lifecycleScope.launch {
            val repo = (application as App).consumerRepository
            val result = repo.getGamePlatforms()
            result.onSuccess { platforms ->
                platformOptions = listOf(allPlatformOption) + platforms.mapNotNull { platform ->
                    val value = platform.platform?.trim().orEmpty()
                    val originalLabel = platform.platformName?.trim().orEmpty()
                    val label = localizedPlatformName(originalLabel)
                    if (value.isEmpty() || label.isEmpty()) null else PlatformOption(label, value)
                }.distinctBy { it.value }
                if (platformOptions.none { it == selectedPlatform }) {
                    selectedPlatform = allPlatformOption
                }
                renderPlatformTabs()
            }.onFailure { e ->
                Toast.makeText(this@FuelRecordActivity, e.message ?: getString(R.string.get_game_platform_failed), Toast.LENGTH_SHORT).show()
            }
            loadListData(isRefresh = true)
        }
    }

    private fun localizedPlatformName(platformName: String): String {
        val normalizedName = platformName.lowercase()
        if (normalizedName == "wepoker" || normalizedName == "wepoker-h5") {
            return "WePoker"
        }
        if (AppLanguageStore.getLanguageTag(this) != AppLanguageStore.ENGLISH) {
            return platformName
        }
        return when (platformName) {
            "德扑之星" -> "DPZX"
            "红龙扑克" -> "RedDragon"
            else -> platformName
        }
    }

    private fun updatePlatformTabSelection() {
        platformTabViews.forEachIndexed { index, tv ->
            val selected = platformOptions[index] == selectedPlatform
            tv.isSelected = selected
            tv.setTextColor(Color.parseColor(if (selected) "#2C2C2C" else "#5A5A66"))
            tv.setBackgroundResource(
                if (selected) R.drawable.bg_platform_tab_selected else R.drawable.bg_platform_tab_unselected
            )
        }
    }

    private fun onPeriodChanged(index: Int) {
        currentPeriodIndex = index
        val range = buildRange(periodOptions[index].days)
        currentStart = range.first
        currentEnd = range.second
        currentPage = 1
        // 切换周期仅请求总计数据，不刷新列表
        loadSummaryData()
    }

    private fun buildRange(days: Int): Pair<String, String> {
        val now = Calendar.getInstance()
        val end = now.clone() as Calendar

        val start = now.clone() as Calendar
        start.add(Calendar.DAY_OF_YEAR, -(days - 1))
        start.set(Calendar.HOUR_OF_DAY, 0)
        start.set(Calendar.MINUTE, 0)
        start.set(Calendar.SECOND, 0)
        start.set(Calendar.MILLISECOND, 0)

        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        return formatter.format(start.time) to formatter.format(end.time)
    }

    private fun loadSummaryData() {
        lifecycleScope.launch {
            val repo = (application as App).consumerRepository
            val result = repo.getFuelRecordSum(
                start = currentStart,
                end = currentEnd
            )

            result.onSuccess { sum ->
                periodAdapter.updatePeriodStats(
                    periodIndex = currentPeriodIndex,
                    profitTotal = sum.profitTotal,
                    fuelTotal = sum.fuelCostTotal
                )
            }.onFailure { e ->
                Toast.makeText(this@FuelRecordActivity, e.message ?: getString(R.string.load_total_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun loadListData(isRefresh: Boolean) {
        val tvNoData = findViewById<TextView>(R.id.tvNoDataCenter)
        val cacheKey = buildListCacheKey()
        if (isRefresh) {
            val cached = listCache[cacheKey]
            if (cached != null) {
                currentRows = cached.rows.toMutableList()
                currentPage = cached.currentPage
                recordAdapter.updateData(currentRows)
                recordAdapter.setLoadMoreFooterVisible(
                    currentRows.isNotEmpty() && currentRows.size < cached.totalCount
                )
                val hasData = currentRows.isNotEmpty()
                tvNoData.visibility = if (hasData) View.GONE else View.VISIBLE
                return
            }
            tvNoData.visibility = View.GONE
        }
        lifecycleScope.launch {
            val repo = (application as App).consumerRepository
            val result = repo.getFuelRecordsByTable(
                page = currentPage,
                size = pageSize,
                keyword = null,
                platform = selectedPlatform.value
            )

            result.onSuccess { data ->
                val rows = runCatching { data.fuelRecordDetails.rows }.getOrElse { emptyList() }
                val totalCount = runCatching { data.fuelRecordDetails.total }.getOrDefault(rows.size)

                if (isRefresh) {
                    currentRows = rows.toMutableList()
                    recordAdapter.updateData(rows)
                } else {
                    currentRows.addAll(rows)
                    recordAdapter.addData(rows)
                }
                listCache[cacheKey] = ListCacheEntry(
                    rows = currentRows.toList(),
                    totalCount = totalCount,
                    currentPage = currentPage
                )

                val hasData = currentRows.isNotEmpty()
                tvNoData.visibility = if (hasData) View.GONE else View.VISIBLE
                recordAdapter.setLoadMoreFooterVisible(hasData && currentRows.size < totalCount)
            }.onFailure { e ->
                if (isRefresh) {
                    currentRows = mutableListOf()
                    recordAdapter.updateData(emptyList())
                    tvNoData.visibility = View.VISIBLE
                    recordAdapter.setLoadMoreFooterVisible(false)
                }
                Toast.makeText(this@FuelRecordActivity, e.message ?: getString(R.string.load_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun buildListCacheKey(): String {
        val platformKey = selectedPlatform.value ?: "all"
        return "${currentPeriodIndex}_$platformKey"
    }

    override fun onDestroy() {
        super.onDestroy()
        listCache.clear()
        currentRows.clear()
    }
}
