package com.mmbox.xbrowser.user.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.mmbox.xbrowser.App
import com.mmbox.xbrowser.R
import com.mmbox.xbrowser.data.model.FuelRecordItem
import com.mmbox.xbrowser.user.data.local.AppLanguageStore
import com.mmbox.xbrowser.view.DrtaChartView
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * 战绩 Tab：周期汇总 + 平台筛选 + 牌桌记录。
 */
class RecordsFragment : Fragment() {

    private data class PeriodOption(val labelRes: Int, val days: Int)
    private data class PlatformOption(val label: String, val value: String?)

    private val periodOptions = listOf(
        PeriodOption(R.string.today, 1),
        PeriodOption(R.string.seven_days, 7),
        PeriodOption(R.string.thirty_days, 30),
        PeriodOption(R.string.ninety_days, 90)
    )

    private val decimalFormat = DecimalFormat("#,##0.00")

    private var currentPeriodIndex = 0
    private var currentPage = 1
    private val pageSize = 20
    private var selectedPlatform: PlatformOption? = null
    private var platformOptions: List<PlatformOption> = emptyList()
    private var currentStart: String? = null
    private var currentEnd: String? = null
    private val platformTabViews = mutableListOf<TextView>()
    private val currentRows = mutableListOf<FuelRecordItem>()
    private var loadingMore = false

    private lateinit var tvPeriodProfit: TextView
    private lateinit var tvPeriodFuel: TextView
    private lateinit var tvPeriodHands: TextView
    private lateinit var tvPeriodTables: TextView
    private lateinit var tvSummaryTitle: TextView
    private lateinit var tvRecordCount: TextView
    private lateinit var profitChart: DrtaChartView
    private lateinit var tvNoData: TextView
    private lateinit var swipeRefreshLayout: SwipeRefreshLayout
    private lateinit var recordAdapter: DrtaRecordAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_records, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        tvPeriodProfit = view.findViewById(R.id.tvPeriodProfit)
        tvPeriodFuel = view.findViewById(R.id.tvPeriodFuel)
        tvPeriodHands = view.findViewById(R.id.tvPeriodHands)
        tvPeriodTables = view.findViewById(R.id.tvPeriodTables)
        tvSummaryTitle = view.findViewById(R.id.tvSummaryTitle)
        tvRecordCount = view.findViewById(R.id.tvRecordCount)
        profitChart = view.findViewById(R.id.profitChart)
        tvNoData = view.findViewById(R.id.tvNoDataCenter)
        swipeRefreshLayout = view.findViewById(R.id.swipeRefreshRecords)
        swipeRefreshLayout.setColorSchemeColors(Color.parseColor("#D6B778"))
        swipeRefreshLayout.setProgressBackgroundColorSchemeColor(Color.parseColor("#141517"))
        swipeRefreshLayout.setOnRefreshListener { refreshAll() }

        setupPeriodTabs(view)
        setupRecyclerView(view)
        setupPlatformTabs(view)

        allPlatformOption()?.let { selectedPlatform = it }
        onPeriodChanged(0)
        loadPlatformOptions()
    }

    fun onTabShown() {
        if (!isAdded) {
            return
        }
        loadSummaryData()
    }

    private fun allPlatformOption(): PlatformOption? {
        val context = context ?: return null
        return PlatformOption(context.getString(R.string.all), null)
    }

    // ---------------- 周期 ----------------

    private fun setupPeriodTabs(root: View) {
        val tabIds = listOf(
            R.id.tvPeriodToday,
            R.id.tvPeriod7,
            R.id.tvPeriod30,
            R.id.tvPeriod90
        )
        tabIds.forEachIndexed { index, id ->
            root.findViewById<TextView>(id).setOnClickListener {
                if (index != currentPeriodIndex) {
                    onPeriodChanged(index)
                }
            }
        }
        updatePeriodTabSelection()
    }

    private fun updatePeriodTabSelection() {
        val context = context ?: return
        val selectedColor = ContextCompat.getColor(context, R.color.drta_gold_bright)
        val normalColor = ContextCompat.getColor(context, R.color.drta_muted)
        val tabIds = listOf(
            R.id.tvPeriodToday,
            R.id.tvPeriod7,
            R.id.tvPeriod30,
            R.id.tvPeriod90
        )
        tabIds.forEachIndexed { index, id ->
            val tab = view?.findViewById<TextView>(id) ?: return@forEachIndexed
            val selected = index == currentPeriodIndex
            tab.isSelected = selected
            tab.setTextColor(if (selected) selectedColor else normalColor)
        }
        tvSummaryTitle.text = getString(
            R.string.records_net_profit_format,
            getString(periodOptions[currentPeriodIndex].labelRes)
        )
    }

    private fun onPeriodChanged(index: Int) {
        currentPeriodIndex = index
        val range = buildRange(periodOptions[index].days)
        currentStart = range.first
        currentEnd = range.second
        currentPage = 1
        updatePeriodTabSelection()
        loadSummaryData()
        loadListData(isRefresh = true)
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

    private fun refreshAll() {
        loadSummaryData()
        currentPage = 1
        loadListData(isRefresh = true)
    }

    private fun loadSummaryData() {
        if (!isAdded) {
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val repo = (requireActivity().application as App).consumerRepository
            val result = repo.getFuelRecordSum(start = currentStart, end = currentEnd)
            result.onSuccess { sum ->
                tvPeriodProfit.text = formatProfit(sum.profitTotal)
                tvPeriodProfit.setTextColor(
                    ContextCompat.getColor(
                        requireContext(),
                        if (sum.profitTotal < 0) R.color.drta_green else R.color.drta_gold
                    )
                )
                tvPeriodFuel.text = decimalFormat.format(sum.fuelCostTotal)
            }.onFailure { e ->
                Toast.makeText(
                    requireContext(),
                    e.message ?: getString(R.string.load_total_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
            swipeRefreshLayout.isRefreshing = false
        }
    }

    // ---------------- 列表 ----------------

    private fun setupRecyclerView(root: View) {
        val rv = root.findViewById<RecyclerView>(R.id.rvRecords)
        rv.layoutManager = LinearLayoutManager(requireContext())
        rv.isNestedScrollingEnabled = false
        recordAdapter = DrtaRecordAdapter(
            onItemClick = { item -> openDetail(item) }
        )
        rv.adapter = recordAdapter
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0 || loadingMore) {
                    return
                }
                val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                if (layoutManager.findLastVisibleItemPosition() >= recordAdapter.itemCount - 1 &&
                    recordAdapter.hasMore()
                ) {
                    currentPage++
                    loadListData(isRefresh = false)
                }
            }
        })
    }

    private fun setupPlatformTabs(root: View) {
        val container = root.findViewById<LinearLayout>(R.id.llPlatformTabs)
        container.removeAllViews()
        platformTabViews.clear()

        val options = platformOptions.ifEmpty { listOfNotNull(allPlatformOption()) }
        options.forEach { option ->
            val chip = TextView(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(32)
                ).apply { marginEnd = dp(8) }
                gravity = Gravity.CENTER
                text = option.label
                textSize = 13f
                setPadding(dp(14), 0, dp(14), 0)
                background = ContextCompat.getDrawable(requireContext(), R.drawable.bg_drta_chip)
                setOnClickListener {
                    if (selectedPlatform == option) {
                        return@setOnClickListener
                    }
                    selectedPlatform = option
                    updatePlatformTabSelection()
                    currentPage = 1
                    loadListData(isRefresh = true)
                }
            }
            container.addView(chip)
            platformTabViews.add(chip)
        }
        updatePlatformTabSelection()
    }

    private fun updatePlatformTabSelection() {
        val selectedColor = ContextCompat.getColor(requireContext(), R.color.drta_gold_bright)
        val normalColor = ContextCompat.getColor(requireContext(), R.color.drta_muted)
        platformTabViews.forEachIndexed { index, chip ->
            val option = platformOptions.ifEmpty { listOfNotNull(allPlatformOption()) }
                .getOrNull(index)
            val selected = option != null && option == selectedPlatform
            chip.isSelected = selected
            chip.setTextColor(if (selected) selectedColor else normalColor)
        }
    }

    private fun loadPlatformOptions() {
        if (!isAdded) {
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val repo = (requireActivity().application as App).consumerRepository
            val result = repo.getGamePlatforms()
            result.onSuccess { platforms ->
                val allOption = allPlatformOption() ?: return@onSuccess
                platformOptions = listOf(allOption) + platforms.mapNotNull { platform ->
                    val value = platform.platform?.trim().orEmpty()
                    val originalLabel = platform.platformName?.trim().orEmpty()
                    val label = localizedPlatformName(originalLabel)
                    if (value.isEmpty() || label.isEmpty()) null else PlatformOption(label, value)
                }.distinctBy { it.value }
                if (platformOptions.none { it == selectedPlatform }) {
                    selectedPlatform = allOption
                }
                view?.let { root -> setupPlatformTabs(root) }
            }.onFailure { e ->
                Toast.makeText(
                    requireContext(),
                    e.message ?: getString(R.string.get_game_platform_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun localizedPlatformName(platformName: String): String {
        val normalizedName = platformName.lowercase()
        if (normalizedName == "wepoker" || normalizedName == "wepoker-h5") {
            return "WePoker"
        }
        val context = context ?: return platformName
        if (AppLanguageStore.getLanguageTag(context) != AppLanguageStore.ENGLISH) {
            return platformName
        }
        return when (platformName) {
            "德扑之星" -> "DPZX"
            "红龙扑克" -> "RedDragon"
            else -> platformName
        }
    }

    private fun loadListData(isRefresh: Boolean) {
        if (!isAdded) {
            return
        }
        if (!isRefresh) {
            loadingMore = true
        } else {
            tvNoData.visibility = View.GONE
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val repo = (requireActivity().application as App).consumerRepository
            val result = repo.getFuelRecordsByTable(
                page = currentPage,
                size = pageSize,
                keyword = null,
                platform = selectedPlatform?.value
            )
            result.onSuccess { data ->
                val rows = runCatching { data.fuelRecordDetails.rows }.getOrElse { emptyList() }
                val totalCount = runCatching { data.fuelRecordDetails.total }
                    .getOrDefault(rows.size)
                if (isRefresh) {
                    currentRows.clear()
                    currentRows.addAll(rows)
                } else {
                    currentRows.addAll(rows)
                }
                recordAdapter.submit(currentRows.toList(), currentRows.size < totalCount)
                tvNoData.visibility = if (currentRows.isEmpty()) View.VISIBLE else View.GONE
                updateListMetrics(totalCount)
            }.onFailure { e ->
                if (isRefresh) {
                    currentRows.clear()
                    recordAdapter.submit(emptyList(), false)
                    tvNoData.visibility = View.VISIBLE
                    updateListMetrics(0)
                }
                Toast.makeText(
                    requireContext(),
                    e.message ?: getString(R.string.load_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
            loadingMore = false
            swipeRefreshLayout.isRefreshing = false
        }
    }

    /** 列表加载后的手数 / 牌桌数 / 趋势图（基于当前已加载数据） */
    private fun updateListMetrics(totalCount: Int) {
        val hands = currentRows.sumOf { it.handNumber }
        val tables = currentRows.map { it.tableId.takeIf { id -> id > 0L } ?: it.id }.distinct().size
        tvPeriodHands.text = hands.toString()
        tvPeriodTables.text = tables.toString()
        tvRecordCount.text = getString(R.string.records_count_format, totalCount)

        var cumulative = 0f
        val series = currentRows.map { item ->
            cumulative += item.profit.toFloat()
            cumulative
        }
        if (series.size >= 2) {
            profitChart.setValues(series)
        } else {
            profitChart.clear()
        }
    }

    private fun formatProfit(value: Double): String {
        return if (value > 0) "+${decimalFormat.format(value)}" else decimalFormat.format(value)
    }

    private fun openDetail(item: FuelRecordItem) {
        val keyword = when {
            item.tableId > 0L -> item.tableId.toString()
            item.playerId.isNotBlank() -> item.playerId
            item.nickName.isNotBlank() -> item.nickName
            item.deviceId.isNotBlank() -> item.deviceId
            else -> ""
        }
        startActivity(Intent(requireContext(), FuelRecordDetailActivity::class.java).apply {
            putExtra("keyword", keyword)
            putExtra("tableId", item.tableId)
            putExtra("playerId", item.playerId)
            putExtra("platform", item.platform)
        })
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
